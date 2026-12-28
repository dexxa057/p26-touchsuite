// Real scanner, temporary files in place of evdev nodes, mocked capability ioctls.
// The runner supplies the NDK's input codes and creates a private working directory.
#include <cassert>
#include <cerrno>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <linux/input.h>
#include <set>
#include <string>
#include <unistd.h>
#include <vector>

struct Device {
    std::string name;
    int bus = 0;
    std::set<int> keys, axes, props;
    int width = 3232, height = 906, slots = 5;
    bool busy = false;
    explicit Device(std::string n) : name(n) {}
};

static std::vector<Device> devices;
static std::vector<int> grabbed;

static int index_of(int fd) {
    unsigned char i;
    assert(pread(fd, &i, 1, 0) == 1 && i < devices.size());
    return i;
}

namespace p26 {
int ioctl(int fd, unsigned long request, void* data) {
    const auto& d = devices[index_of(fd)];
    auto bits = [&](const std::set<int>& values) {
        for (int v : values) static_cast<unsigned char*>(data)[v / 8] |= 1u << (v % 8);
    };
    if (request == EVIOCGNAME(127)) std::strcpy(static_cast<char*>(data), d.name.c_str());
    else if (request == EVIOCGID) static_cast<input_id*>(data)->bustype = d.bus;
    else if (request == EVIOCGBIT(EV_KEY, KEY_CNT/8)) bits(d.keys);
    else if (request == EVIOCGBIT(EV_ABS, ABS_CNT/8)) bits(d.axes);
    else if (request == EVIOCGPROP(INPUT_PROP_CNT/8)) bits(d.props);
    else if (request == EVIOCGABS(ABS_MT_SLOT)) static_cast<input_absinfo*>(data)->maximum = d.slots - 1;
    else if (request == EVIOCGABS(ABS_MT_POSITION_X)) static_cast<input_absinfo*>(data)->maximum = d.width;
    else if (request == EVIOCGABS(ABS_MT_POSITION_Y)) static_cast<input_absinfo*>(data)->maximum = d.height;
    else assert(false);
    return 0;
}

int ioctl(int fd, unsigned long request, int arg) {
    assert(request == EVIOCGRAB && arg == 1);
    if (devices[index_of(fd)].busy) { errno = EBUSY; return -1; }
    grabbed.push_back(fd);
    return 0;
}
} // namespace p26

#include "../daemon/p26_inputs.h"

static int cases;
static void check(std::vector<Device> nodes, bool compatible, std::string mode = "",
                  bool can_grab = true, bool side = false) {
    devices = nodes;
    grabbed.clear();
    std::string base = "case" + std::to_string(++cases);
    std::filesystem::create_directories(base + "/dev");
    for (size_t i = 0; i < nodes.size(); ++i) {
        const std::string event = "/event" + std::to_string(30 - i);
        std::ofstream(base + "/dev" + event).put(static_cast<char>(i));
        const auto sys = base + "/sys" + event + "/device";
        std::filesystem::create_directories(sys);
        if (!mode.empty() && nodes[i].keys.count(BTN_TOUCH))
            std::ofstream(sys + "/key_mode_enable") << mode;
    }
    {
        p26::Inputs scan(10);
        assert(scan.scan(base + "/dev", base + "/sys") == compatible);
        assert(grabbed.empty()); // --check-inputs and every rejection path
        if (!compatible) return;
        const auto& pad = devices[index_of(scan.pad_fd)];
        const auto& matrix = devices[index_of(scan.matrix_fd)];
        assert(pad.name == "touch_kbd" || pad.name == "touch_keypad");
        assert(matrix.name == "P26-keyboard" || matrix.name == "qpnp_keypad");
        assert(scan.pad.pressure == (pad.axes.count(ABS_MT_PRESSURE) != 0));
        assert(scan.pad.mode == (mode.empty() ? p26::PadMode::Unknown : p26::PadMode::Touch));
        assert(scan.grab() == can_grab);
        if (can_grab) {
            assert(grabbed.size() == (side ? 3 : 2));
            assert(grabbed[0] == scan.pad_fd && grabbed[1] == scan.matrix_fd);
            assert((scan.side_fd >= 0) == side);
        }
    }
    for (int fd : grabbed) assert(fcntl(fd, F_GETFD) == -1 && errno == EBADF);
}

