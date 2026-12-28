// p26_touchd.cpp — Low-level capacitive keyboard & touchpad daemon for Zinwa P26 (LineageOS 24)
// Version: 3.7.10
// Hardware:
//   - Capacitive 2D 5-finger grid: "touch_kbd" or "touch_keypad" (Synaptics)
//   - Mechanical 29-key matrix:    "P26-keyboard" (AW95016) or "qpnp_keypad" (GPIO)
//   - Side shortcut key:           "mtk-kpd" (KEY_MUTE between Vol+ and Vol-)
// Security:
//   - Kernel socket UID verification via /proc/net/tcp & /proc/net/tcp6 (uid == com.zinwa.p26touch)
//   - Mutual 256-bit SHA-256 challenge-response authentication provisioned via DUMP-protected receiver
//   - Per-client radar subscription & automatic suppression during sensitive/password input

#include <algorithm>
#include <arpa/inet.h>
#include <cmath>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <string>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>
#include <utility>
#include <vector>
#include "p26_inputs.h"

namespace {

constexpr const char* DAEMON_VERSION = "3.7.10";
constexpr int IPC_PORT = 26026;
constexpr int64_t SPACE_CURSOR_HOLD_US = 265000LL;
constexpr int64_t SPACE_EARLY_SLIDE_US = 175000LL;
constexpr int64_t SPACE_RELEASE_GRACE_US = 90000LL;
constexpr int SCREEN_W = 1440;
constexpr int SCREEN_H = 1440;
constexpr int DEFAULT_KBD_W = 3232;
constexpr int DEFAULT_KBD_H = 906;
// F11 may reserve ten slots even on a five-finger surface.
constexpr int MAX_SLOTS = 10;
constexpr const char* PID_FILE = "/data/local/tmp/p26_touchd.pid";
constexpr const char* SECRET_FILE = "/data/local/tmp/p26_touchd.secret";

// --- Compact FIPS 180-4 SHA-256 for mutual IPC challenge-response ---
struct Sha256 {
    static inline uint32_t rotr(uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); }

    static std::string hex(const std::string& msg) {
        static const uint32_t K[64] = {
            0x428a2f98u,0x71374491u,0xb5c0fbcfu,0xe9b5dba5u,0x3956c25bu,0x59f111f1u,0x923f82a4u,0xab1c5ed5u,
            0xd807aa98u,0x12835b01u,0x243185beu,0x550c7dc3u,0x72be5d74u,0x80deb1feu,0x9bdc06a7u,0xc19bf174u,
            0xe49b69c1u,0xefbe4786u,0x0fc19dc6u,0x240ca1ccu,0x2de92c6fu,0x4a7484aau,0x5cb0a9dcu,0x76f988dau,
            0x983e5152u,0xa831c66du,0xb00327c8u,0xbf597fc7u,0xc6e00bf3u,0xd5a79147u,0x06ca6351u,0x14292967u,
            0x27b70a85u,0x2e1b2138u,0x4d2c6dfcu,0x53380d13u,0x650a7354u,0x766a0abbu,0x81c2c92eu,0x92722c85u,
            0xa2bfe8a1u,0xa81a664bu,0xc24b8b70u,0xc76c51a3u,0xd192e819u,0xd6990624u,0xf40e3585u,0x106aa070u,
            0x19a4c116u,0x1e376c08u,0x2748774cu,0x34b0bcb5u,0x391c0cb3u,0x4ed8aa4au,0x5b9cca4fu,0x682e6ff3u,
            0x748f82eeu,0x78a5636fu,0x84c87814u,0x8cc70208u,0x90befffau,0xa4506cebu,0xbef9a3f7u,0xc67178f2u
        };
        uint32_t h[8] = {
            0x6a09e667u,0xbb67ae85u,0x3c6ef372u,0xa54ff53au,
            0x510e527fu,0x9b05688cu,0x1f83d9abu,0x5be0cd19u
        };
        std::vector<uint8_t> buf(msg.begin(), msg.end());
        uint64_t bit_len = static_cast<uint64_t>(buf.size()) * 8ULL;
        buf.push_back(0x80u);
        while ((buf.size() % 64) != 56) buf.push_back(0x00u);
        for (int i = 7; i >= 0; --i) buf.push_back(static_cast<uint8_t>((bit_len >> (i * 8)) & 0xFFu));

        for (size_t off = 0; off < buf.size(); off += 64) {
            uint32_t w[64];
            for (int i = 0; i < 16; ++i) {
                w[i] = (static_cast<uint32_t>(buf[off + i * 4]) << 24) |
                       (static_cast<uint32_t>(buf[off + i * 4 + 1]) << 16) |
                       (static_cast<uint32_t>(buf[off + i * 4 + 2]) << 8) |
                       static_cast<uint32_t>(buf[off + i * 4 + 3]);
            }
            for (int i = 16; i < 64; ++i) {
                uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
                uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
                w[i] = w[i - 16] + s0 + w[i - 7] + s1;
            }
            uint32_t a = h[0], b = h[1], c = h[2], d = h[3];
            uint32_t e = h[4], f = h[5], g = h[6], hh = h[7];
            for (int i = 0; i < 64; ++i) {
                uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
                uint32_t ch = (e & f) ^ ((~e) & g);
                uint32_t t1 = hh + S1 + ch + K[i] + w[i];
                uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
                uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
                uint32_t t2 = S0 + maj;
                hh = g; g = f; f = e; e = d + t1;
                d = c; c = b; b = a; a = t1 + t2;
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d;
            h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
        }
        static const char* H = "0123456789abcdef";
        std::string out(64, '0');
        for (int i = 0; i < 8; ++i) {
            for (int j = 0; j < 8; ++j) {
                out[i * 8 + j] = H[(h[i] >> ((7 - j) * 4)) & 0xFu];
            }
        }
        return out;
    }
};

bool ct_equal(const std::string& a, const std::string& b) {
    if (a.size() != b.size()) return false;
    uint8_t diff = 0;
    for (size_t i = 0; i < a.size(); ++i) {
        diff |= static_cast<uint8_t>(a[i] ^ b[i]);
    }
    return diff == 0;
}

std::string random_hex(size_t num_bytes) {
    std::vector<uint8_t> buf(num_bytes, 0);
    int fd = open("/dev/urandom", O_RDONLY);
    if (fd >= 0) {
        size_t got = 0;
        while (got < num_bytes) {
            ssize_t n = read(fd, buf.data() + got, num_bytes - got);
            if (n <= 0) break;
            got += static_cast<size_t>(n);
        }
        close(fd);
    }
    static const char* H = "0123456789abcdef";
    std::string out(num_bytes * 2, '0');
    for (size_t i = 0; i < num_bytes; ++i) {
        out[i * 2] = H[(buf[i] >> 4) & 0xFu];
        out[i * 2 + 1] = H[buf[i] & 0xFu];
    }
    return out;
}

enum Profile : int {
    PROF_TOUCH_SCROLL  = 0,
    PROF_WHEEL_SCROLL  = 1,
    PROF_DPAD_TERM     = 2,
    PROF_POINTER_1TO1  = 3,
    PROF_DISCRETE_PAGE = 4,
    PROF_MEDIA_SCRUB   = 5,
};

enum OverrideMode : int {
    OVR_AUTO    = 0,
    OVR_SCROLL  = 1,
    OVR_POINTER = 2,
    OVR_DPAD    = 3,
    OVR_MEDIA   = 4,
    OVR_COUNT   = 5,
};

enum TouchGestureKind : int {
    TG_NONE = 0,
    TG_NAV_TOUCH_SCROLL,
    TG_NAV_WHEEL_SCROLL,
    TG_NAV_DPAD,
    TG_NAV_POINTER,
    TG_NAV_PAGE,
    TG_NAV_MEDIA,
    TG_IME_CLASSIFYING,
    TG_IME_PULL_DIGIT,
    TG_IME_WORD_DELETE,
    TG_IME_CURSOR_2D,
    TG_IME_GLIDE,
    TG_MULTITOUCH_2F,
};

volatile sig_atomic_t g_running = 1;

void on_signal(int) {
    g_running = 0;
}

int64_t now_us() {
    struct timespec ts {};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000LL + ts.tv_nsec / 1000LL;
}

void emit_ev(int fd, uint16_t type, uint16_t code, int32_t val) {
    if (fd < 0) return;
    struct input_event ev {};
    ev.type = type;
    ev.code = code;
    ev.value = val;
    (void)write(fd, &ev, sizeof(ev));
}

void emit_syn(int fd) {
    emit_ev(fd, EV_SYN, SYN_REPORT, 0);
}

void emit_key_click(int fd, uint16_t code) {
    emit_ev(fd, EV_KEY, code, 1);
    emit_syn(fd);
    emit_ev(fd, EV_KEY, code, 0);
    emit_syn(fd);
}

char scancode_to_ascii(int code) {
    switch (code) {
        case KEY_Q: return 'q'; case KEY_W: return 'w'; case KEY_E: return 'e';
        case KEY_R: return 'r'; case KEY_T: return 't'; case KEY_Y: return 'y';
        case KEY_U: return 'u'; case KEY_I: return 'i'; case KEY_O: return 'o';
        case KEY_P: return 'p'; case KEY_A: return 'a'; case KEY_S: return 's';
        case KEY_D: return 'd'; case KEY_F: return 'f'; case KEY_G: return 'g';
        case KEY_H: return 'h'; case KEY_J: return 'j'; case KEY_K: return 'k';
        case KEY_L: return 'l'; case KEY_Z: return 'z'; case KEY_X: return 'x';
        case KEY_C: return 'c'; case KEY_V: return 'v'; case KEY_B: return 'b';
        case KEY_N: return 'n'; case KEY_M: return 'm';
        default: return 0;
    }
}

struct SlotState {
    bool active = false;
    int x = 0;
    int y = 0;
    int major = 5;
    int tracking_id = -1;
};

struct ClientConn {
    int fd = -1;
    std::string rx_buf;
    bool authenticated = false;
    bool viz_subscribed = false;
    std::string challenge_nonce;
};

struct StrokePt {
    int x = 0;
    int y = 0;
    int dt_ms = 0;
};

class P26Daemon {
public:
    int fd_touch_kbd = -1;
    int fd_phys_kbd = -1;
    int fd_side_kpd = -1;

    int ufd_kbd = -1;
    int ufd_touch = -1;
    int ufd_mouse = -1;

    int listen_fd = -1;
    std::vector<ClientConn> clients;

    int kbd_w = DEFAULT_KBD_W;
    int kbd_h = DEFAULT_KBD_H;

    // Mutual IPC authentication state
    int authorized_app_uid = -1;
    bool started_by_shizuku = false;
    std::string ipc_secret_hex;
    int64_t last_secret_broadcast_us = 0;

    // Runtime configuration (Purified BlackBerry Passport Edition v3.0.0)
    bool ime_active = false;
    bool ime_glide_enabled = true;
    bool ime_sensitive = false;
    bool ime_shift_active = false;
    Profile app_profile = PROF_TOUCH_SCROLL;
    OverrideMode override_mode = OVR_AUTO;
    bool swap_yz = true; // Default ON for Zinwa P26 QWERTZ hardware matrix
    float scroll_gain = 1.45f;
    int lockout_ms = 360;
    bool speedkey_hold_enabled = true;
    bool enter_fn_enabled = true;
    bool space_cursor_enabled = true;
    bool pull_digit_enabled = true;
    bool word_delete_enabled = true;

    // Enter-hold = mechanical Fn layer (Q..P -> 1..0 & rows 2-3 -> symbols)
    bool enter_fn_held = false;
    bool enter_fn_used = false;
    std::vector<StrokePt> stroke_buf;

