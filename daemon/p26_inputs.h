#pragma once

#include <cerrno>
#include <cstdio>
#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <linux/input.h>
#include <string>
#include <sys/ioctl.h>
#include <unistd.h>

namespace p26 {

// Native little-endian evdev bitmaps. Inspect capabilities on the very same
// open descriptor we will grab, never on a path reopened after enumeration.
template<int Count> struct Bits {
    unsigned char data[(Count + 7) / 8] {};

    bool has(int bit) const {
        return bit >= 0 && bit < Count && (data[bit / 8] & (1u << (bit % 8)));
    }
};

enum class PadMode { Unknown, Touch, Arrows };

inline PadMode read_mode(const std::string& path) {
    FILE* file = fopen(path.c_str(), "r");
    if (!file) return PadMode::Unknown;
    char value[16] {};
    bool ok = fgets(value, sizeof(value), file) != nullptr;
    fclose(file);
    if (ok && (!strcmp(value, "0\n") || !strcmp(value, "0"))) return PadMode::Touch;
    if (ok && (!strcmp(value, "1\n") || !strcmp(value, "1"))) return PadMode::Arrows;
    return PadMode::Unknown;
}

struct Pad {
    input_absinfo x {}, y {}, slots {};
    bool pressure = false;
    PadMode mode = PadMode::Unknown;

    bool inspect(int fd, bool modern, int max_slots) {
        Bits<ABS_CNT> abs;
        Bits<INPUT_PROP_CNT> props;
        if (ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(abs.data)), abs.data) < 0 ||
            !abs.has(ABS_MT_SLOT) || !abs.has(ABS_MT_TRACKING_ID) ||
            !abs.has(ABS_MT_POSITION_X) || !abs.has(ABS_MT_POSITION_Y)) return false;
        // The old keyboard really is marked DIRECT. The new one must be
        // POINTER, unlike touch_display on the same Synaptics driver.
        if (modern && (ioctl(fd, EVIOCGPROP(sizeof(props.data)), props.data) < 0 ||
                       !props.has(INPUT_PROP_POINTER) || props.has(INPUT_PROP_DIRECT))) return false;
        if (ioctl(fd, EVIOCGABS(ABS_MT_SLOT), &slots) < 0 ||
            ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &x) < 0 ||
            ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &y) < 0) return false;
        pressure = abs.has(ABS_MT_PRESSURE);
        const auto w = static_cast<long long>(x.maximum) - x.minimum;
        const auto h = static_cast<long long>(y.maximum) - y.minimum;
        return slots.minimum == 0 && slots.maximum >= 0 && slots.maximum < max_slots &&
               slots.value >= 0 && slots.value <= slots.maximum &&
               w >= 2 * h && h > 0;
    }
};

inline bool has_matrix(const Bits<KEY_CNT>& keys) {
    // Both P26 device trees use these EV_KEY codes. MSC_SCAN in the GPIO
    // driver encodes a row and column, not a second key.
    constexpr int matrix[] = {
        KEY_Q, KEY_W, KEY_E, KEY_R, KEY_T, KEY_Y, KEY_U, KEY_I, KEY_O, KEY_P,
        KEY_A, KEY_S, KEY_D, KEY_F, KEY_G, KEY_H, KEY_J, KEY_K, KEY_L, KEY_BACKSPACE,
        KEY_Z, KEY_X, KEY_C, KEY_V, KEY_SPACE, KEY_B, KEY_N, KEY_M, KEY_ENTER
    };
    for (int key : matrix) if (!keys.has(key)) return false;
    return true;
}

class Inputs {
    bool ambiguous = false;
    bool duplicate_side = false;

    bool consider(int fd, const char* event, const std::string& sys) {
        char name[128] {};
        if (ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name) < 0) return false;
        const bool modern = !strcmp(name, "touch_keypad");
        const bool touch = modern || !strcmp(name, "touch_kbd");
        const bool matrix = !strcmp(name, "qpnp_keypad") || !strcmp(name, "P26-keyboard");
        if (!touch && !matrix && strcmp(name, "mtk-kpd")) return false;