int main() {
    Device old("touch_kbd");
    old.props = {INPUT_PROP_DIRECT};
    old.keys = {BTN_TOUCH, BTN_TOOL_FINGER};
    old.axes = {ABS_MT_POSITION_X, ABS_MT_POSITION_Y, ABS_MT_SLOT, ABS_MT_TRACKING_ID};
    Device pad = old;
    pad.name = "touch_keypad";
    pad.props = {INPUT_PROP_POINTER};
    pad.axes.insert(ABS_MT_PRESSURE);
    pad.keys.insert({KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT});
    Device screen = old;
    screen.name = "touch_display";
    Device aw("P26-keyboard");
    // Literal EV_KEY values from the original q30 device tree.
    aw.keys = {16,17,18,19,20,21,22,23,24,25,30,31,32,33,34,35,36,37,38,14,44,45,46,47,57,48,49,50,28};
    Device gpio = aw;
    gpio.name = "qpnp_keypad";
    aw.keys.insert(KEY_ALTERASE); // extra position advertised by the AW95016
    Device side("mtk-kpd");
    side.keys = {KEY_MUTE};
    check({screen, old, aw, side}, true, "0\n", true, true);
    check({gpio, screen, pad}, true, "0\n");
    check({pad, gpio}, true); // sysfs not visible to shell
    check({pad, gpio}, false, "1\n");
    check({old, aw}, false, "1\n");
    check({pad, aw}, true);
    check({old, gpio}, true);
    auto no_z = pad;
    no_z.axes.erase(ABS_MT_PRESSURE);
    check({no_z, gpio}, true);
    check({screen, gpio}, false);
    check({pad, screen}, false);
    check({pad, old, gpio}, false);
    check({pad, aw, gpio}, false);
    check({pad, gpio, gpio}, false);
    check({pad, gpio, side, side}, true);
    for (int bus : {BUS_USB, BUS_BLUETOOTH, BUS_VIRTUAL}) {
        auto wrong = gpio;
        wrong.bus = bus;
        check({wrong, pad}, false);
    }
    for (int code : gpio.keys) {
        auto wrong = gpio;
        wrong.keys.erase(code);
        check({wrong, pad}, false);
    }
    for (int code : old.axes) {
        auto wrong = pad;
        wrong.axes.erase(code);
        check({wrong, gpio}, false);
    }
    auto wrong = pad;
    wrong.props.insert(INPUT_PROP_DIRECT);
    check({wrong, gpio}, false);
    wrong.props.clear();
    check({wrong, gpio}, false);
    wrong = pad; wrong.width = 1440; wrong.height = 1440;
    check({wrong, gpio}, false);
    wrong = pad; wrong.height = 0;
    check({wrong, gpio}, false);
    wrong = pad; wrong.slots = 10;
    check({wrong, gpio}, true);
    wrong.slots = 11;
    check({wrong, gpio}, false);
    wrong = pad; wrong.keys.clear();
    check({wrong, gpio}, false);
    wrong = pad; wrong.name = "p26-virtual-touch";
    check({wrong, gpio}, false);
    wrong = gpio; wrong.keys.insert(KEY_POWER);
    check({pad, wrong}, false);
    wrong = pad; wrong.keys.insert(KEY_POWER);
    check({wrong, gpio}, false);
    side.busy = true;
    check({pad, gpio, side}, true);
    gpio.busy = true;
    check({pad, gpio}, true, "", false);
    assert(grabbed.size() == 1);
    pad.busy = true;
    check({pad, gpio}, true, "", false);
    assert(grabbed.empty());
    printf("[OK] %d evdev input scenarios\n", cases);
}