    // iPhone-style Hold-SPACE 2D Cursor Trackpad (1-thumb & 2-thumb seamless)
    bool space_phys_held = false;
    bool space_pending = false;
    bool space_cursor_mode = false;
    bool space_cursor_had_touch = false;
    int64_t space_down_us = 0;
    int64_t space_release_grace_until_us = 0;
    bool space_touch_valid = false;
    int space_touch_start_x = 0;
    int space_touch_start_y = 0;
    bool prev_slot_tracked[MAX_SLOTS] = {false};
    int prev_slot_x[MAX_SLOTS] = {0};
    int prev_slot_y[MAX_SLOTS] = {0};

    // Active physical key counter, per-scancode uinput release tracking & 2-thumb resting guard
    int phys_keys_down = 0;
    uint16_t forwarded_keycode[256] = {0};
    int64_t two_thumb_cooldown_until_us = 0;

    // Side button (KEY_MUTE between Vol+ and Vol-) as Ctrl / SpeedKey / Selection modifier
    bool side_mod_held = false;
    bool side_mod_used = false;
    bool side_kpd_grabbed = false;

    int64_t last_mech_key_us = 0;
    int64_t navigation_resume_us = 0;
    bool wait_for_pad_release = false;
    int held_speedkey_code = 0;
    bool speedkey_hold_fired = false;

    // Capacitive multi-touch state
    int pad_x_min = 0, pad_x_max = DEFAULT_KBD_W;
    int pad_y_min = 0, pad_y_max = DEFAULT_KBD_H;
    int slot_count = MAX_SLOTS;
    int cur_slot = 0;
    bool pad_frame_changed = false;
    SlotState slots[MAX_SLOTS];
    int prev_active_count = 0;

    // Single-finger gesture tracking
    TouchGestureKind gesture = TG_NONE;
    int primary_slot = 0;
    int start_x = 0, start_y = 0;
    int last_x = 0, last_y = 0;
    int min_x = 0, max_x = 0;
    int min_y = 0, max_y = 0;
    int64_t start_us = 0;
    int64_t last_move_us = 0;
    float path_len = 0.0f;

    // Dedicated BB10 Flick-Up origin preserved across anti-brush lockout frames
    bool flick_valid = false;
    bool track_flick = false;
    int flick_token = 0;
    int flick_start_x = 0, flick_start_y = 0;
    int64_t flick_start_us = 0;
    float flick_path_len = 0.0f;

    // Dedicated Backspace Swipe-Left Word Delete origin preserved across anti-brush lockout frames
    bool wdel_valid = false;
    bool wdel_backspace_held = false;
    int wdel_start_x = 0;
    int wdel_start_y = 0;

    // Top-Row (Q..P) single-column vertical Pull-Down 1..0 digits (auto-promotes to glide on horizontal turn!)
    bool pull_digit_candidate = false;
    bool pull_digit_preview_sent = false;
    int pull_digit_col = -1;

    // Media double-tap Play/Pause detection
    int64_t last_tap_up_us = 0;
    int last_tap_x = 0;
    int last_tap_y = 0;

    // Accumulators for discrete steps
    int accum_x = 0;
    int accum_y = 0;
    int wdel_steps_emitted = 0;
    bool page_fired = false;

    // Virtual direct touch scroll state (on 1440x1440 display)
    bool vtouch_down = false;
    float vtouch_x = 720.0f;
    float vtouch_y = 720.0f;
    int vtouch_tracking_id = 100;

    // 120 Hz Wheel Inertia physics
    float wheel_vx = 0.0f;
    float wheel_vy = 0.0f;
    float est_vx = 0.0f;
    float est_vy = 0.0f;

    int map_keycode(int code) const {
        if (swap_yz) {
            if (code == KEY_Y) return KEY_Z;
            if (code == KEY_Z) return KEY_Y;
        }
        return code;
    }

    Profile effective_profile() const {
        switch (override_mode) {
            case OVR_SCROLL:  return PROF_TOUCH_SCROLL;
            case OVR_POINTER: return PROF_POINTER_1TO1;
            case OVR_DPAD:    return PROF_DPAD_TERM;
            case OVR_MEDIA:   return PROF_MEDIA_SCRUB;
            case OVR_AUTO:
            default:          return app_profile;
        }
    }

    void set_kbd_backlight_hint(int brightness) {
        static const char* paths[] = {
            "/sys/class/leds/keyboard-backlight/brightness",
            "/sys/devices/platform/soc/11eb0000.i2c/i2c-2/2-0020/leds/keyboard-backlight/brightness"
        };
        for (const char* p : paths) {
            int fd = open(p, O_WRONLY);
            if (fd >= 0) {
                char buf[16];
                int n = snprintf(buf, sizeof(buf), "%d\n", std::max(0, std::min(255, brightness)));
                (void)write(fd, buf, static_cast<size_t>(n));
                close(fd);
                break;
            }
        }
    }

    bool any_viz_subscriber() const {
        if (ime_sensitive) return false;
        for (const auto& c : clients) {
            if (c.authenticated && c.viz_subscribed) return true;
        }
        return false;
    }

    bool has_authenticated_client() const {
        for (const auto& c : clients) {
            if (c.authenticated) return true;
        }
        return false;
    }

    bool is_phys_shift_held() const {
        return forwarded_keycode[KEY_LEFTSHIFT & 0xFF] != 0 ||
               forwarded_keycode[KEY_RIGHTSHIFT & 0xFF] != 0;
    }

    void broadcast(const char* msg, bool viz_only = false) {
        if (viz_only && ime_sensitive) return;
        size_t len = strlen(msg);
        for (auto it = clients.begin(); it != clients.end();) {
            if (!it->authenticated || (viz_only && !it->viz_subscribed)) {
                ++it;
                continue;
            }
            ssize_t n = send(it->fd, msg, len, MSG_NOSIGNAL | MSG_DONTWAIT);
            if (n < 0 && errno != EAGAIN && errno != EWOULDBLOCK) {
                close(it->fd);
                it = clients.erase(it);
            } else {
                ++it;
            }
        }
    }

    void send_raw(int fd, const std::string& msg) {
        if (fd >= 0 && !msg.empty()) {
            (void)send(fd, msg.data(), msg.size(), MSG_NOSIGNAL | MSG_DONTWAIT);
        }
    }

    void send_hello(int fd) {
        char buf[128];
        int n = snprintf(buf, sizeof(buf), "HELLO %d %d %d %d %d %d\n",
                         kbd_w, kbd_h, static_cast<int>(override_mode),
                         static_cast<int>(app_profile), swap_yz ? 1 : 0, started_by_shizuku ? 1 : 0);
        if (n > 0) (void)send(fd, buf, static_cast<size_t>(n), MSG_NOSIGNAL | MSG_DONTWAIT);
    }

    void init_ipc_security(int explicit_uid) {
        if (explicit_uid > 0) {
            authorized_app_uid = explicit_uid;
        } else {
            resolve_app_uid();
        }

        // Load existing 0600 secret if valid (64 hex chars), otherwise generate fresh 256-bit secret
        char buf[80] = {0};
        int sfd = open(SECRET_FILE, O_RDONLY);
        if (sfd >= 0) {
            ssize_t n = read(sfd, buf, 64);
            close(sfd);
            if (n == 64) {
                bool hex_ok = true;
                for (int i = 0; i < 64; ++i) {
                    char c = buf[i];
                    if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) { hex_ok = false; break; }
                }
                if (hex_ok) ipc_secret_hex.assign(buf, 64);
            }
        }
        if (ipc_secret_hex.size() != 64) {
            ipc_secret_hex = random_hex(32);
            int wfd = open(SECRET_FILE, O_WRONLY | O_CREAT | O_TRUNC, 0600);
            if (wfd >= 0) {
                (void)fchmod(wfd, 0600);
                (void)write(wfd, ipc_secret_hex.data(), ipc_secret_hex.size());
                close(wfd);
            }
        }
        maybe_push_secret_to_app(true);
    }

    void resolve_app_uid() {
        FILE* fp = popen("/system/bin/cmd package list packages -U com.zinwa.p26touch 2>/dev/null", "r");
        if (!fp) return;
        char line[256];
        while (fgets(line, sizeof(line), fp) != nullptr) {
            const char* p = strstr(line, "com.zinwa.p26touch");
            const char* u = p ? strstr(p, "uid:") : nullptr;
            if (u) {
                int parsed = atoi(u + 4);
                if (parsed >= 10000) {
                    authorized_app_uid = parsed;
                    break;
                }
            }
        }
        pclose(fp);
    }

    void maybe_push_secret_to_app(bool force = false) {
        if (ipc_secret_hex.size() != 64) return;
        int64_t t = now_us();
        if (!force && (t - last_secret_broadcast_us) < 2500000LL) return;
        last_secret_broadcast_us = t;

        pid_t pid = fork();
        if (pid == 0) {
            // Double-fork so parent never blocks or accumulates zombies
            pid_t pid2 = fork();
            if (pid2 == 0) {
                int devnull = open("/dev/null", O_RDWR);
                if (devnull >= 0) {
                    dup2(devnull, STDIN_FILENO);
                    dup2(devnull, STDOUT_FILENO);
                    dup2(devnull, STDERR_FILENO);
                    if (devnull > 2) close(devnull);
                }
                execl("/system/bin/cmd", "cmd", "activity", "broadcast",
                      "--user", "0",
                      "-n", "com.zinwa.p26touch/.IpcAuthReceiver",
                      "-a", "com.zinwa.p26touch.ACTION_IPC_SECRET",
                      "--es", "secret", ipc_secret_hex.c_str(),
                      static_cast<char*>(nullptr));
                _exit(1);
            }
            _exit(0);
        } else if (pid > 0) {
            int st = 0;
            (void)waitpid(pid, &st, 0);
        }
    }

    /**
     * Verifies via the Linux kernel socket tables (/proc/net/tcp & /proc/net/tcp6)
     * that the local loopback client port belongs exclusively to com.zinwa.p26touch (or daemon's own UID).
     */
    bool verify_peer_socket_uid(uint16_t client_port) {
        if (authorized_app_uid < 0) resolve_app_uid();
        if (authorized_app_uid < 0) return false;

        char target_local4[32], target_rem4[32];
        snprintf(target_local4, sizeof(target_local4), "0100007F:%04X", client_port);
        snprintf(target_rem4, sizeof(target_rem4), "0100007F:%04X", IPC_PORT);

        char target_local6[64], target_rem6[64];
        snprintf(target_local6, sizeof(target_local6), "0000000000000000FFFF00000100007F:%04X", client_port);
        snprintf(target_rem6, sizeof(target_rem6), "0000000000000000FFFF00000100007F:%04X", IPC_PORT);

        static const char* tables[] = {"/proc/net/tcp6", "/proc/net/tcp"};
        for (int ti = 0; ti < 2; ++ti) {
            FILE* fp = fopen(tables[ti], "r");
            if (!fp) continue;
            char line[512];
            // Skip header
            if (fgets(line, sizeof(line), fp) != nullptr) {
                while (fgets(line, sizeof(line), fp) != nullptr) {
                    char loc[64] = {0}, rem[64] = {0}, st[8] = {0};
                    char txrx[64] = {0}, trtm[64] = {0}, retr[32] = {0};
                    int sock_uid = -1;
                    int sl = 0;
                    if (sscanf(line, " %d: %63s %63s %7s %63s %63s %31s %d",
                               &sl, loc, rem, st, txrx, trtm, retr, &sock_uid) == 8) {
                        bool match = (ti == 0)
                            ? (strcasecmp(loc, target_local6) == 0 && strcasecmp(rem, target_rem6) == 0)
                            : (strcasecmp(loc, target_local4) == 0 && strcasecmp(rem, target_rem4) == 0);
                        if (match && strcmp(st, "01") == 0) {
                            fclose(fp);
                            int self_uid = static_cast<int>(getuid());
                            return (sock_uid == authorized_app_uid || sock_uid == self_uid);
                        }
                    }
                }
            }
            fclose(fp);
        }
        return false;
    }