        input_id id {};
        Bits<KEY_CNT> keys;
        if (ioctl(fd, EVIOCGID, &id) < 0 || id.bustype == BUS_VIRTUAL ||
            id.bustype == BUS_USB || id.bustype == BUS_BLUETOOTH ||
            ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(keys.data)), keys.data) < 0) return false;
        if ((touch || matrix) && keys.has(KEY_POWER)) return false;

        if (touch) {
            Pad candidate;
            if (!keys.has(BTN_TOUCH) || !candidate.inspect(fd, modern, max_slots)) {
                fprintf(stderr, "[p26-touchd] %s: unsupported multitouch capabilities\n", name);
                return false;
            }
            if (pad_fd >= 0) { ambiguous = true; return false; }
            pad = candidate;
            pad_fd = fd;
            pad.mode = read_mode(sys + "/" + event + "/device/key_mode_enable");
            fprintf(stderr, "[p26-touchd] %s %s X=%d..%d Y=%d..%d slots=%d pressure=%s mode=%s\n",
                    event, name, pad.x.minimum, pad.x.maximum, pad.y.minimum, pad.y.maximum,
                    pad.slots.maximum + 1, pad.pressure ? "yes" : "no",
                    pad.mode == PadMode::Touch ? "touch" :
                    pad.mode == PadMode::Arrows ? "arrows" : "unknown");
        } else if (matrix) {
            if (!has_matrix(keys)) {
                fprintf(stderr, "[p26-touchd] %s: incomplete 29-key matrix\n", name);
                return false;
            }
            if (matrix_fd >= 0) { ambiguous = true; return false; }
            matrix_fd = fd;
            fprintf(stderr, "[p26-touchd] %s %s 29 keys\n", event, name);
        } else {
            if (!keys.has(KEY_MUTE) || duplicate_side) return false;
            if (side_fd >= 0) {
                close(side_fd);
                side_fd = -1;
                duplicate_side = true;
                return false;
            }
            side_fd = fd;
        }
        return true;
    }

    const int max_slots;
public:
    int pad_fd = -1, matrix_fd = -1, side_fd = -1;
    Pad pad;

    explicit Inputs(int limit) : max_slots(limit) {}
    Inputs(const Inputs&) = delete;
    Inputs& operator=(const Inputs&) = delete;
    ~Inputs() {
        // Closing the evdev handles also releases a partial exclusive grab.
        if (pad_fd >= 0) close(pad_fd);
        if (matrix_fd >= 0) close(matrix_fd);
        if (side_fd >= 0) close(side_fd);
    }

    bool scan(const std::string& dev = "/dev/input", const std::string& sys = "/sys/class/input") {
        DIR* dir = opendir(dev.c_str());
        if (!dir) { perror("opendir(/dev/input)"); return false; }
        bool denied = false;
        while (dirent* ent = readdir(dir)) {
            const char* event = ent->d_name;
            if (strncmp(event, "event", 5) != 0 || !event[5] ||
                event[5 + strspn(event + 5, "0123456789")]) continue;
            int fd = openat(dirfd(dir), event, O_RDONLY | O_NONBLOCK | O_CLOEXEC | O_NOFOLLOW);
            if (fd < 0) {
                if (errno == EACCES || errno == EPERM) denied = true;
                continue;
            }
            if (!consider(fd, event, sys)) close(fd);
        }
        closedir(dir);
        if (ambiguous || pad_fd < 0 || matrix_fd < 0) {
            fprintf(stderr, "[p26-touchd] %s P26 input devices\n", ambiguous ? "Ambiguous" : "Missing");
            if (denied) fprintf(stderr, "[p26-touchd] Access denied to some event nodes\n");
            return false;
        }
        if (pad.mode == PadMode::Arrows) {
            fprintf(stderr, "[p26-touchd] Select Touch Input Mode in DeviceSettings\n");
            return false;
        }
        return true;
    }

    bool grab() {
        if (ioctl(pad_fd, EVIOCGRAB, 1) < 0) { perror("EVIOCGRAB(pad)"); return false; }
        if (ioctl(matrix_fd, EVIOCGRAB, 1) < 0) { perror("EVIOCGRAB(matrix)"); return false; }
        if (side_fd >= 0 && ioctl(side_fd, EVIOCGRAB, 1) < 0) {
            close(side_fd);
            side_fd = -1;
        }
        return true;
    }
};
} // namespace p26