    bool discover_inputs() {
        p26::Inputs inputs(MAX_SLOTS);
        if (!inputs.scan() || !inputs.grab()) return false;
        fd_touch_kbd = std::exchange(inputs.pad_fd, -1);
        fd_phys_kbd = std::exchange(inputs.matrix_fd, -1);
        fd_side_kpd = std::exchange(inputs.side_fd, -1);
        side_kpd_grabbed = fd_side_kpd >= 0;
        pad_x_min = inputs.pad.x.minimum;
        pad_x_max = inputs.pad.x.maximum;
        pad_y_min = inputs.pad.y.minimum;
        pad_y_max = inputs.pad.y.maximum;
        slot_count = inputs.pad.slots.maximum + 1;
        cur_slot = inputs.pad.slots.value;
        return true;
    }

    bool setup_uinput() {
        ufd_kbd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
        if (ufd_kbd < 0) {
            perror("open(/dev/uinput kbd)");
            return false;
        }
        ioctl(ufd_kbd, UI_SET_EVBIT, EV_KEY);
        ioctl(ufd_kbd, UI_SET_EVBIT, EV_REP);
        ioctl(ufd_kbd, UI_SET_EVBIT, EV_SYN);
        for (int k = 1; k < 248; ++k) {
            ioctl(ufd_kbd, UI_SET_KEYBIT, k);
        }
        struct uinput_setup us_kbd {};
        us_kbd.id.bustype = BUS_VIRTUAL;
        us_kbd.id.vendor = 0x18d1;
        us_kbd.id.product = 0x2600;
        us_kbd.id.version = 3;
        snprintf(us_kbd.name, UINPUT_MAX_NAME_SIZE, "p26-virtual-kbd");
        if (ioctl(ufd_kbd, UI_DEV_SETUP, &us_kbd) < 0 || ioctl(ufd_kbd, UI_DEV_CREATE) < 0) {
            perror("uinput create kbd");
            return false;
        }

        ufd_touch = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
        if (ufd_touch < 0) {
            perror("open(/dev/uinput touch)");
            return false;
        }
        ioctl(ufd_touch, UI_SET_EVBIT, EV_KEY);
        ioctl(ufd_touch, UI_SET_EVBIT, EV_ABS);
        ioctl(ufd_touch, UI_SET_EVBIT, EV_SYN);
        ioctl(ufd_touch, UI_SET_KEYBIT, BTN_TOUCH);
        ioctl(ufd_touch, UI_SET_PROPBIT, INPUT_PROP_DIRECT);

        auto cfg_abs = [&](uint16_t code, int min_v, int max_v) {
            struct uinput_abs_setup abs_s {};
            abs_s.code = code;
            abs_s.absinfo.minimum = min_v;
            abs_s.absinfo.maximum = max_v;
            ioctl(ufd_touch, UI_ABS_SETUP, &abs_s);
        };
        cfg_abs(ABS_MT_SLOT, 0, 1);
        cfg_abs(ABS_MT_TRACKING_ID, 0, 65535);
        cfg_abs(ABS_MT_POSITION_X, 0, SCREEN_W - 1);
        cfg_abs(ABS_MT_POSITION_Y, 0, SCREEN_H - 1);
        cfg_abs(ABS_MT_TOUCH_MAJOR, 0, 32);

        struct uinput_setup us_touch {};
        us_touch.id.bustype = BUS_VIRTUAL;
        us_touch.id.vendor = 0x18d1;
        us_touch.id.product = 0x2601;
        us_touch.id.version = 3;
        snprintf(us_touch.name, UINPUT_MAX_NAME_SIZE, "p26-virtual-touch");
        if (ioctl(ufd_touch, UI_DEV_SETUP, &us_touch) < 0 || ioctl(ufd_touch, UI_DEV_CREATE) < 0) {
            perror("uinput create touch");
            return false;
        }

        ufd_mouse = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
        if (ufd_mouse < 0) {
            perror("open(/dev/uinput mouse)");
            return false;
        }
        ioctl(ufd_mouse, UI_SET_EVBIT, EV_KEY);
        ioctl(ufd_mouse, UI_SET_EVBIT, EV_REL);
        ioctl(ufd_mouse, UI_SET_EVBIT, EV_SYN);
        ioctl(ufd_mouse, UI_SET_KEYBIT, BTN_LEFT);
        ioctl(ufd_mouse, UI_SET_KEYBIT, BTN_RIGHT);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_X);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_Y);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_WHEEL);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_HWHEEL);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_WHEEL_HI_RES);
        ioctl(ufd_mouse, UI_SET_RELBIT, REL_HWHEEL_HI_RES);

        struct uinput_setup us_mouse {};
        us_mouse.id.bustype = BUS_VIRTUAL;
        us_mouse.id.vendor = 0x18d1;
        us_mouse.id.product = 0x2602;
        us_mouse.id.version = 3;
        snprintf(us_mouse.name, UINPUT_MAX_NAME_SIZE, "p26-virtual-mouse");
        if (ioctl(ufd_mouse, UI_DEV_SETUP, &us_mouse) < 0 || ioctl(ufd_mouse, UI_DEV_CREATE) < 0) {
            perror("uinput create mouse");
            return false;
        }
        return true;
    }

    bool setup_ipc_server() {
        listen_fd = socket(AF_INET, SOCK_STREAM, 0);
        if (listen_fd < 0) {
            perror("socket");
            return false;
        }
        int one = 1;
        setsockopt(listen_fd, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
        fcntl(listen_fd, F_SETFL, O_NONBLOCK);

        struct sockaddr_in addr {};
        addr.sin_family = AF_INET;
        addr.sin_port = htons(IPC_PORT);
        addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);

        if (bind(listen_fd, reinterpret_cast<struct sockaddr*>(&addr), sizeof(addr)) < 0) {
            perror("bind(127.0.0.1:26026)");
            return false;
        }
        if (listen(listen_fd, 8) < 0) {
            perror("listen");
            return false;
        }
        fprintf(stderr, "[p26-touchd] Authenticated IPC listening on 127.0.0.1:%d\n", IPC_PORT);
        return true;
    }

    void release_all_forwarded_keys() {
        for (int i = 0; i < 256; ++i) {
            if (forwarded_keycode[i] != 0) {
                emit_ev(ufd_kbd, EV_KEY, forwarded_keycode[i], 0);
                emit_syn(ufd_kbd);
                forwarded_keycode[i] = 0;
            }
        }
    }

    void cleanup() {
        end_space_cursor_mode();
        stop_wheel_and_touches();
        release_all_forwarded_keys();
        for (auto& c : clients) {
            if (c.fd >= 0) close(c.fd);
        }
        clients.clear();
        if (listen_fd >= 0) close(listen_fd);

        if (ufd_kbd >= 0) { ioctl(ufd_kbd, UI_DEV_DESTROY); close(ufd_kbd); }
        if (ufd_touch >= 0) { ioctl(ufd_touch, UI_DEV_DESTROY); close(ufd_touch); }
        if (ufd_mouse >= 0) { ioctl(ufd_mouse, UI_DEV_DESTROY); close(ufd_mouse); }

        if (fd_touch_kbd >= 0) { ioctl(fd_touch_kbd, EVIOCGRAB, 0); close(fd_touch_kbd); }
        if (fd_phys_kbd >= 0) { ioctl(fd_phys_kbd, EVIOCGRAB, 0); close(fd_phys_kbd); }
        if (fd_side_kpd >= 0) {
            if (side_kpd_grabbed) ioctl(fd_side_kpd, EVIOCGRAB, 0);
            close(fd_side_kpd);
        }
        unlink(PID_FILE);
    }

    // --- Virtual direct touch & inertia helpers ---
    void vtouch_begin(float x, float y) {
        if (vtouch_down) return;
        vtouch_down = true;
        vtouch_x = x;
        vtouch_y = y;
        vtouch_tracking_id = (vtouch_tracking_id + 1) & 0x7FFF;
        emit_ev(ufd_touch, EV_ABS, ABS_MT_SLOT, 0);
        emit_ev(ufd_touch, EV_ABS, ABS_MT_TRACKING_ID, vtouch_tracking_id);
        emit_ev(ufd_touch, EV_ABS, ABS_MT_POSITION_X, static_cast<int>(vtouch_x));
        emit_ev(ufd_touch, EV_ABS, ABS_MT_POSITION_Y, static_cast<int>(vtouch_y));
        emit_ev(ufd_touch, EV_ABS, ABS_MT_TOUCH_MAJOR, 8);
        emit_ev(ufd_touch, EV_KEY, BTN_TOUCH, 1);
        emit_syn(ufd_touch);
    }

    void vtouch_move(float x, float y) {
        if (!vtouch_down) return;
        vtouch_x = std::fmax(40.0f, std::fmin(static_cast<float>(SCREEN_W - 40), x));
        vtouch_y = std::fmax(80.0f, std::fmin(static_cast<float>(SCREEN_H - 80), y));
        emit_ev(ufd_touch, EV_ABS, ABS_MT_SLOT, 0);
        emit_ev(ufd_touch, EV_ABS, ABS_MT_POSITION_X, static_cast<int>(vtouch_x));
        emit_ev(ufd_touch, EV_ABS, ABS_MT_POSITION_Y, static_cast<int>(vtouch_y));
        emit_syn(ufd_touch);
    }

    void vtouch_end() {
        if (!vtouch_down) return;
        vtouch_down = false;
        emit_ev(ufd_touch, EV_ABS, ABS_MT_SLOT, 0);
        emit_ev(ufd_touch, EV_ABS, ABS_MT_TRACKING_ID, -1);
        emit_ev(ufd_touch, EV_KEY, BTN_TOUCH, 0);
        emit_syn(ufd_touch);
    }

    void release_virtual_touches() {
        vtouch_end();
    }

    void stop_wheel_and_touches() {
        wheel_vx = 0.0f;
        wheel_vy = 0.0f;
        est_vx = 0.0f;
        est_vy = 0.0f;
        release_virtual_touches();
    }

    void clear_pull_digit_preview() {
        pull_digit_candidate = false;
        pull_digit_col = -1;
        if (pull_digit_preview_sent) {
            pull_digit_preview_sent = false;
            broadcast("PULL_PREVIEW -1\n");
        }
    }

    void cancel_active_ime_gesture() {
        if (gesture == TG_IME_GLIDE) {
            broadcast("G_CANCEL\n");
        }
        if (gesture == TG_IME_WORD_DELETE || wdel_steps_emitted > 0) {
            wdel_steps_emitted = 0;
            broadcast("WDEL_END\n");
        }
        clear_pull_digit_preview();
        wdel_valid = false;
        gesture = TG_NONE;
    }

    // A held thumb is never the start of a new scroll. Preserve this across
    // focus changes even if the same contact outlives the typing lockout.
    void discard_pad_contact() {
        wait_for_pad_release = count_active_slots(nullptr, nullptr) > 0;
        cancel_active_ime_gesture();
        stop_wheel_and_touches();
        flick_valid = false;
        space_touch_valid = false;
        primary_slot = -1;
        stroke_buf.clear();
    }

    void sync_cursor_slots() {
        for (int i = 0; i < MAX_SLOTS; ++i) {
            prev_slot_tracked[i] = slots[i].active;
            prev_slot_x[i] = slots[i].x;
            prev_slot_y[i] = slots[i].y;
        }
    }

    void latch_space_cursor_mode(int64_t t) {
        space_pending = false;
        if (space_cursor_mode) return;
        cancel_active_ime_gesture();
        stop_wheel_and_touches();
        clear_pull_digit_preview();
        flick_valid = false;
        wdel_valid = false;
        space_cursor_mode = true;
        space_cursor_had_touch = (count_active_slots(nullptr, nullptr) > 0);
        space_release_grace_until_us = space_phys_held ? 0 : (t + SPACE_RELEASE_GRACE_US);
        accum_x = 0;
        accum_y = 0;
        sync_cursor_slots();
        broadcast("CURSOR_MODE 1\n");
    }

    void end_space_cursor_mode() {
        space_pending = false;
        if (!space_cursor_mode) return;
        space_cursor_mode = false;
        space_cursor_had_touch = false;
        space_release_grace_until_us = 0;
        accum_x = 0;
        accum_y = 0;
        for (int i = 0; i < MAX_SLOTS; ++i) {
            prev_slot_tracked[i] = false;
        }
        gesture = TG_NONE;
        broadcast("CURSOR_MODE 0\n");
    }

    void tick_timers(int64_t t) {
        if (space_pending && !space_cursor_mode) {
            if (!ime_active || !space_cursor_enabled || !space_phys_held) {
                space_pending = false;
            } else if ((t - space_down_us) >= SPACE_CURSOR_HOLD_US) {
                latch_space_cursor_mode(t);
            }
        }
        if (space_cursor_mode && !space_phys_held &&
            count_active_slots(nullptr, nullptr) == 0 &&
            t >= space_release_grace_until_us) {
            end_space_cursor_mode();
        }
    }

    void handle_phys_kbd_event(const struct input_event& ev) {
        // qpnp_keypad also sends MSC_SCAN for the physical row and column.
        if (ev.type != EV_KEY) return;
        int raw_code = ev.code & 0xFF;
        int code = map_keycode(ev.code);
        int val = ev.value; // 1=down, 0=up, 2=repeat
        int64_t t = now_us();
        char ch = scancode_to_ascii(code);

        if (code == KEY_SPACE && val == 0) {
            space_phys_held = false;
        }
        if (code == KEY_BACKSPACE && val == 0) {
            wdel_backspace_held = false;
        }

        if (val == 1) {
            ++phys_keys_down;
        } else if (val == 0) {
            phys_keys_down = std::max(0, phys_keys_down - 1);
        }
        last_mech_key_us = t;
        if (!ime_active && val == 1 && !side_mod_held && prev_active_count > 0)
            discard_pad_contact();
        flick_valid = false;
        stop_wheel_and_touches();

        if (any_viz_subscriber() && (val == 0 || val == 1)) {
            char msg[64];
            snprintf(msg, sizeof(msg), "VIZ_KEY %d %d\n", code, val);
            broadcast(msg, true);
        }

        if (val == 1) {
            // Fast 2-thumb rollover: if SPACE was pressed moments ago (<265ms) and ANY other key is pressed
            // before SPACE was released, immediately flush SPACE first so " " + letter order is 100% preserved!
            if (space_pending && code != KEY_SPACE) {
                space_pending = false;
                emit_key_click(ufd_kbd, KEY_SPACE);
            }
            if (space_cursor_mode && code != KEY_SPACE &&
                code != KEY_LEFTSHIFT && code != KEY_RIGHTSHIFT) {
                end_space_cursor_mode();
            }
            cancel_active_ime_gesture();
            if (code == KEY_BACKSPACE) {
                wdel_backspace_held = true;
                int s0 = -1;
                if (ime_active && word_delete_enabled && !enter_fn_held && !side_mod_held && !space_cursor_mode &&
                    count_active_slots(&s0, nullptr) == 1 &&
                    slots[s0].x >= 2720 && slots[s0].y >= 240) {
                    wdel_valid = true;
                    wdel_start_x = slots[s0].x;
                    wdel_start_y = slots[s0].y;
                    wdel_steps_emitted = 0;
                }
            }
        } else if (val == 0 && code == KEY_BACKSPACE) {
            int s0 = -1;
            if (ime_active && word_delete_enabled && gesture != TG_IME_WORD_DELETE && !space_cursor_mode &&
                count_active_slots(&s0, nullptr) == 1 &&
                slots[s0].x >= 2720 && slots[s0].y >= 240) {
                wdel_valid = true;
                wdel_start_x = slots[s0].x;
                wdel_start_y = slots[s0].y;
                wdel_steps_emitted = 0;
            }
        }

        // Guarantee symmetric key-UP for ANY key whose key-DOWN was forwarded to uinput,
        // even if Enter-Fn, Mute, or swap_yz changed while the key was held!
        if (val == 0 && forwarded_keycode[raw_code] != 0) {
            uint16_t sent = forwarded_keycode[raw_code];
            forwarded_keycode[raw_code] = 0;
            if (code == held_speedkey_code || sent == held_speedkey_code) {
                held_speedkey_code = 0;
                speedkey_hold_fired = false;
            }
            emit_ev(ufd_kbd, EV_KEY, sent, 0);
            emit_syn(ufd_kbd);
            return;
        }

        // Suppress character-by-character Backspace auto-repeat once word-by-word swipe-delete has engaged
        if (val == 2 && code == KEY_BACKSPACE && gesture == TG_IME_WORD_DELETE) {
            return;
        }

        // --- Hold ENTER = Mechanical Fn Layer (Q..P -> 1..0 & punctuation burst typing!) ---
        if (ime_active && enter_fn_enabled) {
            if (code == KEY_ENTER) {
                if (val == 1) {
                    enter_fn_held = true;
                    enter_fn_used = false;
                    return;
                } else if (val == 2) {
                    if (enter_fn_held && !enter_fn_used) {
                        broadcast("FN_HOLD 1\n");
                    }
                    return;
                } else if (val == 0) {
                    bool was_used = enter_fn_used;
                    enter_fn_held = false;
                    enter_fn_used = false;
                    broadcast("FN_HOLD 0\n");
                    if (!was_used) {
                        emit_key_click(ufd_kbd, KEY_ENTER);
                    }
                    return;
                }
            } else if (enter_fn_held && ch != 0) {
                if (val == 1) {
                    if (!enter_fn_used) {
                        enter_fn_used = true;
                        broadcast("FN_HOLD 1\n");
                    }
                    char msg[32];
                    snprintf(msg, sizeof(msg), "FN_KEY %d\n", code);
                    broadcast(msg);
                }
                return;
            }
        } else if (enter_fn_held && code == KEY_ENTER && val == 0) {
            enter_fn_held = false;
            enter_fn_used = false;
            broadcast("FN_HOLD 0\n");
            return;
        }

        // --- Side Mute Button Held: Ctrl shortcuts inside editor, SpeedKeys strictly OUTSIDE editor! ---
        if (side_mod_held && ch != 0) {
            if (val == 1) {
                side_mod_used = true;
                if (ime_active) {
                    if (ch == 'c' || ch == 'v' || ch == 'x' || ch == 'a' || ch == 'z' || ch == 'y') {
                        char msg[32];
                        snprintf(msg, sizeof(msg), "CTRL %c\n", ch);
                        broadcast(msg);
                    }
                } else {
                    char msg[32];
                    snprintf(msg, sizeof(msg), "SPEEDKEY %c\n", ch);
                    broadcast(msg);
                }
            }
            return;
        }

        // --- iPhone-Style Hold SPACE = 2D Cursor Trackpad (1-thumb & 2-thumb, zero rollover lag!) ---
        if (ime_active && space_cursor_enabled && !enter_fn_held && !side_mod_held && code == KEY_SPACE) {
            if (val == 1) {
                space_phys_held = true;
                space_pending = true;
                space_down_us = t;
                space_release_grace_until_us = 0;
                int s0 = -1;
                if (count_active_slots(&s0, nullptr) == 1 &&
                    slots[s0].x >= 1120 && slots[s0].x <= 2110 && slots[s0].y >= 480) {
                    space_touch_valid = true;
                    space_touch_start_x = slots[s0].x;
                    space_touch_start_y = slots[s0].y;
                }
                return;
            } else if (val == 2) {
                if (space_pending && !space_cursor_mode && (t - space_down_us) >= SPACE_CURSOR_HOLD_US) {
                    latch_space_cursor_mode(t);
                }
                return;
            } else if (val == 0) {
                if (space_pending) {
                    space_pending = false;
                    emit_key_click(ufd_kbd, KEY_SPACE);
                    return;
                }
                if (space_cursor_mode) {
                    space_release_grace_until_us = t + SPACE_RELEASE_GRACE_US;
                    return;
                }
                return;
            }
        }

        // Direct, zero-interception pass-through of ALL physical keys
        if (val == 1) {
            if (!ime_active && speedkey_hold_enabled && ch != 0) {
                held_speedkey_code = code;
                speedkey_hold_fired = false;
            }
            forwarded_keycode[raw_code] = static_cast<uint16_t>(code);
            emit_ev(ufd_kbd, EV_KEY, static_cast<uint16_t>(code), 1);
            emit_syn(ufd_kbd);
        } else if (val == 2) {
            if (forwarded_keycode[raw_code] == 0) return;
            if (!ime_active && speedkey_hold_enabled && ch != 0 && !speedkey_hold_fired) {
                speedkey_hold_fired = true;
                char msg[32];
                snprintf(msg, sizeof(msg), "SPEEDKEY_HOLD %c\n", ch);
                broadcast(msg);
                return;
            }
            emit_ev(ufd_kbd, EV_KEY, forwarded_keycode[raw_code], 2);
            emit_syn(ufd_kbd);
        }
    }

    void handle_side_kpd_event(const struct input_event& ev) {
        if (ev.type != EV_KEY) return;
        if (ev.code == KEY_MUTE) {
            if (ev.value == 1) {
                side_mod_held = true;
                side_mod_used = false;
            } else if (ev.value == 0) {
                side_mod_held = false;
                side_mod_used = false;
            }
        } else if (side_kpd_grabbed) {
            int raw_code = ev.code & 0xFF;
            if (ev.value == 1) {
                forwarded_keycode[raw_code] = ev.code;
            } else if (ev.value == 0) {
                forwarded_keycode[raw_code] = 0;
            }
            emit_ev(ufd_kbd, EV_KEY, ev.code, ev.value);
            emit_syn(ufd_kbd);
        }
    }

    int count_active_slots(int* first_idx, int* second_idx) const {
        int c = 0;
        for (int i = 0; i < MAX_SLOTS; ++i) {
            if (slots[i].active) {
                if (c == 0 && first_idx) *first_idx = i;
                if (c == 1 && second_idx) *second_idx = i;
                ++c;
            }
        }
        return c;
    }

    // Keep gesture thresholds, Swipe geometry and the IPC coordinate system
    // in the original P26 grid even if the driver changes its reported range.
    static int grid(int raw, int low, int high, int extent) {
        const int64_t offset = static_cast<int64_t>(std::clamp(raw, low, high)) - low;
        const int64_t span = static_cast<int64_t>(high) - low;
        return static_cast<int>((offset * extent + span / 2) / span);
    }

    void handle_touch_kbd_event(const struct input_event& ev) {
        // DeviceSettings can switch to D-pad while grabbed. Some shell
        // contexts cannot read sysfs. Preserve those four keys exactly once.
        if (ev.type == EV_KEY && (ev.code == KEY_UP || ev.code == KEY_DOWN ||
                                 ev.code == KEY_LEFT || ev.code == KEY_RIGHT)) {
            if (ev.value == 1) discard_pad_contact();
            emit_ev(ufd_kbd, EV_KEY, ev.code, ev.value);
            emit_syn(ufd_kbd);
            return;
        }
        if (ev.type == EV_ABS) {
            if (ev.code == ABS_MT_SLOT) {
                cur_slot = (ev.value >= 0 && ev.value < slot_count) ? ev.value : -1;
                return;
            }
            if (cur_slot < 0 || cur_slot >= slot_count) return;
            switch (ev.code) {
                case ABS_MT_TRACKING_ID:
                    slots[cur_slot].tracking_id = ev.value;
                    slots[cur_slot].active = (ev.value >= 0);
                    pad_frame_changed = true;
                    break;
                case ABS_MT_POSITION_X:
                    slots[cur_slot].x = grid(ev.value, pad_x_min, pad_x_max, kbd_w);
                    pad_frame_changed = true;
                    break;
                case ABS_MT_POSITION_Y:
                    slots[cur_slot].y = grid(ev.value, pad_y_min, pad_y_max, kbd_h);
                    pad_frame_changed = true;
                    break;
                case ABS_MT_TOUCH_MAJOR:
                    slots[cur_slot].major = ev.value;
                    break;
                default:
                    break;
            }
        } else if (ev.type == EV_SYN && ev.code == SYN_REPORT && pad_frame_changed) {
            // F11 may send a whole frame for ABS_MT_PRESSURE alone. It must
            // neither end a contact nor inject a stationary point into Swipe.
            pad_frame_changed = false;
            process_touch_frame();
        }
    }

    bool in_typing_lockout(int64_t t_us) const {
        if (side_mod_held) return false;
        if (phys_keys_down > 0 || enter_fn_held) return true;
        if (t_us < two_thumb_cooldown_until_us) return true;
        return (t_us - last_mech_key_us) < static_cast<int64_t>(lockout_ms) * 1000LL;
    }

    void process_touch_frame() {
        int64_t t = now_us();
        int s0 = -1, s1 = -1;
        int active_cnt = count_active_slots(&s0, &s1);

        if (active_cnt > 0 && prev_active_count == 0) {
            wheel_vx = 0.0f;
            wheel_vy = 0.0f;
        }

        if (any_viz_subscriber()) {
            for (int i = 0; i < MAX_SLOTS; ++i) {
                if (slots[i].active) {
                    char msg[80];
                    snprintf(msg, sizeof(msg), "VIZ %d %d %d %d 1\n",
                             i, slots[i].x, slots[i].y, slots[i].major);
                    broadcast(msg, true);
                }
            }
            if (active_cnt == 0 && prev_active_count > 0) {
                broadcast("VIZ 0 0 0 0 0\n", true);
            }
        }

        if (!wait_for_pad_release && active_cnt > 0 && !ime_active && !side_mod_held &&
                (t < navigation_resume_us || in_typing_lockout(t))) {
            discard_pad_contact();
        }
        if (wait_for_pad_release) {
            if (active_cnt == 0) wait_for_pad_release = false;
            prev_active_count = active_cnt;
            return;
        }

        // --- Priority 0: Active Hold-SPACE 2D Cursor Trackpad (1-thumb & 2-thumb) ---
        if (space_cursor_mode) {
            if (!ime_active) {
                end_space_cursor_mode();
            } else if (active_cnt == 0) {
                for (int i = 0; i < MAX_SLOTS; ++i) {
                    prev_slot_tracked[i] = false;
                }
                if (!space_phys_held && t >= space_release_grace_until_us) {
                    end_space_cursor_mode();
                }
                prev_active_count = 0;
                return;
            } else {
                space_cursor_had_touch = true;
                int sum_dx = 0;
                int sum_dy = 0;
                for (int i = 0; i < MAX_SLOTS; ++i) {
                    if (slots[i].active) {
                        if (prev_slot_tracked[i]) {
                            int sdx = slots[i].x - prev_slot_x[i];
                            int sdy = slots[i].y - prev_slot_y[i];
                            if ((std::abs(sdx) + std::abs(sdy)) >= 3 &&
                                std::abs(sdx) < 650 && std::abs(sdy) < 500) {
                                sum_dx += sdx;
                                sum_dy += sdy;
                            }
                        }
                        prev_slot_tracked[i] = true;
                        prev_slot_x[i] = slots[i].x;
                        prev_slot_y[i] = slots[i].y;
                    } else {
                        prev_slot_tracked[i] = false;
                    }
                }
                if (sum_dx != 0 || sum_dy != 0) {
                    process_ime_cursor_2d(sum_dx, sum_dy, side_mod_held || is_phys_shift_held());
                }
                prev_active_count = active_cnt;
                return;
            }
        }

        // Early 1-thumb latch: thumb pressed SPACE (not a letter!) and started sliding >=165 units after 165ms
        if (space_pending && space_phys_held && !space_cursor_mode && ime_active &&
            active_cnt == 1 && prev_active_count == 1 && space_touch_valid &&
            (t - space_down_us) >= SPACE_EARLY_SLIDE_US) {
            float sdist = std::hypot(static_cast<float>(slots[s0].x - space_touch_start_x),
                                     static_cast<float>(slots[s0].y - space_touch_start_y));
            if (sdist >= 165.0f) {
                int init_dx = slots[s0].x - last_x;
                int init_dy = slots[s0].y - last_y;
                latch_space_cursor_mode(t);
                if (std::abs(init_dx) < 650 && std::abs(init_dy) < 500 && (init_dx != 0 || init_dy != 0)) {
                    process_ime_cursor_2d(init_dx, init_dy, side_mod_held || is_phys_shift_held());
                }
                prev_active_count = active_cnt;
                return;
            }
        }

        // --- Case 1: All fingers lifted ---
        if (active_cnt == 0) {
            wdel_valid = false;
            space_touch_valid = false;
            if (prev_active_count > 0) {
                on_all_fingers_up(t);
            } else {
                clear_pull_digit_preview();
            }
            prev_active_count = 0;
            return;
        }

        // --- Case 2: 2+ fingers active = Natural Two-Thumb Resting Guard (100% inert!) ---
        if (active_cnt >= 2) {
            cancel_active_ime_gesture();
            stop_wheel_and_touches();
            flick_valid = false;
            wdel_valid = false;
            space_touch_valid = false;
            gesture = TG_MULTITOUCH_2F;
            two_thumb_cooldown_until_us = t + 280000LL;
            prev_active_count = active_cnt;
            return;
        }

        // --- Case 3: Single finger active ---
        int x = slots[s0].x;
        int y = slots[s0].y;

        // Transition from 2 thumbs down to 1 remaining resting thumb -> re-anchor & keep inert!
        if (prev_active_count >= 2 || gesture == TG_MULTITOUCH_2F) {
            primary_slot = s0;
            start_x = last_x = min_x = max_x = x;
            start_y = last_y = min_y = max_y = y;
            start_us = last_move_us = t;
            path_len = 0.0f;
            flick_valid = false;
            wdel_valid = false;
            est_vx = est_vy = 0.0f;
            stroke_buf.clear();
            stroke_buf.push_back(StrokePt{x, y, 0});
            gesture = ime_active ? TG_IME_CLASSIFYING : TG_NONE;
            two_thumb_cooldown_until_us = t + 260000LL;
            prev_active_count = active_cnt;
            return;
        }

        if (prev_active_count == 0) {
            primary_slot = s0;
            start_x = last_x = min_x = max_x = x;
            start_y = last_y = min_y = max_y = y;
            start_us = last_move_us = t;
            path_len = 0.0f;
            accum_x = accum_y = 0;
            wdel_steps_emitted = 0;
            page_fired = false;
            est_vx = est_vy = 0.0f;
            stroke_buf.clear();
            stroke_buf.push_back(StrokePt{x, y, 0});

            flick_valid = (ime_active && phys_keys_down == 0 && !enter_fn_held && t >= two_thumb_cooldown_until_us);
            if (track_flick && flick_valid && !ime_sensitive && !side_mod_held) {
                flick_token = (flick_token % 1000000) + 1;
                char start[48];
                snprintf(start, sizeof(start), "F_BEGIN %d\n", flick_token);
                broadcast(start);
            }
            flick_start_x = x;
            flick_start_y = y;
            flick_start_us = t;
            flick_path_len = 0.0f;

            bool only_bksp_or_none = (phys_keys_down == 0 || (phys_keys_down == 1 && wdel_backspace_held));
            bool in_bksp_zone = (x >= 2835 && y >= 285 && y <= 885) ||
                                (!ime_glide_enabled && x >= 2400 && y >= 260 && y <= 885);
            wdel_valid = (ime_active && word_delete_enabled && only_bksp_or_none &&
                          !enter_fn_held && !side_mod_held &&
                          t >= two_thumb_cooldown_until_us && in_bksp_zone);
            wdel_start_x = x;
            wdel_start_y = y;

            pull_digit_col = -1;
            pull_digit_preview_sent = false;
            pull_digit_candidate = (ime_active && pull_digit_enabled &&
                                    phys_keys_down == 0 && !enter_fn_held && !side_mod_held &&
                                    !in_typing_lockout(t) &&
                                    y >= 0 && y <= 265);

            space_touch_valid = (x >= 1120 && x <= 2110 && y >= 480);
            space_touch_start_x = x;
            space_touch_start_y = y;

            if (side_mod_held) {
                side_mod_used = true;
                gesture = ime_active ? TG_IME_CURSOR_2D : TG_NAV_POINTER;
                prev_active_count = active_cnt;
                return;
            }

            if (ime_active) {
                gesture = TG_IME_CLASSIFYING;
            } else {
                assign_nav_gesture(effective_profile());
            }
            prev_active_count = active_cnt;
            return;
        }

        if (s0 != primary_slot) {
            primary_slot = s0;
            start_x = last_x = min_x = max_x = x;
            start_y = last_y = min_y = max_y = y;
            path_len = 0.0f;
            flick_valid = false;
            wdel_valid = false;
            clear_pull_digit_preview();
            est_vx = est_vy = 0.0f;
            stroke_buf.clear();
            stroke_buf.push_back(StrokePt{x, y, 0});
            last_move_us = t;
            return;
        }

        int dx = x - last_x;
        int dy = y - last_y;
        int total_dx = x - start_x;
        int total_dy = y - start_y;
        float step_dist = std::hypot(static_cast<float>(dx), static_cast<float>(dy));
        path_len += step_dist;

        if (flick_valid) {
            if (phys_keys_down > 0 || enter_fn_held || t < two_thumb_cooldown_until_us || y > flick_start_y + 30) {
                flick_valid = false;
            } else {
                flick_path_len += step_dist;
            }
        }

        float dt_s = std::fmax(0.002f, static_cast<float>(t - last_move_us) * 1e-6f);
        int dt_ms = static_cast<int>((t - last_move_us) / 1000LL);

        last_x = x;
        last_y = y;
        if (x < min_x) min_x = x;
        if (x > max_x) max_x = x;
        if (y < min_y) min_y = y;
        if (y > max_y) max_y = y;
        last_move_us = t;

        if (side_mod_held) {
            side_mod_used = true;
            if (ime_active) process_ime_cursor_2d(dx, dy, true);
            else emit_pointer_delta(dx, dy);
            prev_active_count = active_cnt;
            return;
        }

        // Lockout-proof Backspace Swipe-Left Word Delete: responds immediately even right after typing a typo!
        bool only_bksp_or_none = (phys_keys_down == 0 || (phys_keys_down == 1 && wdel_backspace_held));
        if (!ime_active || !word_delete_enabled || !only_bksp_or_none ||
            enter_fn_held || t < two_thumb_cooldown_until_us) {
            wdel_valid = false;
        }
        if (gesture == TG_IME_WORD_DELETE) {
            if (!word_delete_enabled) {
                cancel_active_ime_gesture();
            } else {
                process_ime_word_delete(x - wdel_start_x);
            }
            prev_active_count = active_cnt;
            return;
        }
        if (wdel_valid) {
            int w_dx = x - wdel_start_x;
            int w_dy = y - wdel_start_y;
            if (w_dx > 55 || std::abs(w_dy) > 235) {
                wdel_valid = false;
            } else if (w_dx <= -145 && std::abs(w_dx) > static_cast<int>(1.40f * std::abs(w_dy))) {
                clear_pull_digit_preview();
                gesture = TG_IME_WORD_DELETE;
                flick_valid = false;
                process_ime_word_delete(w_dx);
                prev_active_count = active_cnt;
                return;
            }
        }

        // A single, new stroke can start during the anti-brush interval.
        // Retain the origin and elapsed time, but never start navigation,
        // pull-digit or a new deletion from a point inside that stroke.
        if (in_typing_lockout(t)) {
            clear_pull_digit_preview();
            stop_wheel_and_touches();
            if (ime_active && ime_glide_enabled && !ime_sensitive && phys_keys_down==0 &&
                !enter_fn_held && !side_mod_held && t>=two_thumb_cooldown_until_us &&
                last_mech_key_us<=start_us && active_cnt==1 &&
                (gesture==TG_IME_CLASSIFYING || gesture==TG_IME_GLIDE)) {
                if(stroke_buf.size()<512)stroke_buf.push_back(StrokePt{x,y,dt_ms});
                if(gesture==TG_IME_CLASSIFYING && t-start_us>=80000 &&
                        !wdel_valid && deliberate_after_key())
                    promote_to_ime_glide();
                else if(gesture==TG_IME_GLIDE) {
                    char msg[80];
                    snprintf(msg,sizeof(msg),"G_MOVE %d %d %d\n",x,y,dt_ms);
                    broadcast(msg);
                }
                prev_active_count=active_cnt;
                return;
            }
            if(gesture==TG_IME_GLIDE)cancel_active_ime_gesture();
            start_x = min_x = max_x = x;
            start_y = min_y = max_y = y;
            start_us = t;
            path_len = 0.0f;
            stroke_buf.clear();
            stroke_buf.push_back(StrokePt{x, y, 0});
            prev_active_count = active_cnt;
            return;
        }

        est_vx = 0.65f * est_vx + 0.35f * (static_cast<float>(dx) / dt_s);
        est_vy = 0.65f * est_vy + 0.35f * (static_cast<float>(dy) / dt_s);

        if (stroke_buf.size() < 512) {
            stroke_buf.push_back(StrokePt{x, y, dt_ms});
        }
        int64_t dur_ms = (t - start_us) / 1000LL;

        if (gesture == TG_NONE && !ime_active) {
            assign_nav_gesture(effective_profile());
        }

        switch (gesture) {
            case TG_NAV_TOUCH_SCROLL:
            case TG_NAV_WHEEL_SCROLL:
            case TG_NAV_DPAD:
            case TG_NAV_POINTER:
            case TG_NAV_PAGE:
            case TG_NAV_MEDIA:
                if (!ime_active) {
                    process_nav_move(dx, dy, total_dx, total_dy);
                }
                break;

            case TG_IME_CLASSIFYING:
                process_ime_classify_move(x, y, total_dx, total_dy, dt_ms, dur_ms);
                break;

            case TG_IME_PULL_DIGIT: {
                int horiz_span = max_x - min_x;
                // If finger turns horizontally into a word swipe (e.g. I->N->F->O) or reverses back upward,
                // cancel digit preview immediately and promote the full trace from t=0 to Swipe-to-Type!
                if (!pull_digit_enabled || std::abs(total_dx) > 145 || horiz_span > 165 || y < max_y - 95) {
                    clear_pull_digit_preview();
                    if (ime_glide_enabled && !ime_sensitive && horiz_span >= 145) {
                        promote_to_ime_glide();
                    } else {
                        gesture = TG_IME_CLASSIFYING;
                    }
                }
                break;
            }

            case TG_IME_WORD_DELETE:
                process_ime_word_delete(x - wdel_start_x);
                break;

            case TG_IME_CURSOR_2D:
                process_ime_cursor_2d(dx, dy, ime_shift_active);
                break;

            case TG_IME_GLIDE: {
                char msg[80];
                snprintf(msg, sizeof(msg), "G_MOVE %d %d %d\n", x, y, dt_ms);
                broadcast(msg);
                break;
            }
            default:
                break;
        }

        prev_active_count = active_cnt;
    }

    void assign_nav_gesture(Profile p) {
        switch (p) {
            case PROF_TOUCH_SCROLL:  gesture = TG_NAV_TOUCH_SCROLL; break;
            case PROF_WHEEL_SCROLL:  gesture = TG_NAV_WHEEL_SCROLL; break;
            case PROF_DPAD_TERM:     gesture = TG_NAV_DPAD; break;
            case PROF_POINTER_1TO1:  gesture = TG_NAV_POINTER; break;
            case PROF_DISCRETE_PAGE: gesture = TG_NAV_PAGE; break;
            case PROF_MEDIA_SCRUB:   gesture = TG_NAV_MEDIA; break;
        }
    }

    void emit_pointer_delta(int dx, int dy) {
        float speed = std::hypot(static_cast<float>(dx), static_cast<float>(dy));
        float accel = 0.55f + std::fmin(1.45f, speed * 0.018f);
        int rx = static_cast<int>(std::round(dx * accel));
        int ry = static_cast<int>(std::round(dy * accel * 1.35f));
        if (rx != 0 || ry != 0) {
            if (rx != 0) emit_ev(ufd_mouse, EV_REL, REL_X, rx);
            if (ry != 0) emit_ev(ufd_mouse, EV_REL, REL_Y, ry);
            emit_syn(ufd_mouse);
        }
    }

    void process_nav_move(int dx, int dy, int total_dx, int total_dy) {
        switch (gesture) {
            case TG_NAV_TOUCH_SCROLL: {
                if (!vtouch_down) {
                    float dist = std::hypot(static_cast<float>(total_dx), static_cast<float>(total_dy));
                    if (dist < 48.0f) return;
                    float ax = (total_dx < 0) ? 960.0f : (total_dx > 0 ? 480.0f : 720.0f);
                    float ay = (total_dy < 0) ? 1020.0f : (total_dy > 0 ? 420.0f : 720.0f);
                    vtouch_begin(ax, ay);
                    float sx = (std::abs(total_dx) > std::abs(total_dy))
                                   ? std::copysign(30.0f, static_cast<float>(total_dx))
                                   : static_cast<float>(total_dx) * 0.45f;
                    float sy = (std::abs(total_dy) >= std::abs(total_dx))
                                   ? std::copysign(30.0f, static_cast<float>(total_dy))
                                   : static_cast<float>(total_dy) * 0.45f;
                    vtouch_move(vtouch_x + sx, vtouch_y + sy);
                } else {
                    float nx = vtouch_x + static_cast<float>(dx) * (0.48f * scroll_gain);
                    float ny = vtouch_y + static_cast<float>(dy) * (1.15f * scroll_gain);
                    if (ny < 110.0f || ny > 1330.0f || nx < 70.0f || nx > 1370.0f) {
                        vtouch_end();
                        vtouch_begin(720.0f, 720.0f);
                        vtouch_move(720.0f + std::copysign(26.0f, static_cast<float>(dx)),
                                    720.0f + std::copysign(26.0f, static_cast<float>(dy)));
                    } else {
                        vtouch_move(nx, ny);
                    }
                }
                break;
            }
            case TG_NAV_WHEEL_SCROLL: {
                int v_hi = static_cast<int>(std::round(dy * 0.65f * scroll_gain));
                int h_hi = static_cast<int>(std::round(-dx * 0.35f * scroll_gain));
                if (v_hi != 0 || h_hi != 0) {
                    if (v_hi != 0) emit_ev(ufd_mouse, EV_REL, REL_WHEEL_HI_RES, v_hi);
                    if (h_hi != 0) emit_ev(ufd_mouse, EV_REL, REL_HWHEEL_HI_RES, h_hi);
                    emit_syn(ufd_mouse);
                }
                break;
            }
            case TG_NAV_DPAD: {
                accum_x += dx;
                accum_y += dy;
                while (accum_x >= 250)  { accum_x -= 250; emit_key_click(ufd_kbd, KEY_RIGHT); }
                while (accum_x <= -250) { accum_x += 250; emit_key_click(ufd_kbd, KEY_LEFT); }
                while (accum_y >= 225)  { accum_y -= 225; emit_key_click(ufd_kbd, KEY_DOWN); }
                while (accum_y <= -225) { accum_y += 225; emit_key_click(ufd_kbd, KEY_UP); }
                break;
            }
            case TG_NAV_POINTER: {
                emit_pointer_delta(dx, dy);
                break;
            }
            case TG_NAV_PAGE: {
                if (!page_fired) {
                    if (total_dy < -250 || total_dx < -450) {
                        emit_key_click(ufd_kbd, KEY_PAGEDOWN);
                        page_fired = true;
                    } else if (total_dy > 250 || total_dx > 450) {
                        emit_key_click(ufd_kbd, KEY_PAGEUP);
                        page_fired = true;
                    }
                }
                break;
            }
            case TG_NAV_MEDIA: {
                accum_x += dx;
                accum_y += dy;
                if (std::abs(total_dx) >= std::abs(total_dy)) {
                    while (accum_x >= 260)  { accum_x -= 260; emit_key_click(ufd_kbd, KEY_RIGHT); }
                    while (accum_x <= -260) { accum_x += 260; emit_key_click(ufd_kbd, KEY_LEFT); }
                } else if (start_x >= kbd_w / 2) {
                    while (accum_y <= -165) { accum_y += 165; emit_key_click(ufd_kbd, KEY_VOLUMEUP); }
                    while (accum_y >= 165)  { accum_y -= 165; emit_key_click(ufd_kbd, KEY_VOLUMEDOWN); }
                } else {
                    while (accum_y <= -165) { accum_y += 165; emit_key_click(ufd_kbd, KEY_BRIGHTNESSUP); }
                    while (accum_y >= 165)  { accum_y -= 165; emit_key_click(ufd_kbd, KEY_BRIGHTNESSDOWN); }
                }
                break;
            }
            default:
                break;
        }
    }

    bool deliberate_after_key() const {
        if(start_us-last_mech_key_us<50000 || max_x-min_x<280 || path_len<360.f)return false;
        // A long straight path ("pour") is intentional evidence too.
        // Exclude short hooks, even those with a sharp reversal.
        float chord=std::hypot(float(last_x-start_x),float(last_y-start_y));
        return max_x-min_x>=1050 || (path_len>=960.f && path_len-chord>=180.f);
    }

    void promote_to_ime_glide() {
        if (!ime_glide_enabled || ime_sensitive) {
            gesture = TG_IME_CLASSIFYING;
            return;
        }
        gesture = TG_IME_GLIDE;
        std::string batch;
        batch.reserve(stroke_buf.size() * 24 + 32);
        char line[64];
        int sx = stroke_buf.empty() ? start_x : stroke_buf[0].x;
        int sy = stroke_buf.empty() ? start_y : stroke_buf[0].y;
        snprintf(line, sizeof(line), "G_START %d %d\n", sx, sy);
        batch.append(line);
        for (size_t i = 1; i < stroke_buf.size(); ++i) {
            snprintf(line, sizeof(line), "G_MOVE %d %d %d\n",
                     stroke_buf[i].x, stroke_buf[i].y, stroke_buf[i].dt_ms);
            batch.append(line);
        }
        broadcast(batch.c_str());
    }

    void process_ime_classify_move(int x, int y, int total_dx, int total_dy, int dt_ms, int64_t dur_ms) {
        (void)x; (void)dt_ms; (void)dur_ms;

        // 0. Top-row (Q..P) strict single-column vertical Pull-Down -> live 1..0 preview & digit input!
        if (pull_digit_candidate) {
            if (!pull_digit_enabled || std::abs(total_dx) > 135 || (max_x - min_x) > 155 || y < start_y - 45) {
                pull_digit_candidate = false;
            } else if (total_dy >= 165) {
                gesture = TG_IME_PULL_DIGIT;
                pull_digit_col = std::max(0, std::min(9, (start_x * 10) / std::max(1, kbd_w)));
                pull_digit_preview_sent = true;
                char msg[32];
                snprintf(msg, sizeof(msg), "PULL_PREVIEW %d\n", pull_digit_col);
                broadcast(msg);
                return;
            }
        }

        float dist = std::hypot(static_cast<float>(total_dx), static_cast<float>(total_dy));
        if (dist < 145.0f) return;

        // 1. Swipe Left starting on Backspace / right edge (x >= 2835, y in 285..885) -> Word Delete
        if (!in_typing_lockout(start_us) && word_delete_enabled && start_x >= 2835 && start_y >= 285 && start_y <= 885 &&
            total_dx <= -145 && std::abs(total_dx) > static_cast<int>(1.40f * std::abs(total_dy))) {
            clear_pull_digit_preview();
            wdel_start_x = start_x;
            wdel_start_y = start_y;
            gesture = TG_IME_WORD_DELETE;
            process_ime_word_delete(total_dx);
            return;
        }

        // 2. Steep upward motion -> keep classifying as potential BB10 Flick-Up unless it spans horizontally
        if (total_dy < -110 && (-total_dy) > static_cast<int>(1.65f * std::abs(total_dx)) &&
            (max_x - min_x) < 235) {
            return;
        }

        // 3. Deliberate multi-key horizontal/diagonal word glide -> promote full stroke from t=0!
        if (ime_glide_enabled && !ime_sensitive && (max_x - min_x) >= 145) {
            promote_to_ime_glide();
        }
    }

    void process_ime_word_delete(int total_dx) {
        int target_steps = 0;
        if (total_dx <= -145) {
            target_steps = 1 + (-total_dx - 145) / 345;
        }
        while (wdel_steps_emitted < target_steps) {
            ++wdel_steps_emitted;
            broadcast("WDEL -1\n");
        }
        while (wdel_steps_emitted > target_steps && wdel_steps_emitted > 0) {
            --wdel_steps_emitted;
            broadcast("WDEL 1\n");
        }
    }

    void process_ime_cursor_2d(int dx, int dy, bool select_text) {
        if (std::abs(dx) > 2 * std::abs(dy)) {
            accum_y = static_cast<int>(accum_y * 0.82f);
        } else if (std::abs(dy) > 2 * std::abs(dx)) {
            accum_x = static_cast<int>(accum_x * 0.88f);
        }
        accum_x += dx;
        accum_y += dy;

        int steps_x = 0;
        int steps_y = 0;
        while (accum_x >= 115)  { accum_x -= 115; ++steps_x; }
        while (accum_x <= -115) { accum_x += 115; --steps_x; }
        while (accum_y >= 210)  { accum_y -= 210; ++steps_y; }
        while (accum_y <= -210) { accum_y += 210; --steps_y; }

        if (steps_x == 0 && steps_y == 0) return;

        if (has_authenticated_client()) {
            char msg[64];
            snprintf(msg, sizeof(msg), "CURSOR_STEP %d %d %d\n",
                     steps_x, steps_y, select_text ? 1 : 0);
            broadcast(msg);
            return;
        }

        auto send_arrow = [&](uint16_t key) {
            if (select_text) {
                emit_ev(ufd_kbd, EV_KEY, KEY_LEFTSHIFT, 1);
                emit_syn(ufd_kbd);
            }
            emit_key_click(ufd_kbd, key);
            if (select_text) {
                emit_ev(ufd_kbd, EV_KEY, KEY_LEFTSHIFT, 0);
                emit_syn(ufd_kbd);
            }
        };
        while (steps_x > 0) { --steps_x; send_arrow(KEY_RIGHT); }
        while (steps_x < 0) { ++steps_x; send_arrow(KEY_LEFT); }
        while (steps_y > 0) { --steps_y; send_arrow(KEY_DOWN); }
        while (steps_y < 0) { ++steps_y; send_arrow(KEY_UP); }
    }

    void on_all_fingers_up(int64_t t) {
        int64_t dur_ms = (t - start_us) / 1000LL;

        if (!ime_active && dur_ms < 185 && path_len < 105.0f && !in_typing_lockout(t)) {
            if (gesture == TG_NAV_POINTER) {
                emit_key_click(ufd_mouse, BTN_LEFT);
            } else if (gesture == TG_NAV_MEDIA && (t - last_tap_up_us) < 300000LL) {
                emit_key_click(ufd_kbd, KEY_PLAYPAUSE);
                last_tap_up_us = 0;
            } else {
                last_tap_up_us = t;
                last_tap_x = last_x;
                last_tap_y = last_y;
            }
        }

        if (gesture == TG_NAV_WHEEL_SCROLL && !ime_active && !in_typing_lockout(t)) {
            if (std::hypot(est_vx, est_vy) > 380.0f) {
                wheel_vy = (est_vy / 120.0f) * 0.65f * scroll_gain;
                wheel_vx = (-est_vx / 120.0f) * 0.35f * scroll_gain;
            }
        } else if (gesture == TG_IME_PULL_DIGIT) {
            int p_dx = last_x - start_x;
            int p_dy = last_y - start_y;
            int col = pull_digit_col;
            bool valid_commit = (pull_digit_enabled && ime_active && col >= 0 && col <= 9 &&
                                 p_dy >= 220 && std::abs(p_dx) <= 145 &&
                                 (max_x - min_x) <= 165 && dur_ms <= 750);
            clear_pull_digit_preview();
            if (valid_commit) {
                char msg[32];
                snprintf(msg, sizeof(msg), "PULL_DIGIT %d\n", col);
                broadcast(msg);
            }
        } else if (gesture == TG_IME_WORD_DELETE || wdel_steps_emitted > 0) {
            wdel_steps_emitted = 0;
            broadcast("WDEL_END\n");
        } else if (gesture == TG_IME_CLASSIFYING || gesture == TG_IME_GLIDE) {
            // Check BB10 Flick-Up using the preserved flick_start_* origin so multi-frame upward flicks
            // immediately after typing letters work reliably during lockout!
            int f_dx = last_x - flick_start_x;
            int f_dy = last_y - flick_start_y;
            int64_t f_dur_ms = (t - flick_start_us) / 1000LL;
            float f_disp = std::hypot(static_cast<float>(f_dx), static_cast<float>(f_dy));
            float f_straight = (flick_path_len > 1.0f) ? (f_disp / flick_path_len) : 1.0f;

            bool is_flick_up = (flick_valid && !ime_sensitive &&
                                f_dur_ms < 380 && f_straight > 0.80f &&
                                f_dy < -215 &&
                                (-f_dy) > static_cast<int>(1.55f * std::abs(f_dx)));
            if (is_flick_up) {
                if (gesture == TG_IME_GLIDE) broadcast("G_CANCEL\n");
                int col = (flick_start_x < kbd_w / 3) ? 0 : ((flick_start_x < (2 * kbd_w) / 3) ? 1 : 2);
                char msg[32];
                if (track_flick) snprintf(msg, sizeof(msg), "FLICK %d %d\n", col, flick_token);
                else snprintf(msg, sizeof(msg), "FLICK %d\n", col);
                broadcast(msg);
            } else if (gesture == TG_IME_GLIDE) {
                bool guarded=in_typing_lockout(start_us);
                if ((max_x - min_x) >= 280 && path_len >= 360.0f && dur_ms >= 90 &&
                    !ime_sensitive && ime_glide_enabled && phys_keys_down==0 &&
                    (!guarded || deliberate_after_key())) {
                    char msg[64];
                    snprintf(msg, sizeof(msg), guarded ? "G_END %d %d 1\n" : "G_END %d %d\n", last_x, last_y);
                    broadcast(msg);
                } else {
                    broadcast("G_CANCEL\n");
                }
            }
        }

        clear_pull_digit_preview();
        flick_valid = false;
        wdel_valid = false;
        release_virtual_touches();
        gesture = TG_NONE;
    }

    void step_inertia_120hz() {
        if (ime_active || in_typing_lockout(now_us())) {
            wheel_vx = 0.0f;
            wheel_vy = 0.0f;
            return;
        }
        if (std::fabs(wheel_vx) < 0.8f && std::fabs(wheel_vy) < 0.8f) {
            wheel_vx = 0.0f;
            wheel_vy = 0.0f;
            return;
        }
        int vy_i = static_cast<int>(std::round(wheel_vy));
        int vx_i = static_cast<int>(std::round(wheel_vx));
        if (vy_i != 0 || vx_i != 0) {
            if (vy_i != 0) emit_ev(ufd_mouse, EV_REL, REL_WHEEL_HI_RES, vy_i);
            if (vx_i != 0) emit_ev(ufd_mouse, EV_REL, REL_HWHEEL_HI_RES, vx_i);
            emit_syn(ufd_mouse);
        }
        wheel_vx *= 0.942f;
        wheel_vy *= 0.942f;
    }

    void accept_new_clients() {
        while (true) {
            struct sockaddr_in peer {};
            socklen_t plen = sizeof(peer);
            int cfd = accept(listen_fd, reinterpret_cast<struct sockaddr*>(&peer), &plen);
            if (cfd < 0) break;

            if (peer.sin_family != AF_INET ||
                peer.sin_addr.s_addr != htonl(INADDR_LOOPBACK) ||
                !verify_peer_socket_uid(ntohs(peer.sin_port))) {
                close(cfd);
                continue;
            }

            int one = 1;
            setsockopt(cfd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
            fcntl(cfd, F_SETFL, O_NONBLOCK);

            ClientConn conn;
            conn.fd = cfd;
            conn.authenticated = false;
            conn.viz_subscribed = false;
            conn.challenge_nonce = random_hex(16);
            send_raw(cfd, "CHALLENGE " + conn.challenge_nonce + "\n");
            clients.push_back(std::move(conn));
        }
    }

    bool handle_auth_line(ClientConn& c, const std::string& line) {
        char c_nonce[80] = {0};
        char c_mac[80] = {0};
        if (sscanf(line.c_str(), "AUTH %79s %79s", c_nonce, c_mac) != 2) {
            maybe_push_secret_to_app(false);
            return false;
        }
        std::string client_nonce(c_nonce);
        std::string client_mac(c_mac);
        if (client_nonce.size() < 16 || ipc_secret_hex.size() != 64) {
            return false;
        }
        std::string expected = Sha256::hex(ipc_secret_hex + ":" + c.challenge_nonce + ":" + client_nonce + ":c2s");
        if (!ct_equal(expected, client_mac)) {
            maybe_push_secret_to_app(false);
            return false;
        }
        c.authenticated = true;
        std::string server_mac = Sha256::hex(ipc_secret_hex + ":" + client_nonce + ":" + c.challenge_nonce + ":s2c");
        send_raw(c.fd, "AUTH_OK " + server_mac + "\n");
        send_hello(c.fd);
        return true;
    }

    void handle_client_line(const std::string& line, ClientConn* client = nullptr) {
        int a = 0, b = 0, s = 0;
        if (line == "F_TRACK 1") { track_flick = true; return; }
        // Restart only our Shizuku instance and only for an authenticated client.
        if (line == "SHIZUKU_RESTART") {
            if (started_by_shizuku && client && client->authenticated) g_running = 0;
            return;
        }
        if (sscanf(line.c_str(), "IME %d %d %d", &a, &b, &s) >= 1) {
            bool next_active = (a != 0);
            if (!next_active) {
                space_pending = false;
                end_space_cursor_mode();
            }
            if (next_active != ime_active) {
                discard_pad_contact();
                // A chat composer may close and reopen its InputConnection.
                // Only delay navigation, never an editor's next Swipe.
                navigation_resume_us = next_active ? 0 : now_us() + lockout_ms * 1000LL;
            }
            if (next_active) {
                stop_wheel_and_touches();
            }
            ime_active = next_active;
            if (line.size() >= 7) ime_glide_enabled = (b != 0);
            ime_sensitive = (s != 0);
        } else if (sscanf(line.c_str(), "PROFILE %d", &a) == 1) {
            if (a >= 0 && a <= 5) {
                app_profile = static_cast<Profile>(a);
                stop_wheel_and_touches();
                char msg[64];
                snprintf(msg, sizeof(msg), "MODE %d %d\n",
                         static_cast<int>(override_mode), static_cast<int>(app_profile));
                broadcast(msg);
            }
        } else if (sscanf(line.c_str(), "OVERRIDE %d", &a) == 1) {
            if (a >= 0 && a < static_cast<int>(OVR_COUNT)) {
                override_mode = static_cast<OverrideMode>(a);
                stop_wheel_and_touches();
                set_kbd_backlight_hint(override_mode == OVR_POINTER ? 180 : 60);
                char msg[64];
                snprintf(msg, sizeof(msg), "MODE %d %d\n",
                         static_cast<int>(override_mode), static_cast<int>(app_profile));
                broadcast(msg);
            }
        } else if (sscanf(line.c_str(), "SHIFT %d", &a) == 1) {
            ime_shift_active = (a != 0);
        } else if (sscanf(line.c_str(), "LED %d", &a) == 1) {
            set_kbd_backlight_hint(a);
        } else if (strncmp(line.c_str(), "CFG ", 4) == 0) {
            const char* p = line.c_str() + 4;
            const char* tok = nullptr;
            bool prev_swap = swap_yz;
            if ((tok = strstr(p, "swap_yz=")) != nullptr) swap_yz = (atoi(tok + 8) != 0);
            if ((tok = strstr(p, "scroll_gain=")) != nullptr) {
                float g = std::strtof(tok + 12, nullptr);
                if (g >= 0.3f && g <= 4.0f) scroll_gain = g;
            }
            if ((tok = strstr(p, "lockout_ms=")) != nullptr) {
                int l = atoi(tok + 11);
                if (l >= 50 && l <= 800) lockout_ms = l;
            }
            if ((tok = strstr(p, "speedkey=")) != nullptr) speedkey_hold_enabled = (atoi(tok + 9) != 0);
            if ((tok = strstr(p, "enter_fn=")) != nullptr) enter_fn_enabled = (atoi(tok + 9) != 0);
            if ((tok = strstr(p, "space_cursor=")) != nullptr) {
                space_cursor_enabled = (atoi(tok + 13) != 0);
                if (!space_cursor_enabled) {
                    space_pending = false;
                    end_space_cursor_mode();
                }
            }
            if ((tok = strstr(p, "pull_digit=")) != nullptr) {
                pull_digit_enabled = (atoi(tok + 11) != 0);
                if (!pull_digit_enabled) {
                    clear_pull_digit_preview();
                    if (gesture == TG_IME_PULL_DIGIT) gesture = TG_NONE;
                }
            }
            if ((tok = strstr(p, "word_delete=")) != nullptr) {
                word_delete_enabled = (atoi(tok + 12) != 0);
                if (!word_delete_enabled) {
                    wdel_valid = false;
                    if (gesture == TG_IME_WORD_DELETE || wdel_steps_emitted > 0) {
                        wdel_steps_emitted = 0;
                        gesture = TG_NONE;
                        broadcast("WDEL_END\n");
                    }
                }
            }
            if ((tok = strstr(p, "viz=")) != nullptr && client != nullptr) {
                client->viz_subscribed = (atoi(tok + 4) != 0);
            }
            if (prev_swap != swap_yz) {
                for (const auto& cl : clients) {
                    if (cl.authenticated) send_hello(cl.fd);
                }
            }
        } else if (line == "PING") {
            if (client != nullptr) send_raw(client->fd, "PONG\n");
        }
    }

    void on_client_disconnected() {
        bool any_auth = false;
        for (const auto& cl : clients) {
            if (cl.authenticated) { any_auth = true; break; }
        }
        if (!any_auth) {
            space_pending = false;
            end_space_cursor_mode();
            discard_pad_contact();
            ime_sensitive = false;
            enter_fn_held = false;
            enter_fn_used = false;
            release_all_forwarded_keys();
        }
    }

    bool read_client_data(ClientConn& c) {
        char buf[512];
        while (true) {
            ssize_t n = recv(c.fd, buf, sizeof(buf), 0);
            if (n > 0) {
                c.rx_buf.append(buf, static_cast<size_t>(n));
                size_t pos = 0;
                while ((pos = c.rx_buf.find('\n')) != std::string::npos) {
                    std::string line = c.rx_buf.substr(0, pos);
                    if (!line.empty() && line.back() == '\r') line.pop_back();
                    c.rx_buf.erase(0, pos + 1);
                    if (line.empty()) continue;
                    if (!c.authenticated) {
                        if (!handle_auth_line(c, line)) return false;
                    } else {
                        handle_client_line(line, &c);
                    }
                }
                if (c.rx_buf.size() > 4096) return false;
            } else if (n == 0) {
                return false;
            } else {
                if (errno == EAGAIN || errno == EWOULDBLOCK) return true;
                return false;
            }
        }
    }

    void run_loop() {
        int64_t next_physics_us = now_us() + 8333LL;
        while (g_running) {
            int64_t loop_now = now_us();
            bool physics_active = (std::fabs(wheel_vx) >= 0.8f || std::fabs(wheel_vy) >= 0.8f);
            int timeout_ms = -1;
            auto cap_deadline = [&](int64_t deadline_us) {
                int64_t rem_us = deadline_us - loop_now;
                int ms = (rem_us <= 0) ? 0 : static_cast<int>((rem_us + 999LL) / 1000LL);
                if (timeout_ms < 0 || ms < timeout_ms) timeout_ms = ms;
            };
            if (physics_active) {
                cap_deadline(next_physics_us);
            }
            if (space_pending && !space_cursor_mode) {
                cap_deadline(space_down_us + SPACE_CURSOR_HOLD_US);
            }
            if (space_cursor_mode && !space_phys_held &&
                count_active_slots(nullptr, nullptr) == 0 &&
                space_release_grace_until_us > 0) {
                cap_deadline(space_release_grace_until_us);
            }

            std::vector<struct pollfd> pfds;
            pfds.reserve(4 + clients.size());
            pfds.push_back({fd_touch_kbd, POLLIN, 0});
            pfds.push_back({fd_phys_kbd, POLLIN, 0});
            if (fd_side_kpd >= 0) pfds.push_back({fd_side_kpd, POLLIN, 0});
            pfds.push_back({listen_fd, POLLIN, 0});
            size_t client_offset = pfds.size();
            for (const auto& c : clients) {
                pfds.push_back({c.fd, POLLIN, 0});
            }

            int rc = poll(pfds.data(), static_cast<nfds_t>(pfds.size()), timeout_ms);
            if (rc < 0 && errno != EINTR) break;
            if ((pfds[0].revents | pfds[1].revents |
                    (fd_side_kpd >= 0 ? pfds[2].revents : 0)) & (POLLERR | POLLHUP | POLLNVAL)) {
                fprintf(stderr, "[p26-touchd] Input disconnected, releasing devices\n");
                break;
            }

            if (pfds[0].revents & POLLIN) {
                struct input_event ev {};
                while (read(fd_touch_kbd, &ev, sizeof(ev)) == sizeof(ev)) {
                    handle_touch_kbd_event(ev);
                }
            }
            if (pfds[1].revents & POLLIN) {
                struct input_event ev {};
                while (read(fd_phys_kbd, &ev, sizeof(ev)) == sizeof(ev)) {
                    handle_phys_kbd_event(ev);
                }
            }
            size_t idx = 2;
            if (fd_side_kpd >= 0) {
                if (pfds[idx].revents & POLLIN) {
                    struct input_event ev {};
                    while (read(fd_side_kpd, &ev, sizeof(ev)) == sizeof(ev)) {
                        handle_side_kpd_event(ev);
                    }
                }
                ++idx;
            }
            if (pfds[idx].revents & POLLIN) {
                accept_new_clients();
            }

            bool dropped = false;
            for (int ci = static_cast<int>(clients.size()) - 1; ci >= 0; --ci) {
                size_t p_idx = client_offset + static_cast<size_t>(ci);
                if (p_idx < pfds.size() && (pfds[p_idx].revents & (POLLIN | POLLHUP | POLLERR))) {
                    if (!read_client_data(clients[static_cast<size_t>(ci)])) {
                        close(clients[static_cast<size_t>(ci)].fd);
                        clients.erase(clients.begin() + ci);
                        dropped = true;
                    }
                }
            }
            if (dropped) on_client_disconnected();

            int64_t t = now_us();
            tick_timers(t);
            if (physics_active && t >= next_physics_us) {
                step_inertia_120hz();
                next_physics_us = t + 8333LL;
            } else if (!physics_active) {
                next_physics_us = t + 8333LL;
            }
        }
    }
};

void kill_previous_instance() {
    FILE* fp = fopen(PID_FILE, "r");
    if (!fp) return;
    int old_pid = 0;
    if (fscanf(fp, "%d", &old_pid) == 1 && old_pid > 1 && old_pid != getpid()) {
        kill(old_pid, SIGTERM);
        usleep(150000);
    }
    fclose(fp);
}

void write_pid_file() {
    FILE* fp = fopen(PID_FILE, "w");
    if (!fp) return;
    fprintf(fp, "%d\n", static_cast<int>(getpid()));
    fclose(fp);
}

} // namespace

int main(int argc, char** argv) {
    // Never replace a running daemon, read typing events or grab an input
    // when inspecting a ROM before migration.
    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "--check-inputs")) return p26::Inputs(MAX_SLOTS).scan() ? 0 : 1;
    }
    bool daemonize = false;
    bool replace = true;
    bool shizuku = false;
    bool init_swap_yz = true;
    int explicit_uid = -1;

    for (int i = 1; i < argc; ++i) {
        if (strcmp(argv[i], "--daemon") == 0 || strcmp(argv[i], "-d") == 0) daemonize = true;
        else if (strcmp(argv[i], "--no-replace") == 0) replace = false;
        else if (strcmp(argv[i], "--shizuku") == 0) { shizuku = true; replace = false; }
        else if (strcmp(argv[i], "--swap-yz") == 0) init_swap_yz = true;
        else if (strcmp(argv[i], "--no-swap-yz") == 0) init_swap_yz = false;
        else if (strcmp(argv[i], "--app-uid") == 0 && i + 1 < argc) explicit_uid = atoi(argv[++i]);
    }

    if (replace) kill_previous_instance();

    int ready_pipe[2] = {-1, -1};
    if (daemonize) {
        if (pipe(ready_pipe) < 0) return 1;
        pid_t pid = fork();
        if (pid < 0) return 1;
        if (pid > 0) {
            close(ready_pipe[1]);
            struct pollfd pfd {ready_pipe[0], POLLIN, 0};
            char status_ch = '0';
            if (poll(&pfd, 1, 3000) > 0) {
                (void)read(ready_pipe[0], &status_ch, 1);
            }
            close(ready_pipe[0]);
            return (status_ch == '1') ? 0 : 1;
        }
        close(ready_pipe[0]);
        setsid();
        for (int fd = 3; fd < 64; ++fd) {
            if (fd != ready_pipe[1]) close(fd);
        }
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            int logfd = open("/data/local/tmp/p26_touchd.log", O_WRONLY | O_CREAT | O_TRUNC, 0600);
            if (logfd >= 0) (void)fchmod(logfd, 0600);
            dup2(logfd >= 0 ? logfd : devnull, STDOUT_FILENO);
            dup2(logfd >= 0 ? logfd : devnull, STDERR_FILENO);
            if (logfd >= 0) close(logfd);
            close(devnull);
        }
    }

    signal(SIGINT, on_signal);
    signal(SIGTERM, on_signal);
    signal(SIGHUP, SIG_IGN);
    signal(SIGPIPE, SIG_IGN);

    P26Daemon daemon;
    daemon.swap_yz = init_swap_yz;
    daemon.started_by_shizuku = shizuku;
    if (!daemon.discover_inputs() || !daemon.setup_uinput() || !daemon.setup_ipc_server()) {
        if (ready_pipe[1] >= 0) {
            char fail = '0';
            (void)write(ready_pipe[1], &fail, 1);
            close(ready_pipe[1]);
        }
        daemon.cleanup();
        return 1;
    }

    write_pid_file();
    daemon.init_ipc_security(explicit_uid);

    if (ready_pipe[1] >= 0) {
        char ok = '1';
        (void)write(ready_pipe[1], &ok, 1);
        close(ready_pipe[1]);
    }

    fprintf(stderr, "[p26-touchd] Ready and active v%s (pid=%d, app_uid=%d)\n",
            DAEMON_VERSION, static_cast<int>(getpid()), daemon.authorized_app_uid);
    daemon.run_loop();
    fprintf(stderr, "[p26-touchd] Shutting down cleanly...\n");
    daemon.cleanup();
    return 0;
}
