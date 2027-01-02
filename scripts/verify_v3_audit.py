#!/usr/bin/env python3
"""
Host-side regression tests and benchmarks for P26 TouchSuite.
"""
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA_HOME = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"))
SDK = Path(os.environ.get("ANDROID_SDK_ROOT", Path.home() / "Library/Android/sdk"))
JAVAC = str(JAVA_HOME / "bin/javac")
JAVA = str(JAVA_HOME / "bin/java")
ANDROID_JAR = str(SDK / "platforms/android-35/android.jar")


def run(cmd, cwd, check=True):
    p = subprocess.run(cmd, cwd=cwd, text=True, capture_output=True)
    if check and p.returncode != 0:
        raise RuntimeError(f"Command failed ({cmd}):\nSTDOUT:\n{p.stdout}\nSTDERR:\n{p.stderr}")
    return p.stdout


def extract_lines_between(path: Path, start_marker: str, end_marker: str) -> str:
    text = path.read_text(encoding="utf-8")
    i = text.index(start_marker)
    j = text.index(end_marker, i)
    return text[i:j]


def build_and_run_cpp_tests(work: Path):
    sha_block = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "struct Sha256 {",
        "std::string random_hex(",
    )
    enums_block = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "enum Profile : int {",
        "volatile sig_atomic_t g_running = 1;",
    )
    scancode_and_structs = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "char scancode_to_ascii(int code) {",
        "class P26Daemon {",
    )
    fields_and_core = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "    int fd_touch_kbd = -1;",
        "    void set_kbd_backlight_hint(int brightness) {",
    )
    viz_helper = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "    bool any_viz_subscriber() const {",
        "    void broadcast(const char* msg, bool viz_only = false) {",
    )
    hello_method = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp", "    void send_hello(int fd) {", "    void init_ipc_security(",
    ).replace("(void)send(fd, buf, static_cast<size_t>(n), MSG_NOSIGNAL | MSG_DONTWAIT)",
              "send_raw(fd, std::string(buf, n))")
    gesture_methods = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "    void release_all_forwarded_keys() {",
        "    void cleanup() {",
    ) + extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "    // --- Virtual direct touch & inertia helpers ---",
        "    void accept_new_clients() {",
    )
    ipc_handlers = extract_lines_between(
        ROOT / "daemon/p26_touchd.cpp",
        "    bool handle_auth_line(ClientConn& c, const std::string& line) {",
        "    bool read_client_data(ClientConn& c) {",
    )

    all_cpp = sha_block + enums_block + scancode_and_structs + fields_and_core + viz_helper + gesture_methods + ipc_handlers
    driver_tests = (ROOT / "tests/driver_events.cpp").read_text(encoding="utf-8")
    defs = sorted(set(re.findall(r"\b(?:KEY|EV|BTN|ABS|SYN|REL|MSC)_[A-Z0-9_]+", all_cpp + driver_tests)))

    harness = f"""
#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
#include <vector>

constexpr int SCREEN_W = 1440;
constexpr int SCREEN_H = 1440;
constexpr int DEFAULT_KBD_W = 3232;
constexpr int DEFAULT_KBD_H = 906;
constexpr int MAX_SLOTS = 10;
constexpr int64_t SPACE_CURSOR_HOLD_US = 265000LL;
constexpr int64_t SPACE_EARLY_SLIDE_US = 175000LL;
constexpr int64_t SPACE_RELEASE_GRACE_US = 90000LL;

struct input_event {{ int type, code, value; }};
enum {{ {', '.join(defs)} }};

std::string trace;
std::vector<input_event> sent_keys;
int g_running = 1;
std::map<int, std::string> client_tx;
int64_t tick = 2000000;
int64_t now_us() {{ return tick; }}

void emit_ev(int, uint16_t type, uint16_t code, int32_t val) {{
    if (type == EV_KEY) {{
        sent_keys.push_back({{type, code, val}});
        const char* name = (code == KEY_A) ? "A"
            : (code == KEY_B ? "B"
            : (code == KEY_SPACE ? "Space"
            : (code == KEY_BACKSPACE ? "Bksp"
            : (code == KEY_ENTER ? "Enter"
            : (code == KEY_Y ? "Y"
            : (code == KEY_Z ? "Z" : "key"))))));
        trace += std::string(name) + "=" + std::to_string(val) + " ";
    }} else if (type == EV_REL) {{
        trace += "rel=" + std::to_string(val) + " ";
    }}
}}
void emit_syn(int) {{}}
void emit_key_click(int fd, uint16_t code) {{ emit_ev(fd, EV_KEY, code, 1); emit_ev(fd, EV_KEY, code, 0); }}

{sha_block}
{enums_block}
{scancode_and_structs}

class P26Daemon {{
public:
{fields_and_core}
    void set_kbd_backlight_hint(int) {{}}
    void maybe_push_secret_to_app(bool = false) {{}}
{viz_helper}
    void broadcast(const char* msg, bool viz_only = false) {{
        if (viz_only && ime_sensitive) return;
        for (const auto& c : clients) {{
            if (!c.authenticated || (viz_only && !c.viz_subscribed)) continue;
            client_tx[c.fd] += msg;
        }}
    }}
    void send_raw(int fd, const std::string& msg) {{ client_tx[fd] += msg; }}
{hello_method}
{gesture_methods}
{ipc_handlers}
}};

static void touch(P26Daemon& d, int x, int y, bool active = true) {{
    tick += 9000;
    d.slots[0] = {{active, x, y, 6, active ? 1 : -1}};
    d.process_touch_frame();
}}

static ClientConn make_authed_client(int fd) {{
    ClientConn c;
    c.fd = fd;
    c.authenticated = true;
    c.challenge_nonce = "fedcba9876543210fedcba9876543210";
    return c;
}}

{driver_tests}
int main() {{
    check_drivers();
    {{
        P26Daemon d;
        auto client = make_authed_client(9);
        d.send_hello(9);
        assert(client_tx[9].ends_with(" 0\\n"));
        d.handle_client_line("SHIZUKU_RESTART", &client);
        assert(g_running); // USB and Magisk stay in place
        d.started_by_shizuku = true;
        d.send_hello(9);
        assert(client_tx[9].ends_with(" 1\\n"));
        client.authenticated = false;
        d.handle_client_line("SHIZUKU_RESTART", &client);
        d.handle_client_line("SHIZUKU_RESTART");
        assert(g_running);
        client.authenticated = true;
        d.handle_client_line("SHIZUKU_RESTART", &client);
        assert(!g_running);
        g_running = 1;
    }}
    // 1. Stuck key test: A down -> Enter down -> A up -> Enter up
    {{
        trace.clear(); client_tx.clear();
        P26Daemon d;
        d.ufd_kbd = 1; d.ufd_touch = 2; d.ufd_mouse = 3;
        d.clients.push_back(make_authed_client(10));
        d.handle_client_line("IME 1 1 0", &d.clients[0]);
        d.handle_phys_kbd_event({{EV_KEY, KEY_A, 1}});
        d.handle_phys_kbd_event({{EV_KEY, KEY_ENTER, 1}});
        d.handle_phys_kbd_event({{EV_KEY, KEY_A, 0}});
        d.handle_phys_kbd_event({{EV_KEY, KEY_ENTER, 0}});
        assert(trace == "A=1 A=0 Enter=1 Enter=0 ");
        assert(client_tx[10].find("FN_HOLD 0\\n") != std::string::npos);
    }}

    // 1b. Stuck key test across swap_yz toggle while KEY_Y held
    {{
        trace.clear(); client_tx.clear();
        P26Daemon d;
        d.ufd_kbd = 1;
        d.clients.push_back(make_authed_client(10));
        d.swap_yz = true;
        d.handle_phys_kbd_event({{EV_KEY, KEY_Y, 1}}); // emits Z=1
        d.swap_yz = false;
        d.handle_phys_kbd_event({{EV_KEY, KEY_Y, 0}}); // must emit Z=0!
        assert(trace == "Z=1 Z=0 ");
    }}

    // 2. Mute + B in editor vs Mute + C in editor vs Mute + B outside editor
    {{
        trace.clear(); client_tx.clear();
        P26Daemon m;
        m.ufd_kbd = 1;
        m.clients.push_back(make_authed_client(11));
        m.ime_active = true;
        m.handle_side_kpd_event({{EV_KEY, KEY_MUTE, 1}});
        m.handle_phys_kbd_event({{EV_KEY, KEY_B, 1}});
        m.handle_phys_kbd_event({{EV_KEY, KEY_B, 0}});
        assert(client_tx[11].empty()); // NO SPEEDKEY in editor!
        m.handle_phys_kbd_event({{EV_KEY, KEY_C, 1}});
        m.handle_phys_kbd_event({{EV_KEY, KEY_C, 0}});
        assert(client_tx[11] == "CTRL c\\n");
        client_tx[11].clear();
        m.ime_active = false;
        m.handle_phys_kbd_event({{EV_KEY, KEY_B, 1}});
        m.handle_phys_kbd_event({{EV_KEY, KEY_B, 0}});
        m.handle_side_kpd_event({{EV_KEY, KEY_MUTE, 0}});
        assert(client_tx[11] == "SPEEDKEY b\\n");
    }}

    // 3. Wheel inertia suppressed during lockout AND when entering editor
    {{
        trace.clear(); client_tx.clear();
        P26Daemon w;
        w.ufd_mouse = 3;
        w.clients.push_back(make_authed_client(12));
        w.app_profile = PROF_WHEEL_SCROLL;
        w.last_mech_key_us = tick;
        touch(w, 500, 700);
        touch(w, 500, 600);
        touch(w, 500, 500);
        touch(w, 500, 500, false);
        assert(trace.empty());
        w.step_inertia_120hz();
        assert(trace.empty());
        w.handle_client_line("IME 1 0 0", &w.clients[0]);
        w.step_inertia_120hz();
        assert(trace.empty());
    }}

    // A chat can briefly dismiss its composer while a thumb remains on the
    // pad. A contact must not change from typing to navigation mid-stroke.
    for (Profile profile : {{PROF_TOUCH_SCROLL, PROF_WHEEL_SCROLL, PROF_POINTER_1TO1,
                            PROF_DPAD_TERM, PROF_DISCRETE_PAGE, PROF_MEDIA_SCRUB}}) {{
        for (int reason=0; reason<5; ++reason) {{
            trace.clear(); client_tx.clear();
            P26Daemon d;
            d.ufd_touch=2; d.ufd_mouse=3; d.ufd_kbd=1;
            d.app_profile=profile;
            d.handle_client_line("IME 1 1 0");
            if(reason==0) touch(d,1380,254);
            if(reason==3) {{
                touch(d,1380,254);
                d.on_client_disconnected();
            }}
            d.handle_client_line("IME 0 0 0");
            if (reason==2 || reason==4) {{
                tick+=1000000;
                if(reason==2) touch(d,1380,254);
                d.handle_phys_kbd_event({{EV_KEY,KEY_A,1}});
                d.handle_phys_kbd_event({{EV_KEY,KEY_A,0}});
                trace.clear();
            }}
            if(reason==1 || reason==4) touch(d,1380,254);
            tick+=1000000; // the original lockout has expired, thumb still down
            for(int y=272;y<=800;y+=36) touch(d,1380,y);
            touch(d,1380,800,false);
            d.step_inertia_120hz();
            assert(trace.empty() && !d.vtouch_down && d.wheel_vy==0);
            if(profile==PROF_TOUCH_SCROLL || profile==PROF_WHEEL_SCROLL) {{
                tick+=1000000;
                touch(d,1380,254);
                for(int y=272;y<=660;y+=36) touch(d,1380,y);
                touch(d,1380,660,false);
                assert(!trace.empty()); // navigation still works on a fresh contact
            }}
        }}
    }}

    // 4. Multi-step (6 x 75 = 450) upward Flick during lockout, after lockout, and blocked on 2 thumbs
    {{
        trace.clear(); client_tx.clear();
        P26Daemon f;
        f.clients.push_back(make_authed_client(13));
        f.ime_active = true;
        f.last_mech_key_us = tick;
        for (int k = 0; k <= 6; k++) touch(f, 500, 750 - k * 75);
        touch(f, 500, 300, false);
        assert(client_tx[13] == "FLICK 0\\n");

        client_tx[13].clear();
        f.handle_client_line("F_TRACK 1", &f.clients[0]);
        tick += 400000;
        for (int k = 0; k <= 6; k++) touch(f, 500, 750 - k * 75);
        touch(f, 500, 300, false);
        assert(client_tx[13] == "F_BEGIN 1\\nFLICK 0 1\\n");

        client_tx[13].clear();
        f.slots[1] = {{true, 2200, 500, 6, 2}};
        for (int k = 0; k <= 6; k++) touch(f, 500, 750 - k * 75);
        f.slots[1].active = false;
        touch(f, 500, 300, false);
        assert(client_tx[13].empty());
    }}

    // 5. Word-delete interrupted by 2nd thumb -> always closes with WDEL_END
    {{
        trace.clear(); client_tx.clear();
        P26Daemon b;
        b.clients.push_back(make_authed_client(14));
        b.ime_active = true;
        touch(b, 3000, 400);
        touch(b, 2770, 400);
        b.slots[1] = {{true, 900, 400, 6, 2}};
        touch(b, 2770, 400);
        b.slots[1].active = false;
        touch(b, 2770, 400, false);
        assert(client_tx[14] == "WDEL -1\\nWDEL_END\\n");
    }}

    // 6. Unauthenticated IPC rejection + Mutual SHA-256 Auth + Radar sensitive cutoff
    {{
        client_tx.clear();
        P26Daemon s;
        s.ufd_kbd = 1;
        s.ipc_secret_hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        ClientConn unauth;
        unauth.fd = 20;
        unauth.authenticated = false;
        unauth.challenge_nonce = "11223344556677889900aabbccddeeff";
        s.clients.push_back(unauth);

        // Sending CFG before AUTH fails authentication immediately
        assert(!s.handle_auth_line(s.clients[0], "CFG viz=1"));

        // Valid mutual AUTH succeeds and returns exact s2c MAC
        s.clients.clear();
        s.clients.push_back(unauth);
        std::string c_nonce = "aabbccddeeff00112233445566778899";
        std::string c2s = Sha256::hex(s.ipc_secret_hex + ":" + unauth.challenge_nonce + ":" + c_nonce + ":c2s");
        std::string s2c = Sha256::hex(s.ipc_secret_hex + ":" + c_nonce + ":" + unauth.challenge_nonce + ":s2c");
        assert(s.handle_auth_line(s.clients[0], "AUTH " + c_nonce + " " + c2s));
        assert(s.clients[0].authenticated);
        assert(client_tx[20].find("AUTH_OK " + s2c + "\\n") == 0);

        // Enable VIZ on client 20, verify VIZ suppressed when IME enters sensitive field (IME 1 0 1)
        client_tx[20].clear();
        s.handle_client_line("CFG viz=1", &s.clients[0]);
        assert(s.any_viz_subscriber());
        s.handle_phys_kbd_event({{EV_KEY, KEY_A, 1}});
        s.handle_phys_kbd_event({{EV_KEY, KEY_A, 0}});
        assert(client_tx[20].find("VIZ_KEY ") != std::string::npos);

        client_tx[20].clear();
        s.handle_client_line("IME 1 0 1", &s.clients[0]); // sensitive password field!
        assert(!s.any_viz_subscriber());
        s.handle_phys_kbd_event({{EV_KEY, KEY_A, 1}});
        s.handle_phys_kbd_event({{EV_KEY, KEY_A, 0}});
        assert(client_tx[20].empty()); // ZERO VIZ_KEY leakage in password fields!
    }}

    // 7a. v3.3.0 Lockout-proof Backspace Swipe-Left Word Delete (+ slide-right undo) IMMEDIATELY after typing!
    {{
        trace.clear(); client_tx.clear();
        P26Daemon wd;
        wd.ufd_kbd = 1;
        wd.clients.push_back(make_authed_client(30));
        wd.ime_active = true;
        wd.last_mech_key_us = tick; // inside 360ms typing lockout!
        touch(wd, 2860, 460);       // comfortable inner edge of Backspace
        touch(wd, 2700, 465);       // dx = -160 -> 1st word deleted despite lockout!
        touch(wd, 2340, 470);       // dx = -520 -> 2nd word deleted!
        touch(wd, 2690, 465);       // slide back right -> 2nd word restored (WDEL 1)!
        touch(wd, 2690, 465, false);
        assert(client_tx[30] == "WDEL -1\\nWDEL -1\\nWDEL 1\\nWDEL_END\\n");
    }}

    // 7b. v3.3.0 Fast 2-thumb rollover: SPACE down -> +45ms B down -> SPACE up -> B up preserves exact " " + "b" order!
    {{
        trace.clear(); client_tx.clear();
        P26Daemon ro;
        ro.ufd_kbd = 1;
        ro.clients.push_back(make_authed_client(31));
        ro.ime_active = true;
        ro.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 1}});
        assert(trace.empty()); // buffered while checking tap vs hold
        tick += 45000;
        ro.handle_phys_kbd_event({{EV_KEY, KEY_B, 1}}); // flushes SPACE immediately BEFORE B!
        tick += 25000;
        ro.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 0}});
        tick += 25000;
        ro.handle_phys_kbd_event({{EV_KEY, KEY_B, 0}});
        assert(trace == "Space=1 Space=0 B=1 B=0 ");
        assert(client_tx[31].empty());
    }}

    // 7c. v3.3.0 1-Thumb iPhone Hold-SPACE + slide across keyboard AFTER mechanical SPACE releases!
    {{
        trace.clear(); client_tx.clear();
        P26Daemon sc1;
        sc1.ufd_kbd = 1;
        sc1.clients.push_back(make_authed_client(32));
        sc1.ime_active = true;
        touch(sc1, 1600, 760); // thumb touches SPACEbar
        sc1.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 1}});
        tick += 270000;
        sc1.tick_timers(tick); // latches at 265ms!
        assert(sc1.space_cursor_mode);
        assert(client_tx[32] == "CURSOR_MODE 1\\n");
        assert(trace.empty()); // NO space typed!

        // Thumb slides off SPACE onto upper rows -> mechanical KEY_SPACE releases (val=0), capacitive touch continues!
        tick += 15000;
        sc1.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 0}});
        assert(sc1.space_cursor_mode);
        assert(trace.empty()); // STILL no space typed!

        touch(sc1, 1470, 755); // dx = -130 -> 1 step left
        touch(sc1, 1340, 750); // dx = -130 -> 1 step left
        touch(sc1, 1335, 520); // dy = -230 -> 1 step up
        assert(client_tx[32].find("CURSOR_STEP -1 0 0\\n") != std::string::npos);
        assert(client_tx[32].find("CURSOR_STEP 0 -1 0\\n") != std::string::npos);

        // Advance past 90ms fret-hop grace while still sliding, then lift thumb -> ends immediately on finger lift!
        tick += 100000;
        touch(sc1, 1210, 520);
        touch(sc1, 1210, 520, false);
        assert(!sc1.space_cursor_mode);
        assert(client_tx[32].rfind("CURSOR_MODE 0\\n") != std::string::npos);
        assert(trace.empty());
    }}

    // 7d. v3.3.0 2-Thumb Hold-SPACE: Thumb 1 holds SPACE while Thumb 2 glides (bypasses 2-finger lockout cleanly!)
    {{
        trace.clear(); client_tx.clear();
        P26Daemon sc2;
        sc2.ufd_kbd = 1;
        sc2.clients.push_back(make_authed_client(33));
        sc2.ime_active = true;
        sc2.slots[0] = {{true, 1550, 760, 6, 1}};
        sc2.process_touch_frame();
        sc2.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 1}});
        tick += 270000;
        sc2.tick_timers(tick);
        assert(sc2.space_cursor_mode);

        // Thumb 2 touches J (2050, 450) and glides right to (2420, 450) while Thumb 1 stays still on SPACE
        tick += 9000;
        sc2.slots[1] = {{true, 2050, 450, 6, 2}};
        sc2.process_touch_frame();
        tick += 9000;
        sc2.slots[1].x = 2200;
        sc2.process_touch_frame();
        tick += 9000;
        sc2.slots[1].x = 2420;
        sc2.process_touch_frame();
        assert(sc2.space_cursor_mode);
        assert(client_tx[33].find("CURSOR_STEP ") != std::string::npos);

        // Release both thumbs & SPACE
        sc2.slots[1].active = false;
        sc2.slots[0].active = false;
        sc2.handle_phys_kbd_event({{EV_KEY, KEY_SPACE, 0}});
        tick += 100000;
        sc2.process_touch_frame();
        assert(!sc2.space_cursor_mode);
        assert(client_tx[33].rfind("CURSOR_MODE 0\\n") != std::string::npos);
    }}

    // 8a. v3.4.0 Top-Row (Q..P) single-column vertical Pull-Down -> PULL_PREVIEW + PULL_DIGIT (and blocked during typing lockout!)
    {{
        trace.clear(); client_tx.clear();
        P26Daemon pd;
        pd.clients.push_back(make_authed_client(34));
        pd.ime_active = true;
        tick += 500000; // outside typing lockout
        touch(pd, 1450, 120); // col 4 ('5' on T)
        touch(pd, 1455, 310); // dy = +190 -> PULL_PREVIEW 4
        assert(client_tx[34] == "PULL_PREVIEW 4\\n");
        touch(pd, 1460, 480); // dy = +360
        touch(pd, 1460, 480, false);
        assert(client_tx[34] == "PULL_PREVIEW 4\\nPULL_PREVIEW -1\\nPULL_DIGIT 4\\n");

        // Blocked during 360ms typing lockout (zero phantom digits when thumb brushes down after pressing a key!)
        client_tx[34].clear();
        pd.last_mech_key_us = tick;
        touch(pd, 1450, 120);
        touch(pd, 1455, 320);
        touch(pd, 1460, 500);
        touch(pd, 1460, 500, false);
        assert(client_tx[34].empty());
    }}

    // 8b. v3.4.0 Pull-Down turning horizontally into a word swipe (I -> N -> F -> O) cancels digit & promotes full trace from t=0!
    {{
        trace.clear(); client_tx.clear();
        P26Daemon pg;
        pg.clients.push_back(make_authed_client(35));
        pg.ime_active = true;
        pg.ime_glide_enabled = true;
        tick += 500000;
        touch(pg, 2420, 120); // I (col 7)
        for (int k = 1; k <= 5; ++k) touch(pg, 2420, 120 + k * 80); // vertical I -> N -> previews col 7 ('8')
        assert(client_tx[35] == "PULL_PREVIEW 7\\n");
        // Now finger turns horizontally toward F (1130, 450) and O (2745, 130) across >=90ms
        for (int k = 1; k <= 6; ++k) touch(pg, 2420 - k * 215, 500 - k * 8);
        for (int k = 1; k <= 6; ++k) touch(pg, 1130 + k * 265, 452 - k * 52);
        touch(pg, 2720, 140, false);
        assert(client_tx[35].find("PULL_PREVIEW -1\\nG_START 2420 120\\n") != std::string::npos);
        assert(client_tx[35].find("PULL_DIGIT") == std::string::npos);
        assert(client_tx[35].rfind("G_END 2720 140\\n") != std::string::npos);
    }}

    // 8c. v3.4.0 On/Off toggles: CFG pull_digit=0 and CFG word_delete=0 cleanly disable both gestures!
    {{
        trace.clear(); client_tx.clear();
        P26Daemon tg;
        tg.clients.push_back(make_authed_client(36));
        tg.ime_active = true;
        tg.handle_client_line("CFG pull_digit=0 word_delete=0", &tg.clients[0]);
        assert(!tg.pull_digit_enabled && !tg.word_delete_enabled);

        tick += 500000;
        touch(tg, 160, 110);
        touch(tg, 165, 340);
        touch(tg, 165, 520);
        touch(tg, 165, 520, false);
        assert(client_tx[36].empty()); // pull-digit disabled!

        touch(tg, 3000, 450);
        touch(tg, 2750, 450);
        touch(tg, 2400, 450);
        touch(tg, 2400, 450, false);
        assert(client_tx[36].find("WDEL") == std::string::npos); // word-delete disabled!
    }}

    printf("CPP_AUDIT_TESTS_OK\\n");
    return 0;
}}
"""
    (work / "check_v3.cpp").write_text(harness, encoding="utf-8")
    clangpp = "clang++"
    for cand in [
        "/Library/Developer/CommandLineTools/usr/bin/clang++",
        "/Applications/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/bin/clang++",
    ]:
        if os.path.exists(cand):
            clangpp = cand
            break
    cmd = [clangpp, "-std=c++20", "-O2", "-Wall", "-Wextra", "-Werror", "check_v3.cpp", "-o", "check_v3"]
    for sdk_cand in [
        "/Library/Developer/CommandLineTools/SDKs/MacOSX.sdk",
        "/Applications/Xcode.app/Contents/Developer/Platforms/MacOSX.platform/Developer/SDKs/MacOSX.sdk",
    ]:
        if os.path.exists(sdk_cand):
            cmd.extend(["-isysroot", sdk_cand])
            break
    run(cmd, cwd=work)
    out = run(["./check_v3"], cwd=work)
    assert "CPP_AUDIT_TESTS_OK" in out, out
    print("[OK] P26 events: 29 keys with MSC_SCAN, D-pad switching, invalid slots and identical Swipe with/without F11 pressure")
    print("[OK] C++ daemon tests passed (stuck keys, Mute+B, wheel lockout, flick during lockout, WDEL_END, mutual SHA-256 IPC & VIZ cutoff)")


def prepare_java(work: Path):
    os.symlink(ROOT / "android", work / "android")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/PassportLayout.java", work / "PassportLayout.java")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/SymbolPalette.java", work / "SymbolPalette.java")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/CjkEngine.java", work / "CjkEngine.java")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/ContextualLanguageModel.java", work / "ContextualLanguageModel.java")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/ContextDecision.java", work / "ContextDecision.java")
    shutil.copy2(ROOT / "android/src/com/zinwa/p26touch/GlideDecoder.java", work / "GlideDecoder.java")

    for extra in ("Polyglot","ReadingIndex","CompactWords","Dialogue","DialogueMemory","SubwordModel","ResidualModel","RibbonSession","ContextBridge","TypingExtras","GestureTrace","MotorProfile","NextRanker","WindowModel","ShortlistRanker","FinalRanker","SequenceModel","ModelData"):
        shutil.copy2(ROOT / ("android/src/com/zinwa/p26touch/"+extra+".java"), work / (extra+".java"))
    data = work / "ModelData.java"
    src = data.read_text().replace("import android.content.res.AssetFileDescriptor;", "")
    data.write_text(src[:src.index("        try (AssetFileDescriptor")] + """
        try (FileInputStream stream=new FileInputStream("android/assets/"+asset)) {
            return stream.getChannel().map(FileChannel.MapMode.READ_ONLY,0,stream.getChannel().size());
        }
    }
""" + src[src.index("    static int find"):])
    # Minimal host stubs for Context, SystemClock, ClipData/ClipDescription/ClipboardManager, KeyEvent
    (work / "Context.java").write_text("""
package android.content;
import java.io.*;
public class Context {
    public static final String VIBRATOR_MANAGER_SERVICE = "vibrator_manager";
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public static final String INPUT_METHOD_SERVICE = "input_method";
    public static boolean unlocked = true;
    public Context getApplicationContext() { return this; }
    public Context createDeviceProtectedStorageContext() { return this; }
    public Context getAssets() { return this; }
    public InputStream open(String a) throws IOException { return new FileInputStream("android/assets/" + a); }
    public File getCacheDir() { return null; }
    public File getFilesDir() { File f = new File("files"); f.mkdirs(); return f; }
    public File getNoBackupFilesDir() { File f = new File("nobackup"); f.mkdirs(); return f; }
    public String getString(int resId) { return "res_" + resId; }
}
""", encoding="utf-8")

    (work / "SystemClock.java").write_text("""
package android.os;
public class SystemClock {
    public static long nowMs = 10_000L;
    public static long elapsedRealtime() { return nowMs; }
    public static long uptimeMillis() { return nowMs; }
}
""", encoding="utf-8")

    (work / "EditorInfo.java").write_text("""
package android.view.inputmethod;
public class EditorInfo {
    public static final int IME_FLAG_NO_PERSONALIZED_LEARNING = 0x01000000;
    public int inputType = 0;
    public static final int IME_MASK_ACTION = 255, IME_FLAG_NO_ENTER_ACTION = 0x40000000;
    public static final int IME_ACTION_NONE = 1, IME_ACTION_SEND = 4, IME_ACTION_SEARCH = 3;
    public CharSequence actionLabel;
    public int actionId;
    public int imeOptions = 0;
    public int initialSelStart = -1;
    public int initialSelEnd = -1;
}
""", encoding="utf-8")

    (work / "ExtractedText.java").write_text("""
package android.view.inputmethod;
public class ExtractedText {
    public CharSequence text;
    public int startOffset = 0;
    public int selectionStart = -1;
    public int selectionEnd = -1;
}
""", encoding="utf-8")

    (work / "ExtractedTextRequest.java").write_text("""
package android.view.inputmethod;
public class ExtractedTextRequest {
    public ExtractedTextRequest() {}
}
""", encoding="utf-8")

    (work / "KeyEvent.java").write_text("""
package android.view;
public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    public static final int META_SHIFT_ON = 1;
    public static final int KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22;
    public static final int KEYCODE_A = 29, KEYCODE_Z = 54, KEYCODE_DEL = 67, KEYCODE_ENTER = 66, KEYCODE_SPACE = 62, KEYCODE_BACK = 4;
    private final int scan, repeat;
    public long time = android.os.SystemClock.uptimeMillis();
    public long downTime = time;
    public long getDownTime() { return downTime; }
    public boolean canceled;
    public int device = 1;
    public long getEventTime() { return time; }
    public int getDeviceId() { return device; }
    public boolean isCanceled() { return canceled; }
    public KeyEvent(int s) { this(s, 0); }
    public KeyEvent(int s, int r) { this.scan = s; this.repeat = r; }
    public KeyEvent(long downTime, long eventTime, int action, int code, int repeat, int metaState) {
        this.scan = 0;
        this.repeat = repeat;
    }
    public static KeyEvent changeAction(KeyEvent e, int action) { return e; }
    public int getScanCode() { return scan; }
    public static final int KEYCODE_FORWARD_DEL=112,KEYCODE_NUMPAD_ENTER=160,KEYCODE_TAB=61;
    public static int getMaxKeyCode(){ return 350; }
    public boolean isPrintingKey(){ return false; }
    public int getUnicodeChar(){ return 0; }
    public int getKeyCode() { return 0; }
    public int getRepeatCount() { return repeat; }
    public boolean isShiftPressed() { return false; }
}
""", encoding="utf-8")

    ime_fields = extract_lines_between(
        ROOT / "android/src/com/zinwa/p26touch/P26InputMethodService.java",
        "    private static final long CLIP_TTL_MS = 180_000L;",
        "    private final ClipboardManager.OnPrimaryClipChangedListener",
    ).replace("private HudCandidateView", "HudCandidateView").replace("private GlideDecoder", "GlideDecoder").replace("private ClipboardManager", "ClipboardManager")
    # Extract exact methods from P26InputMethodService.java so we test the real production logic!
    m_clip = extract_lines_between(
        ROOT / "android/src/com/zinwa/p26touch/P26InputMethodService.java",
        "    void handlePrimaryClipChanged() {",
        "    @Override\n    public void onCreate()",
    )
    m_core = extract_lines_between(
        ROOT / "android/src/com/zinwa/p26touch/P26InputMethodService.java",
        "    /** Computes distinct permissions",
        "    private void hapticClick() {",
    )

    (work / "TestV3.java").write_text(f"""
package com.zinwa.p26touch;

import android.content.Context;
import android.os.SystemClock;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import java.io.File;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.util.*;

class R {{
    static final class string {{
        static final int toast_copied = 1, toast_pasted = 2, toast_cut = 3, toast_select_all = 4, toast_undo = 5, toast_redo = 6;
        static final int toast_pasted_clip = 7, toast_mode_auto = 8, toast_mode_scroll = 9, toast_mode_mouse = 10;
        static final int toast_mode_dpad = 11, toast_mode_media = 12, toast_mode_updated = 13;
        static final int toast_script_latin = 14, toast_script_zh = 15, toast_script_ko = 16, toast_script_ja = 17;
    }}
}}

class Prefs {{
    static final int LANG_FR = 1, LANG_EN = 2, LANG_TR = 4, LANG_DE = 8, LANG_ES = 16, LANG_IT = 32;
    static final int LANG_ZH = 64, LANG_KO = 128, LANG_JA = 256;
    static final int LANG_COUNT = 9;
    static final int LANG_ALL_MASK = (1 << LANG_COUNT) - 1;
    static final int LANG_CJK_MASK = LANG_ZH | LANG_KO | LANG_JA;
    static final int LANG_LATIN_MASK = LANG_ALL_MASK & ~LANG_CJK_MASK;
    static final String[] LANG_CODES = {{"fr", "en", "tr", "de", "es", "it", "zh", "ko", "ja"}};
    static int layout = 0;
    static int profile=1;
    static boolean adaptive, marks;
    static int getProfile(Context c) {{ return profile; }}
    static String shortcuts="";
    static String getShortcuts(Context c) {{ return shortcuts; }}
    static boolean getPhrases(Context c) {{ return true; }}
    static boolean emojiHints(Context c) {{ return true; }}
    static boolean fastCursor(Context c) {{ return false; }}
    static boolean clipHistory(Context c) {{ return false; }}
    static boolean getAdaptive(Context c) {{ return adaptive; }}
    static boolean getSpanishMarks(Context c) {{ return marks; }}
    static boolean learn = true;
    static boolean swapYz = true;
    static int scriptMode = CjkEngine.SCRIPT_LATIN;
    static int getLayout(Context c) {{ return layout; }}
    static int getEnabledLangsMask(Context c) {{ return Integer.getInteger("mask", 1); }}
    static boolean hasAnyCjkEnabled(Context c) {{ return (getEnabledLangsMask(c) & LANG_CJK_MASK) != 0; }}
    static int getInputScriptMode(Context c) {{ return scriptMode; }}
    static int cycleInputScriptMode(Context c) {{ return scriptMode; }}
    static boolean getAutoContractions(Context c) {{ return true; }}
    static boolean autoCorrect = false;
    static boolean getAutoCorrect(Context c) {{ return autoCorrect; }}
    static boolean getLearnWords(Context c) {{ return learn; }}
    static int getDigitBarMode(Context c) {{ return 0; }}
    static boolean getHideSysImeBar(Context c) {{ return true; }}
    static boolean hybrid = Boolean.getBoolean("hybrid");
    static boolean getHybridRanking(Context c) {{ return hybrid; }}
    static boolean isUserUnlocked(Context c) {{ return Context.unlocked; }}
}}

class Handler {{
    Runnable scheduled;
    long delay;
    Handler(Object l) {{}}
    void post(Runnable r) {{ r.run(); }}
    void removeCallbacks(Runnable r) {{ if (scheduled == r) scheduled = null; }}
    void postDelayed(Runnable r, long d) {{ scheduled = r; delay = d; }}
}}
class Looper {{ static Object getMainLooper() {{ return null; }} }}
class Vibrator {{}}

class BundleStub {{
    boolean sensitive;
    boolean getBoolean(String k, boolean def) {{ return sensitive; }}
}}
class ClipDescription {{
    static final String EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE";
    BundleStub extras = new BundleStub();
    BundleStub getExtras() {{ return extras; }}
}}
class ClipItem {{
    CharSequence text;
    ClipItem(CharSequence t) {{ text = t; }}
    CharSequence getText() {{ return text; }}
}}
class ClipData {{
    ClipDescription desc = new ClipDescription();
    List<ClipItem> items = new ArrayList<>();
    int getItemCount() {{ return items.size(); }}
    ClipItem getItemAt(int i) {{ return items.get(i); }}
    ClipDescription getDescription() {{ return desc; }}
}}
class ClipboardManager {{
    interface OnPrimaryClipChangedListener {{ void onPrimaryClipChanged(); }}
    ClipData primary;
    boolean hasPrimaryClip() {{ return primary != null; }}
    ClipData getPrimaryClip() {{ return primary; }}
}}

class SurroundingText {{
    String text;
    int start, end, offset;
    int getSelectionStart() {{ return start; }}
    int getSelectionEnd() {{ return end; }}
    int getOffset() {{ return offset; }}
    CharSequence getText() {{ return text; }}
}}

class InputConnection {{
    int beforeReads, surroundingReads;
    SurroundingText getSurroundingText(int before, int after, int flags) {{
        surroundingReads++;
        SurroundingText t = new SurroundingText();
        t.offset = Math.max(0, Math.min(cursor, selStart) - before);
        t.start = selStart - t.offset;
        t.end = cursor - t.offset;
        t.text = buf.substring(t.offset, Math.min(buf.length(), Math.max(selStart, cursor) + after));
        return t;
    }}
    StringBuilder buf = new StringBuilder();
    int selStart = 0;
    int cursor = 0;
    void reset(String text) {{ buf.setLength(0); buf.append(text); selStart = cursor = text.length(); }}
    CharSequence getTextBeforeCursor(int n, int f) {{
        beforeReads++;
        int pos = Math.min(selStart, cursor);
        int s = Math.max(0, pos - n);
        return buf.substring(s, pos);
    }}
    CharSequence getSelectedText(int flags) {{
        return selStart == cursor ? null : buf.substring(Math.min(selStart,cursor),Math.max(selStart,cursor));
    }}
    CharSequence getTextAfterCursor(int n, int f) {{
        int pos = Math.max(selStart, cursor);
        int e = Math.min(buf.length(), pos + n);
        return buf.substring(pos, e);
    }}
    ExtractedText getExtractedText(ExtractedTextRequest req, int flags) {{
        ExtractedText et = new ExtractedText();
        et.text = buf.toString();
        et.startOffset = 0;
        et.selectionStart = selStart;
        et.selectionEnd = cursor;
        return et;
    }}
    boolean setSelection(int start, int end) {{
        selStart = Math.max(0, Math.min(buf.length(), start));
        cursor = Math.max(0, Math.min(buf.length(), end));
        return true;
    }}
    int actions, lastAction;
    String submitted;
    boolean performEditorAction(int action) {{
        actions++; lastAction = action; submitted = buf.toString(); return true;
    }}
    boolean sendKeyEvent(KeyEvent event) {{ return true; }}
    boolean deleteSurroundingText(int before, int after) {{
        int s = Math.max(0, cursor - before);
        int e = Math.min(buf.length(), cursor + after);
        buf.delete(s, e);
        selStart = cursor = s;
        return true;
    }}
    boolean commitText(CharSequence t, int pos) {{
        if (selStart != cursor) {{
            int a = Math.min(selStart, cursor);
            int b = Math.max(selStart, cursor);
            buf.delete(a, b);
            cursor = a;
        }}
        buf.insert(cursor, t);
        cursor += t.length();
        selStart = cursor;
        return true;
    }}
    void performContextMenuAction(int id) {{}}
    void beginBatchEdit() {{}}
    void endBatchEdit() {{}}
}}

class HudCandidateView {{
    Runnable animation;
    void postOnAnimation(Runnable task) {{ animation=task; }}
    boolean removeCallbacks(Runnable task) {{ if(animation!=task)return false; animation=null; return true; }}
    interface ActionListener {{
        void onPickPrediction(int column, String word);
        default boolean onSwipeAlternatives() {{return false;}}
        void onPasteClipboard(String fullClip);
        void onToggleShift();
        void onHoldShift();
        void onToggleSymbols();
        void onShowImePicker();
        void onInsertSymbol(String sym);
        boolean onInsertEmoji(String emoji);
        void onEmojiBackspace();
        default void onCycleInputScript() {{}}
    }}
    static final int SHIFT_OFF = 0, SHIFT_ONCE = 1, SHIFT_CAPS = 2;
    boolean symbols, emoji, emojiAllowed, rememberEmoji;
    boolean isEmojiMode() {{ return emoji; }}
    boolean isEmojiSearch() {{ return false; }}
    void emojiSearchKey(int k,char letter,boolean repeat) {{}}
    void setEmojiPolicy(boolean allowed,boolean remember) {{ emojiAllowed=allowed; rememberEmoji=remember; if(!allowed)closeEmoji(); }}
    void closeEmoji() {{ emoji=false; }}
    int symbolPage;
    void setSymbolPage(int page) {{ symbolPage = page; }}
    int getSymbolPage() {{ return symbolPage; }}
    int shift;
    List<String> candidates = Collections.emptyList();
    String clipPrev, clipFull;
    static void notifyDigitModeChanged(Context c) {{}}
    void post(Runnable r) {{ r.run(); }}
    void setScriptState(boolean vis, int mode) {{}}
    void setSymbolsMode(boolean b) {{ closeEmoji(); if (symbols != b) symbolPage = SymbolPalette.MAIN; symbols = b; }}
    boolean isSymbolsMode() {{ return symbols; }}
    void applyUiPrefs(int d, boolean b) {{}}
    void hint(String value) {{}}
    void clearTrail() {{}}
    void beginTrail(float x, float y) {{}}
    void addTrailPoint(float x, float y) {{}}
    int previewCol = -1;
    void onPhysicalKey(boolean space) {{}}
    void resetContact() {{ closeEmoji(); }}
    void setPreviewDigitCol(int i) {{ previewCol = i; }}
    void setFnHoldActive(boolean b) {{}}
    boolean cursorTrackpad;
    void setCursorTrackpadActive(boolean b) {{ cursorTrackpad = b; }}
    boolean autoCorrectArmed;
    void setAutoCorrectArmed(boolean b) {{ autoCorrectArmed = b; }}
    void hideAccentCompass() {{}}
    void showToastPill(String s, int ms) {{}}
    void setClipboardChip(String p, String f) {{ clipPrev = p; clipFull = f; }}
    void clearClipboardChip() {{ clipPrev = null; clipFull = null; }}
    boolean hasClipboardChip() {{ return clipPrev != null && clipFull != null; }}
    String getClipboardFullText() {{ return clipFull; }}
    void setCandidates(List<String> l) {{
        if (l == null || l.isEmpty()) candidates = Collections.emptyList();
        else if (l.size() == 1) candidates = Arrays.asList("", l.get(0), "");
        else if (l.size() == 2) candidates = Arrays.asList(l.get(1), l.get(0), "");
        else candidates = new ArrayList<>(l);
    }}
    void pinPhysicalWords(String[] words) {{}}
    // The production HUD places the highest scoring Swipe prediction in column 1.
    boolean postSwipe;
    void setPostSwipe(boolean enabled) {{postSwipe=enabled;}}
    void setGlideCandidates(List<String> l) {{
        if (l == null || l.isEmpty()) return;
        candidates = Arrays.asList(l.size() > 1 ? glideCase(l.get(1)) : "",
                glideCase(l.get(0)), l.size() > 2 ? glideCase(l.get(2)) : "");
    }}
    private String glideCase(String word) {{
        if (word == null || word.isEmpty()) return "";
        if (CjkEngine.containsCjkOrHangul(word)) return word;
        if (shift == SHIFT_CAPS) return word.toUpperCase();
        return shift == SHIFT_ONCE ? Character.toUpperCase(word.charAt(0)) + word.substring(1) : word;
    }}
    String getCandidateAt(int col) {{
        if (candidates.isEmpty()) return "";
        if (candidates.size() == 1) return col == 1 ? candidates.get(0) : "";
        return col < candidates.size() ? candidates.get(col) : "";
    }}
    void setShiftState(int v) {{ shift = v; }}
    int getShiftState() {{ return shift; }}
}}

class IpcClient {{
    interface Listener {{
        default void onConnected(boolean connected, int kbdW, int kbdH, int overrideMode, int profile, boolean swapYz) {{}}
        default void onGlideStart(int x, int y) {{}}
        default void onGlideMove(int x, int y, int dtMs) {{}}
        default void onGlideEnd(int x, int y) {{}}
        default void onGlideEnd(int x,int y,boolean guarded) {{}}
        default void onGlideCancel() {{}}
        default void onFlickStart(int token) {{}}
        default void onFlickEnd(int token,int column) {{}}
        default void onFlickUp(int column) {{}}
        default void onToggleSymbols() {{}}
        default void onWordDeleteStep(int delta) {{}}
        default void onWordDeleteEnd() {{}}
        default void onModeChanged(int overrideMode, int profile) {{}}
        default void onCtrlAction(char key) {{}}
        default void onSpeedKey(char key, boolean fromHold) {{}}
        default void onFnHoldChanged(boolean active) {{}}
        default void onFnKey(int linuxScanCode) {{}}
        default void onCursorTrackpadMode(boolean active) {{}}
        default void onCursorStep(int dxSteps, int dySteps, boolean select) {{}}
        default void onPullDigitPreview(int col) {{}}
        default void onPullDigitCommit(int col) {{}}
        default void onVizTouch(int slot, int x, int y, int major, boolean down) {{}}
        default void onVizKey(int linuxKeyCode, boolean down) {{}}
    }}
    static final IpcClient INST = new IpcClient();
    boolean lastActive, lastGlide, lastSensitive;
    static IpcClient get() {{ return INST; }}
    int getKbdW() {{ return 3232; }}
    int getKbdH() {{ return 906; }}
    boolean getDaemonSwapYz() {{ return Prefs.swapYz; }}
    void sendImeState(boolean a, boolean g, boolean s) {{ lastActive = a; lastGlide = g; lastSensitive = s; }}
    void sendShift(boolean b) {{}}
    void sendLed(int b) {{}}
}}
class P26TileService {{ static void requestTileSync(Context c) {{}} }}
class P26AccessibilityService {{ static boolean isRunning() {{ return true; }} }}
class SpeedKeyRunner {{ static void execute(Context c, char k) {{}} }}
class InputMethodManager {{ void showInputMethodPicker() {{}} }}

class KeyboardTools {{void copy(String s) {{}} void close() {{}}}}
class BaseIme extends Context {{
    void onStartInput(EditorInfo a, boolean r) {{}}
    void onStartInputView(EditorInfo a, boolean r) {{}}
    void onFinishInput() {{}}
    void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {{}}
    void showWindow(boolean b) {{}}
    Object getSystemService(String n) {{ return null; }}
    boolean onKeyDown(int k, KeyEvent e) {{
        if (k == KeyEvent.KEYCODE_DEL) {{
            ((P26InputMethodService) this).conn.deleteSurroundingText(1, 0);
            return true;
        }}
        return false;
    }}
    boolean onKeyUp(int k, KeyEvent e) {{ return false; }}
}}

class P26InputMethodService extends BaseIme implements IpcClient.Listener, HudCandidateView.ActionListener {{
    InputConnection conn = new InputConnection();
    InputConnection getCurrentInputConnection() {{ return conn; }}
    void refreshImeWindowChrome() {{}}
    void syncImeSubtypeIfIdle() {{}}
    void hapticClick() {{}}
    void hapticTick(int ms) {{}}
    final KeyboardTools tools = new KeyboardTools();
{ime_fields}
{m_clip}
{m_core}
    P26InputMethodService() {{
        this.decoder = GlideDecoder.get(this);
        this.hudView = new HudCandidateView();
        this.clipboardManager = new ClipboardManager();
    }}
}}

public class TestV3 {{
    static void assertEq(Object actual, Object expected, String msg) {{
        if (!Objects.equals(actual, expected)) {{
            throw new AssertionError(msg + ": expected=" + expected + " actual=" + actual);
        }}
    }}

    static void typeAsciiPhrase(P26InputMethodService s, String phrase) {{
        for (char c : phrase.toCharArray()) {{
            if (c == ' ') {{
                s.onKeyDown(KeyEvent.KEYCODE_SPACE, new KeyEvent(57));
            }} else {{
                int foundScan = -1;
                for (int sc = 14; sc <= 57; sc++) {{
                    if (PassportLayout.letterForScanCode(sc, 0, Prefs.layout, Prefs.swapYz) == c) {{
                        foundScan = sc;
                        break;
                    }}
                }}
                if (foundScan < 0) throw new AssertionError("No scancode for " + c);
                s.onKeyDown(KeyEvent.KEYCODE_A, new KeyEvent(foundScan));
            }}
        }}
    }}

    public static void main(String[] args) throws Exception {{
        P26InputMethodService s = new P26InputMethodService();
        GlideDecoder d = s.decoder;
        for (int i = 0; i < 1000 && !d.isReady(); i++) Thread.sleep(10);
        if (!d.isReady()) throw new AssertionError("Decoder not ready");

        if (args.length > 0 && "restart".equals(args[0])) {{
            List<String> after1 = d.predictNextWords("", "zaztest", false);
            List<String> after2 = d.predictNextWords("dis", "zaztest", false);
            if (after1.contains("xuxbidule") || after2.contains("xuxbidule")) {{
                throw new AssertionError("Deleted word xuxbidule reappeared after restart! " + after1 + " / " + after2);
            }}
            assertEq(d.getPersonalWords(), Arrays.asList("zaztest"), "Remaining personal words after restart");
            assertEq(d.getLearnedBigramCount(), Integer.parseInt(args[1]), "Consistent bigram pair count across restart");
            System.out.println("JAVA_RESTART_CHECK_OK");
            return;
        }}

        // 0. Verify Two-Tier v3.5.0 indexed lexicon counts & run 200+ real-world EN/DE/Multilang benchmark!
        if (Prefs.getEnabledLangsMask(s) == 2 || Prefs.getEnabledLangsMask(s) == 63) {{
            int maskVal = Prefs.getEnabledLangsMask(s);
            if (maskVal == 2 && d.getIndexedWordCount() < 130000) {{
                throw new AssertionError("EN v3.5 index too small: " + d.getIndexedWordCount());
            }}
            if (maskVal == 63 && d.getIndexedWordCount() < 680000) {{
                throw new AssertionError("6-lang v3.5 deduplicated index too small: " + d.getIndexedWordCount());
            }}

            // --- 85 Real-World English Typos (RTK v1.0.4 Parity & Surpass Benchmark) ---
            String[][] enTypos = {{
                // Contractions & pronouns
                {{"i", "I"}}, {{"im", "I'm"}}, {{"ive", "I've"}}, {{"dont", "don't"}}, {{"cant", "can't"}},
                {{"wont", "won't"}}, {{"didnt", "didn't"}}, {{"doesnt", "doesn't"}}, {{"isnt", "isn't"}},
                {{"wasnt", "wasn't"}}, {{"arent", "aren't"}}, {{"wouldnt", "wouldn't"}}, {{"couldnt", "couldn't"}},
                {{"shouldnt", "shouldn't"}}, {{"thats", "that's"}}, {{"whats", "what's"}}, {{"heres", "here's"}},
                {{"theres", "there's"}}, {{"wheres", "where's"}}, {{"youre", "you're"}}, {{"theyre", "they're"}},
                {{"youve", "you've"}}, {{"weve", "we've"}}, {{"yall", "y'all"}}, {{"lets", "let's"}},
                // Fused contractions & missed spaces
                {{"idont", "I don't"}}, {{"icant", "I can't"}}, {{"iwont", "I won't"}}, {{"imnot", "I'm not"}},
                {{"alot", "a lot"}}, {{"thankyou", "thank you"}}, {{"ofcourse", "of course"}},
                {{"atleast", "at least"}}, {{"aswell", "as well"}}, {{"rightnow", "right now"}},
                {{"thisis", "this is"}}, {{"goingto", "going to"}}, {{"isnot", "is not"}}, {{"letme", "let me"}},
                {{"havea", "have a"}},
                // Zinwa P26 Row-2 V/B-flanking-Spacebar fat-finger splits
                {{"thevbest", "the best"}}, {{"isvnot", "is not"}}, {{"thankbyou", "thank you"}}, {{"goingvto", "going to"}},
                // 2-thumb rollover transpositions
                {{"teh", "the"}}, {{"hte", "the"}}, {{"adn", "and"}}, {{"nad", "and"}}, {{"taht", "that"}},
                {{"wiht", "with"}}, {{"waht", "what"}}, {{"jsut", "just"}}, {{"ahve", "have"}}, {{"konw", "know"}},
                {{"abotu", "about"}}, {{"tihs", "this"}}, {{"yoru", "your"}}, {{"yuo", "you"}}, {{"cna", "can"}},
                {{"fro", "for"}}, {{"liek", "like"}}, {{"tiem", "time"}}, {{"wokr", "work"}}, {{"wehn", "when"}},
                {{"tehy", "they"}}, {{"peopel", "people"}}, {{"thnik", "think"}}, {{"frist", "first"}},
                // Neighbor-key slips, omitted/doubled letters, orthographic traps & distance-2
                {{"autocrrect", "autocorrect"}}, {{"autocorect", "autocorrect"}}, {{"autocrret", "autocorrect"}},
                {{"dictionry", "dictionary"}}, {{"dictonary", "dictionary"}},
                {{"keybaord", "keyboard"}}, {{"keybord", "keyboard"}}, {{"touchapd", "touchpad"}},
                {{"typnig", "typing"}}, {{"typinf", "typing"}}, {{"awsome", "awesome"}},
                {{"wierd", "weird"}}, {{"recieve", "receive"}}, {{"beleive", "believe"}}, {{"thier", "their"}},
                {{"freind", "friend"}}, {{"freind's", "friend's"}},
                {{"definately", "definitely"}}, {{"definitly", "definitely"}},
                {{"seperate", "separate"}}, {{"tommorow", "tomorrow"}}, {{"tomorow", "tomorrow"}},
                {{"untill", "until"}}, {{"occured", "occurred"}}, {{"begining", "beginning"}},
                {{"becuase", "because"}}, {{"beacuse", "because"}}, {{"alreayd", "already"}},
                {{"buisness", "business"}}, {{"enviroment", "environment"}}, {{"goverment", "government"}},
                {{"immediatly", "immediately"}}, {{"intresting", "interesting"}}, {{"neccessary", "necessary"}},
                {{"probaly", "probably"}}, {{"realy", "really"}}, {{"rember", "remember"}},
                {{"succesful", "successful"}}, {{"suprise", "surprise"}}, {{"unfortunatly", "unfortunately"}},
                {{"writting", "writing"}}, {{"beutiful", "beautiful"}}, {{"improtant", "important"}},
                // 2-letter physical-keyboard neighbor & transposition typos
                {{"ut", "it"}}, {{"fo", "of"}}, {{"palce", "place"}},
                // Canonical English casing & camelCase brands
                {{"monday", "Monday"}}, {{"english", "English"}}, {{"android", "Android"}}, {{"iphone", "iPhone"}}
            }};
            int fixedCount = 0;
            List<String> misses = new ArrayList<>();
            for (String[] pair : enTypos) {{
                String got = d.autoCorrectWord(pair[0], "we", "think", false);
                if (pair[1].equals(got)) {{
                    fixedCount++;
                }} else {{
                    misses.add(pair[0] + " -> expected '" + pair[1] + "' got '" + got + "'");
                }}
            }}
            if (fixedCount < enTypos.length - 1) {{
                throw new AssertionError("EN typo benchmark below target (" + fixedCount + "/" + enTypos.length + "): " + misses);
            }}

            // --- 65 Valid Modern Words, Inflections, Possessives, Slang & Tech Terms (MUST return null = 0% false positives!) ---
            String[] validEnWords = {{
                "the", "and", "that", "have", "with", "this", "from", "they", "would", "there",
                "their", "what", "about", "which", "when", "make", "like", "time", "just", "know",
                "people", "into", "year", "your", "good", "some", "could", "them", "other", "than",
                "then", "now", "look", "only", "come", "its", "over", "think", "also", "back",
                "well", "were", "ill", "shed", "form", "hand",
                // Modern / inflected words that v3.4.1 previously mangled or missed!
                "texting", "chargers", "keyboards", "wallpapers", "biking", "screenshots",
                "touchpad", "autocorrect", "unbelievable", "scrolling", "trackpad", "typing",
                "dictionary", "friend's", "brother's", "you've", "don't", "open-source", "well-known",
                // Protected chat slang & P26/Android tech terms (including 2-char ok/yo/tv/pc/vs/um/uh)
                "ok", "yo", "tv", "pc", "vs", "um", "uh", "ha", "ah",
                "lol", "lmao", "idk", "tbh", "btw", "omg", "brb", "ngl", "imo", "smh",
                "pls", "plz", "thx", "nvm", "yup", "nope",
                "apk", "adb", "rtk", "pkb", "bb10", "zinwa", "qwertz", "qwerty", "azerty", "magisk",
                // Intentional mid-sentence capitalized Proper Names
                "Irfan", "Dexxa"
            }};
            for (String vw : validEnWords) {{
                String mangled = d.autoCorrectWord(vw, "we", "think", false);
                if (mangled != null) {{
                    throw new AssertionError("FALSE POSITIVE on valid word '" + vw + "' -> mangled to '" + mangled + "' (mask=" + maskVal + ")");
                }}
            }}

            // Verify German noun capitalization + Turkish/Spanish accent restoration in 6-lang mode!
            if (maskVal == 63) {{
                assertEq(d.autoCorrectWord("haus", "ich", "habe", false), "Haus", "DE noun capitalization haus -> Haus");
                assertEq(d.autoCorrectWord("hand", "meine", "linke", false), "Hand", "DE noun capitalization hand -> Hand in DE context");
                assertEq(d.autoCorrectWord("tesekkur", "merhaba", "cok", false), "teşekkür", "TR tesekkur -> teşekkür");
                assertEq(d.autoCorrectWord("anos", "muchas", "gracias", false), "años", "ES anos -> años");
                assertEq(d.autoCorrectWord("ut", "this", "is", false), "it", "Bilingual 'this is ut' -> 'it'");
                assertEq(d.autoCorrectWord("cq", "est", "tout", false), "ça", "Bilingual 'cq' -> 'ça'");
            }}

            // Context-sensitive 2-letter disambiguation ("this is ut" -> "it", "this si" -> "is" vs "we think si" -> "so", "want ti/ot" -> "to" vs "we think ti" -> "it"!)
            assertEq(d.autoCorrectWord("ut", "this", "is", false), "it", "EN 'this is ut' -> 'it'");
            assertEq(d.autoCorrectWord("si", "", "this", false), "is", "EN 'this si' -> 'is'");
            assertEq(d.autoCorrectWord("si", "we", "think", false), "so", "EN 'we think si' -> 'so'");
            assertEq(d.autoCorrectWord("ot", "i", "want", false), "to", "EN 'I want ot' -> 'to'");
            assertEq(d.autoCorrectWord("ti", "i", "want", false), "to", "EN 'I want ti' -> 'to'");
            assertEq(d.autoCorrectWord("ti", "we", "think", false), "it", "EN 'we think ti' -> 'it'");

            // Mid-word typo-tolerant prefix completions for Flick-Up!
            List<String> pKeyvo = d.predictPrefix("keyvo", "on", "the", false);
            if (!pKeyvo.contains("keyboard")) {{
                throw new AssertionError("Expected typo-tolerant prefix 'keyvo' -> 'keyboard', got " + pKeyvo);
            }}
            List<String> pAutocrr = d.predictPrefix("autocrrect", "test", "the", false);
            if (!pAutocrr.contains("autocorrect")) {{
                throw new AssertionError("Expected prefix 'autocrrect' -> 'autocorrect', got " + pAutocrr);
            }}

            // v3.6.0 Binary 101k N-gram LM + English Real-Word & 2-Word Lookahead Retro-Correction Suite!
            if (d.getContextualTransitionCount() < 95000) {{
                throw new AssertionError("Expected >=95k binary N-gram transitions, got " + d.getContextualTransitionCount());
            }}
            List<String> predPlEn = d.predictNextWords("the", "keyboards", false);
            if (!predPlEn.contains("are") || predPlEn.contains("is")) {{
                throw new AssertionError("Expected plural verb agreement 'the keyboards -> are' (not 'is'), got " + predPlEn);
            }}

            EditorInfo enNorm = new EditorInfo();
            enNorm.inputType = InputType.TYPE_CLASS_TEXT;
            enNorm.initialSelStart = 0;
            enNorm.initialSelEnd = 0;
            Prefs.learn = false;
            Prefs.autoCorrect = true;
            Prefs.layout = PassportLayout.LAYOUT_QWERTY;
            Prefs.swapYz = false;

            String[][] enSentences = {{
                {{"this us great ", "This is great "}},
                {{"that us awesome ", "That is awesome "}},
                {{"come with us ", "Come with us "}}, // MUST preserve valid 'with us'!
                {{"don t worry ", "Don't worry "}},
                {{"a apple and a hour ", "An apple and an hour "}},
                {{"a user and a one ", "A user and a one "}}, // MUST preserve 'a user' / 'a one'!
                {{"its working great ", "It's working great "}},
                {{"its battery is good ", "Its battery is good "}}, // MUST preserve possessive 'its battery'!
                {{"your welcome my friend ", "You're welcome my friend "}},
                {{"your phone is fast ", "Your phone is fast "}}, // MUST preserve possessive 'your phone'!
                {{"their going home ", "They're going home "}},
                {{"their house is big ", "Their house is big "}} // MUST preserve possessive 'their house'!
            }};
            for (String[] sc : enSentences) {{
                s.conn.reset("");
                s.onStartInput(enNorm, false);
                typeAsciiPhrase(s, sc[0]);
                assertEq(s.conn.buf.toString(), sc[1], "EN v3.6.0 contextual sentence '" + sc[0] + "'");
            }}
            Prefs.layout = PassportLayout.LAYOUT_QWERTZ;
            Prefs.swapYz = true;
            Prefs.autoCorrect = false;
            Prefs.learn = true;

            System.out.println("JAVA_BENCH_OK mask=" + maskVal + " count=" + d.getIndexedWordCount()
                    + " core=" + d.getCoreIndexedWordCount()
                    + " lmTransitions=" + d.getContextualTransitionCount()
                    + " enTypos=" + fixedCount + "/" + enTypos.length
                    + " validChecked=" + validEnWords.length + " (0 false positives)");
            return;
        }}
        if (Prefs.getEnabledLangsMask(s) == 511) {{
            if (d.getIndexedWordCount() < 750000) throw new AssertionError("9-lang v3.5 index too small: " + d.getIndexedWordCount());
            EditorInfo cjkEi = new EditorInfo();
            cjkEi.inputType = InputType.TYPE_CLASS_TEXT;
            cjkEi.initialSelStart = 0;
            cjkEi.initialSelEnd = 0;

            // Test Chinese Pinyin (拼): "nihao" + Space -> "你好" (no trailing space!) + next-word N-grams
            Prefs.scriptMode = CjkEngine.SCRIPT_ZH;
            s.conn.reset("");
            s.onStartInput(cjkEi, false);
            typeAsciiPhrase(s, "nihao ");
            assertEq(s.conn.buf.toString(), "你好", "Chinese Pinyin Space commit without trailing space");
            if (!s.hudView.candidates.contains("吗")) {{
                throw new AssertionError("Expected Chinese N-gram after 你好, got " + s.hudView.candidates);
            }}

            // Test Korean 2-Bulsik (한): "dkssud" -> "안녕", Hangul prediction -> "안녕하세요", backspace Jamo decomposition
            Prefs.scriptMode = CjkEngine.SCRIPT_KO;
            s.conn.reset("");
            s.onStartInput(cjkEi, false);
            typeAsciiPhrase(s, "dkssud");
            assertEq(s.conn.buf.toString(), "안녕", "Korean 2-Bulsik real-time Hangul composition");
            if (!s.hudView.candidates.contains("안녕하세요")) {{
                throw new AssertionError("Expected 안녕하세요 in Korean prefix candidates: " + s.hudView.candidates);
            }}
            s.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(14));
            assertEq(s.conn.buf.toString(), "안녀", "Korean Jamo backspace decomposes batchim ㅇ -> 안녀");

            // Test Korean liaison rollover: "gksk" (ㅎ ㅏ ㄴ ㅏ) -> "하나"
            s.conn.reset("");
            s.onStartInput(cjkEi, false);
            typeAsciiPhrase(s, "gksk");
            assertEq(s.conn.buf.toString(), "하나", "Korean 2-Bulsik liaison rollover 한 + ㅏ -> 하나");

            // Test Japanese Romaji (あ): "arigatou" + Space -> "ありがとう" (no trailing space) + arbitrary Romaji -> Hiragana/Katakana
            Prefs.scriptMode = CjkEngine.SCRIPT_JA;
            s.conn.reset("");
            s.onStartInput(cjkEi, false);
            typeAsciiPhrase(s, "arigatou ");
            assertEq(s.conn.buf.toString(), "ありがとう", "Japanese Romaji Space commit without trailing space");
            List<String> arb = d.predictPrefix("tabemashita", "", "", true);
            if (!arb.contains("たべました")) {{
                throw new AssertionError("Expected deterministic Romaji -> Hiragana たべました, got " + arb);
            }}

            Prefs.scriptMode = CjkEngine.SCRIPT_LATIN;
            d.setActiveScriptMode(CjkEngine.SCRIPT_LATIN);
            // Quick English transposition check ("teh" -> "the") when 9 languages are loaded
            assertEq(d.autoCorrectWord("teh", "in", "all", false), "the", "English transposition teh -> the");
            System.out.println("JAVA_9LANG_CJK_OK count=" + d.getIndexedWordCount());
            return;
        }}
        if (d.getIndexedWordCount() < 150000) throw new AssertionError("FR v3.5 index too small: " + d.getIndexedWordCount());

        // 1. Test ALL password variations + incognito (IME_FLAG_NO_PERSONALIZED_LEARNING)
        int[] pwTypes = {{
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }};
        for (int pt : pwTypes) {{
            for (int pass = 0; pass < 2; pass++) {{
                EditorInfo ei = new EditorInfo();
                ei.inputType = pt;
                ei.initialSelStart = 0;
                ei.initialSelEnd = 0;
                s.conn.reset("");
                s.onStartInput(ei, false);
                assertEq(IpcClient.INST.lastSensitive, true, "IPC sensitive flag");
                assertEq(IpcClient.INST.lastGlide, false, "IPC glide disabled on password");
                if ((pt & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) {{
                    typeAsciiPhrase(s, "zaztest xuxbidule");
                    assertEq(s.conn.buf.toString(), "zaztest xuxbidule", "Literal lowercase password typing");
                    assertEq(s.hudView.candidates, Collections.emptyList(), "Empty HUD candidates on password");
                    s.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
                }}
                assertEq(d.getPersonalWords(), Collections.emptyList(), "Zero words learned on password");
                assertEq(d.getLearnedBigramCount(), 0, "Zero bigrams learned on password");
            }}
        }}
        File nbDir = s.getNoBackupFilesDir();
        assertEq(new File(nbDir, "user_words.tsv").exists(), false, "No user_words.tsv after passwords");
        assertEq(new File(nbDir, "user_bigrams.tsv").exists(), false, "No user_bigrams.tsv after passwords");

        // 1b. Incognito flag (IME_FLAG_NO_PERSONALIZED_LEARNING) + WEB_EMAIL_ADDRESS
        for (int pass = 0; pass < 2; pass++) {{
            EditorInfo inc = new EditorInfo();
            inc.inputType = InputType.TYPE_CLASS_TEXT;
            inc.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            s.conn.reset("");
            s.onStartInput(inc, false);
            typeAsciiPhrase(s, "zaztest xuxbidule");
            s.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
        }}
        assertEq(d.getPersonalWords(), Collections.emptyList(), "Zero words learned in incognito");
        assertEq(d.getLearnedBigramCount(), 0, "Zero bigrams learned in incognito");

        EditorInfo webMail = new EditorInfo();
        webMail.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS;
        s.onStartInput(webMail, false);
        assertEq(IpcClient.INST.lastGlide, false, "Swipe disabled in TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS");

        // 2. Normal learning + complete deletion (including 1-word & 2-word N-grams) + persistence across restart
        for (int pass = 0; pass < 2; pass++) {{
            EditorInfo norm = new EditorInfo();
            norm.inputType = InputType.TYPE_CLASS_TEXT;
            norm.initialSelStart = 0;
            norm.initialSelEnd = 0;
            s.conn.reset("");
            s.onStartInput(norm, false);
            typeAsciiPhrase(s, "tu dis zaztest xuxbidule");
            s.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
        }}
        d.flushPendingIo();
        if (!d.getPersonalWords().contains("xuxbidule") || !d.getPersonalWords().contains("zaztest")) {{
            throw new AssertionError("Expected learned personal words: " + d.getPersonalWords());
        }}
        if (!d.predictNextWords("dis", "zaztest", false).contains("xuxbidule")) {{
            throw new AssertionError("Expected xuxbidule predicted before delete");
        }}

        d.removePersonalWord(s, "xuxbidule");
        d.flushPendingIo();
        if (d.predictNextWords("", "zaztest", false).contains("xuxbidule")
                || d.predictNextWords("dis", "zaztest", false).contains("xuxbidule")) {{
            throw new AssertionError("xuxbidule still predicted after delete!");
        }}
        String bigramsOnDisk = Files.readString(new File(nbDir, "user_bigrams.tsv").toPath());
        if (bigramsOnDisk.toLowerCase().contains("xuxbidule")) {{
            throw new AssertionError("user_bigrams.tsv still contains xuxbidule:\\n" + bigramsOnDisk);
        }}

        // 3. Ambiguous French contractions: "la lune" and "une dune" must NOT auto-contract, while "cest" & "jai" do
        assertEq(d.autoFixContraction("lune", "", "la"), null, "la lune must not become l'une");
        assertEq(d.autoFixContraction("dune", "", "une"), null, "une dune must not become d'une");
        assertEq(d.autoFixContraction("cest", "", ""), "c'est", "cest -> c'est");
        assertEq(d.autoFixContraction("jai", "", ""), "j'ai", "jai -> j'ai");

        // 4. Unified 29-position QWERTZ / QWERTY / AZERTY physical mapping
        assertEq(PassportLayout.buildKeys(2)[0].letter, 'a', "AZERTY grid pos 0");
        assertEq(PassportLayout.letterForScanCode(16, 0, 2, false), 'a', "AZERTY scan 16 -> a");
        assertEq(PassportLayout.symForScanCode(16, 0, 2, false), '1', "AZERTY Fn scan 16 -> 1");
        int[] allScans = {{16,17,18,19,20,21,22,23,24,25, 30,31,32,33,34,35,36,37,38,14, 44,45,46,47,57,48,49,50,28}};
        for (int lid = 0; lid < 3; lid++) {{
            for (boolean sw : new boolean[]{{false, true}}) {{
                PassportLayout.KeySpec[] ks = PassportLayout.buildKeys(lid);
                for (int sc : allScans) {{
                    int pos = PassportLayout.posForScanCode(sc, sw);
                    char expectedL = (ks[pos].letter >= 'a' && ks[pos].letter <= 'z') ? ks[pos].letter : 0;
                    char expectedS = (ks[pos].letter >= 'a' && ks[pos].letter <= 'z') ? ks[pos].symChar : 0;
                    assertEq(PassportLayout.letterForScanCode(sc, 0, lid, sw), expectedL, "Layout " + lid + " scan " + sc);
                    assertEq(PassportLayout.symForScanCode(sc, 0, lid, sw), expectedS, "Layout " + lid + " sym " + sc);
                }}
            }}
        }}

        // 5. 1-char manual cursor move safety & UTF-16 emoji atomic word deletion
        EditorInfo norm = new EditorInfo();
        norm.inputType = InputType.TYPE_CLASS_TEXT;
        norm.initialSelStart = 0;
        norm.initialSelEnd = 0;
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "bon");
        assertEq(s.conn.buf.toString(), "Bon", "Normal auto-shift sentence start");
        // User manually moves cursor 1 character left (from 3 to 2: "Bo|n")
        s.conn.setSelection(2, 2);
        s.onUpdateSelection(3, 3, 2, 2, -1, -1);
        s.onPickPrediction(1, "jour");
        assertEq(s.conn.buf.toString(), "Bojour n", "No destructive prefix deletion after 1-char manual cursor move");

        s.conn.reset("Salut 😀");
        s.onStartInput(norm, false);
        s.onWordDeleteStep(-1);
        assertEq(s.conn.buf.toString(), "Salut ", "Atomic UTF-16 surrogate pair deletion for emoji");

        // 5b. Unspaced Chinese/Japanese swipe-left word delete (2 Hanzi per step + slide-right undo!)
        s.conn.reset("我今天很高兴");
        s.onStartInput(norm, false);
        s.onWordDeleteStep(-1);
        assertEq(s.conn.buf.toString(), "我今天很", "CJK word delete step 1 deletes 2 Hanzi");
        s.onWordDeleteStep(-1);
        assertEq(s.conn.buf.toString(), "我今", "CJK word delete step 2 deletes 2 Hanzi");
        s.onWordDeleteStep(1);
        assertEq(s.conn.buf.toString(), "我今天很", "CJK word delete slide-right restores deleted chunk");
        s.onWordDeleteEnd();

        // 5c. v3.3.0 iPhone-style 2D Cursor Trackpad: multi-line + emoji code-point stepping + Shift selection!
        EditorInfo multi = new EditorInfo();
        multi.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        String mlText = "Ab 😀 cd\\nEf gh ij";
        s.conn.reset(mlText);
        multi.initialSelStart = mlText.length();
        multi.initialSelEnd = mlText.length();
        s.onStartInput(multi, false);
        s.onCursorTrackpadMode(true);
        assertEq(s.hudView.cursorTrackpad, true, "HUD cursor trackpad banner active");
        // Cursor starts at end of line 2 ("Ef gh ij|", colCp = 8). Step left 4 code points -> "Ef g|h ij" (colCp = 4)
        s.onCursorStep(-4, 0, false);
        assertEq(s.conn.cursor, mlText.indexOf("h ij"), "Horizontal cursor step left on line 2");
        // Step UP 1 line -> lands at colCp = 4 on line 1 ("Ab 😀| cd", right after 2-char emoji surrogate pair!)
        s.onCursorStep(0, -1, false);
        assertEq(s.conn.cursor, "Ab 😀".length(), "Vertical cursor step UP preserves code-point column across emoji");
        // Step LEFT 1 code point -> steps cleanly over the entire 2-char UTF-16 emoji ("Ab |😀 cd")!
        s.onCursorStep(-1, 0, false);
        assertEq(s.conn.cursor, "Ab ".length(), "Cursor step left crosses surrogate pair atomically");
        // Select 2 code points right ("😀 ") with select=true
        s.onCursorStep(2, 0, true);
        assertEq(s.conn.selStart, "Ab ".length(), "Selection anchor preserved");
        assertEq(s.conn.cursor, "Ab 😀 ".length(), "Selection end extended across emoji + space");
        s.onCursorTrackpadMode(false);
        assertEq(s.hudView.cursorTrackpad, false, "HUD cursor trackpad banner dismissed");

        // 5d. v3.4.0 Top-row Pull-Down 1..0 preview + commit (and password highlight suppression!)
        s.conn.reset("");
        s.onStartInput(norm, false);
        s.onPullDigitPreview(0);
        assertEq(s.hudView.previewCol, 0, "HUD previews col 0 ('1') in normal text field");
        s.onPullDigitCommit(0);
        assertEq(s.hudView.previewCol, -1, "HUD clears preview on commit");
        s.onPullDigitCommit(9);
        assertEq(s.conn.buf.toString(), "10", "Pull-down col 0 + col 9 types '10'");

        EditorInfo pwField = new EditorInfo();
        pwField.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        s.conn.reset("");
        s.onStartInput(pwField, false);
        s.onPullDigitPreview(4);
        assertEq(s.hudView.previewCol, -1, "Zero visual column highlight leakage on password field");
        s.onPullDigitCommit(4);
        assertEq(s.conn.buf.toString(), "5", "Pull-down digit still commits '5' cleanly in password field");
        s.onStartInput(norm, false);

        // 5e. v3.4.1 Force Auto-Correct on Space (On/Off toggle + accents/transposition/neighbor-key + instant Backspace undo!)
        Prefs.learn = false;
        Prefs.autoCorrect = false;
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "bonjout ");
        assertEq(s.conn.buf.toString(), "Bonjout ", "Auto-correct OFF keeps literal physical typing");

        Prefs.autoCorrect = true;
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "deja tres content ");
        assertEq(s.conn.buf.toString(), "Déjà très content ", "Auto-correct ON fixes missing accents & preserves valid words");

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "bonjout mreci bonjur mercii la lune ");
        assertEq(s.conn.buf.toString(), "Bonjour merci bonjour merci la lune ",
                "Auto-correct ON fixes neighbor-key, transposition, omitted & doubled letters without touching 'la lune'");

        // Instant Backspace undo right after Space restores raw word AND suppresses re-correction on next Space!
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "bonjout");
        assertEq(s.hudView.autoCorrectArmed, true, "HUD center pill highlights armed auto-correction before Space");
        typeAsciiPhrase(s, " ");
        assertEq(s.conn.buf.toString(), "Bonjour ", "Auto-corrected on first Space");
        s.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(14));
        assertEq(s.conn.buf.toString(), "Bonjout", "Single Backspace immediately undoes auto-correction back to raw word");
        typeAsciiPhrase(s, " ");
        assertEq(s.conn.buf.toString(), "Bonjout ", "Pressing Space after Backspace-undo keeps user's literal word!");

        // Never auto-correct inside password fields even when Force Auto-Correct is ON!
        s.conn.reset("");
        s.onStartInput(pwField, false);
        typeAsciiPhrase(s, "bonjout ");
        assertEq(s.conn.buf.toString(), "bonjout ", "Zero auto-correction inside password fields");

        // 5f. v3.5.2 French "Je suis a la maison mais tou" -> "Je suis à la maison mais toi", verb "a" preservation, 2-letter slips & SpellChecker
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "je suis a la maison mais tou ");
        assertEq(s.conn.buf.toString(), "Je suis à la maison mais toi ",
                "Exact user phrase: 'Je suis a la maison mais tou' -> 'Je suis à la maison mais toi'");

        // Verify verb avoir ("Il a faim", "Elle a dit", "Il y a", "Il nous a vu") is NEVER corrupted into "à", while "Il est a" / "Je vais a" become "à"!
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "il a faim et il y a du pain ");
        assertEq(s.conn.buf.toString(), "Il a faim et il y a du pain ",
                "Verb 'avoir' ('il a', 'il y a') preserved untouched");

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "il nous a dit ");
        assertEq(s.conn.buf.toString(), "Il nous a dit ",
                "Object pronoun + verb 'avoir' ('il nous a dit') preserved untouched");

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "je vais a paris ");
        assertEq(s.conn.buf.toString(), "Je vais à Paris ",
                "Movement verb 'je vais a paris' -> 'Je vais à Paris'");

        // Multilingual SpellChecker validation: zero false red underlines on French, elisions, hyphens, slang & Mes Mots!
        for (String validTok : new String[]{{"Je", "suis", "à", "la", "maison", "mais", "toi", "l'école", "aujourd'hui", "peut-être", "mdr", "tkt", "zaztest"}}) {{
            assertEq(d.isSpellCheckValidWord(validTok), true, "SpellChecker valid token: " + validTok);
        }}
        assertEq(d.isSpellCheckValidWord("bonjout"), false, "SpellChecker flags genuine typo 'bonjout'");
        if (d.suggestSpellCheck("bonjout", 3).length == 0 || !"bonjour".equals(d.suggestSpellCheck("bonjout", 3)[0])) {{
            throw new AssertionError("SpellChecker expected top suggestion 'bonjour' for 'bonjout'");
        }}

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "cq va jw tz palce ok cc cv ");
        assertEq(s.conn.buf.toString(), "Ça va je tu place ok cc cv ",
                "2-letter physical neighbor slips (cq->ça, jw->je, tz->tu on QWERTZ), palce->place & 2-char slang protection");

        // Final-word Auto-Correct on Enter (KEYCODE_ENTER) and comma (onFnKey 50 -> ',')!
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "cq");
        s.onFnKey(50); // ',' on M key
        assertEq(s.conn.buf.toString(), "Ça,", "Comma immediately auto-corrects 2-letter 'cq,' -> 'Ça,'");

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "cest cq");
        s.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
        assertEq(s.conn.buf.toString(), "C'est ça", "Pressing Enter auto-corrects final word 'cq' -> 'ça'");

        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "coeur soeur parceque ilvest ");
        assertEq(s.conn.buf.toString(), "Cœur sœur parce que il est ",
                "FR ligatures (œ), fused 'parceque', and V-for-Space split 'ilvest -> il est'");

        // Atomic 1-Backspace undo on multi-word split ("parceque" -> "parce que " -> Backspace -> "parceque")
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "parceque ");
        assertEq(s.conn.buf.toString(), "Parce que ", "Multi-word split committed");
        s.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(14));
        assertEq(s.conn.buf.toString(), "Parceque", "Single Backspace atomically undoes multi-word split");

        // Intra-word apostrophe typed manually via Hold-Enter + C (scanCode 46 -> '\'') and hyphen (scanCode 33 -> '-'):
        // "l'ecole" -> "L'école ", "d'apres" -> "d'après ", "l'ami" -> "l'ami ", "peut-etre" -> "peut-être "
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "l");
        s.onFnKey(46); // '\''
        typeAsciiPhrase(s, "ecole d");
        s.onFnKey(46); // '\''
        typeAsciiPhrase(s, "apres l");
        s.onFnKey(46); // '\''
        typeAsciiPhrase(s, "ami peut");
        s.onFnKey(33); // '-'
        typeAsciiPhrase(s, "etre mdr tkt bcp ");
        assertEq(s.conn.buf.toString(), "L'école d'après l'ami peut-être mdr tkt bcp ",
                "Intra-word apostrophe elisions, hyphen accent fix & FR slang protection");

        // Standalone offline QWERTY Y/Z verification (daemon not connected -> daemonSwappedYz == false):
        // scanCode 21 (top-row 6th key) MUST map to 'y' and scanCode 44 (bottom-row 1st key) MUST map to 'z'!
        assertEq(PassportLayout.letterForScanCode(21, 0, PassportLayout.LAYOUT_QWERTY, false), 'y',
                "Standalone QWERTY scanCode 21 -> 'y'");
        assertEq(PassportLayout.letterForScanCode(44, 0, PassportLayout.LAYOUT_QWERTY, false), 'z',
                "Standalone QWERTY scanCode 44 -> 'z'");

        // 5g. v3.6.0 French Hybrid Contextual N-gram LM, Morpho-Syntactic Agreement, Real-Word & 2-Word Retro-Correction Suite!
        if (d.getContextualTransitionCount() < 95000) {{
            throw new AssertionError("Expected >=95k binary N-gram transitions, got " + d.getContextualTransitionCount());
        }}
        List<String> predPlFr = d.predictNextWords("les", "maisons", false);
        if (!predPlFr.contains("sont") || predPlFr.contains("est")) {{
            throw new AssertionError("Expected plural verb agreement 'les maisons -> sont' (not 'est'), got " + predPlFr);
        }}

        // Direct Morpho-Syntactic unit checks (including accented wrong endings typed or swiped)
        assertEq(d.autoCorrectWord("mangé", "je", "vais", false), "manger", "Modal aller + -é -> infinitive -er");
        assertEq(d.autoCorrectWord("téléchargé", "", "pour", false), "télécharger", "Preposition pour + -é -> infinitive -er");
        assertEq(d.autoCorrectWord("corrigé", "dû", "le", false), "corriger", "aurait dû le corrigé -> corriger");
        assertEq(d.autoCorrectWord("manger", "", "j'ai", false), "mangé", "Auxiliary avoir + -er -> participle -é");
        assertEq(d.autoCorrectWord("arrivée", "je", "suis", false), null, "Preserve female user's 'je suis arrivée'");
        assertEq(d.autoCorrectWord("arrivé", "elle", "est", false), "arrivée", "elle est arrivé -> arrivée");
        assertEq(d.autoCorrectWord("arrivé", "ils", "sont", false), "arrivés", "ils sont arrivé -> arrivés");
        assertEq(d.autoCorrectWord("arrivé", "elles", "sont", false), "arrivées", "elles sont arrivé -> arrivées");
        assertEq(d.autoCorrectWord("mangé", "", "vous", false), "mangez", "Subject vous + -é -> -ez");
        assertEq(d.autoCorrectWord("aidé", "pour", "vous", false), "aider", "Preposition + object vous + -é -> -er");
        assertEq(d.autoCorrectWord("français", "il", "est", false), null, "Never misclassify 'français' as imperfect verb!");
        assertEq(d.autoCorrectWord("clavier", "un", "bon", false), null, "Never misclassify '-er' noun 'clavier' as verb!");

        // Full end-to-end physical typing phrase benchmark across all 5 pillars + zero over-correction guardrails!
        String[][] frContextualPhrases = {{
            // Pillar 2: Morpho-Syntactic Verb & Noun Agreement
            {{"je vais mange ", "Je vais manger "}},
            {{"pour telecharge ", "Pour télécharger "}},
            {{"il aurais du le corrigez ", "Il aurait dû le corriger "}},
            {{"il aurais du corrige ", "Il aurait dû corriger "}},
            {{"j ai manger et j ai oublie ", "J'ai mangé et j'ai oublié "}},
            {{"j ai envie de dormir ", "J'ai envie de dormir "}}, // MUST preserve 'j'ai envie'!
            {{"j ai hate ", "J'ai hâte "}},
            {{"je veux le livre ", "Je veux le livre "}}, // MUST preserve noun 'le livre'!
            {{"je suis aller ", "Je suis allé "}},
            {{"elle est arriver ", "Elle est arrivée "}},
            {{"ils sont arrive ", "Ils sont arrivés "}},
            {{"elles sont arrive ", "Elles sont arrivées "}},
            {{"vous manger ", "Vous mangez "}},
            {{"tu est la et tu a raison ", "Tu es là et tu as raison "}},
            {{"tu es la meilleure ", "Tu es la meilleure "}}, // MUST preserve feminine article 'la meilleure'!
            {{"c etais super et j etait content ", "C'était super et j'étais content "}},
            {{"des probleme et mes ami ", "Des problèmes et mes amis "}},
            {{"les maison et des cadeau et les travail ", "Les maisons et des cadeaux et les travaux "}},
            {{"je les vois ", "Je les vois "}}, // MUST preserve object pronoun 'les' + verb!
            // Pillar 3: Contextual Real-Word Error Decoding
            {{"oui bien sur ", "Oui bien sûr "}},
            {{"tu es ou ", "Tu es où "}},
            {{"oui ou non ", "Oui ou non "}}, // MUST preserve conjunction 'ou'!
            // Pillar 4: 2-Word Sliding-Window Lookahead Retro-Correction
            {{"c est d accord ", "C'est d'accord "}},
            {{"l ecole est a cote ", "L'école est à côté "}},
            {{"a demain ", "À demain "}},
            {{"il a tout compris ", "Il a tout compris "}}, // MUST preserve verb 'il a tout'!
            {{"des que possible ", "Dès que possible "}},
            {{"il est la bas ", "Il est là-bas "}},
            {{"peut etre demain ", "Peut-être demain "}},
            {{"il peut etre la maintenant ", "Il peut être là maintenant "}}, // MUST preserve modal + verb 'il peut être' & upgrade 'là maintenant'!
            {{"ou es tu ", "Où es tu "}}
        }};
        for (String[] pair : frContextualPhrases) {{
            s.conn.reset("");
            s.onStartInput(norm, false);
            typeAsciiPhrase(s, pair[0]);
            assertEq(s.conn.buf.toString(), pair[1], "FR v3.6.0 contextual phrase '" + pair[0] + "'");
        }}

        // Clause-final "la" + Enter / punctuation -> "là" ("tu es la" + Enter -> "Tu es là")!
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "tu es la");
        s.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
        assertEq(s.conn.buf.toString(), "Tu es là", "Clause-final 'tu es la' + Enter -> 'Tu es là'");

        // Pillar 5: Single-Backspace Atomic Undo on 2-Word Retro-Correction ("a cote " -> "À côté " -> DEL -> "A cote" -> Space -> "A cote ")!
        s.conn.reset("");
        s.onStartInput(norm, false);
        typeAsciiPhrase(s, "a cote ");
        assertEq(s.conn.buf.toString(), "À côté ", "2-word retro-correction 'a cote ' -> 'À côté '");
        s.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(14));
        assertEq(s.conn.buf.toString(), "A cote", "Single Backspace atomically restores both words 'A cote'");
        typeAsciiPhrase(s, " ");
        assertEq(s.conn.buf.toString(), "A cote ", "Pressing Space after 2-word undo preserves literal 'A cote '!");

        Prefs.autoCorrect = false;
        Prefs.learn = true;
        s.onStartInput(norm, false);

        // 6. Clipboard: EXTRA_IS_SENSITIVE, image/empty clear, and 3-min monotonic expiry
        ClipData c1 = new ClipData();
        c1.items.add(new ClipItem("123456"));
        s.clipboardManager.primary = c1;
        s.handlePrimaryClipChanged();
        assertEq(s.hudView.hasClipboardChip(), true, "Normal clip shown");

        ClipData cSens = new ClipData();
        cSens.desc.extras.sensitive = true;
        cSens.items.add(new ClipItem("SECRET99"));
        s.clipboardManager.primary = cSens;
        s.handlePrimaryClipChanged();
        assertEq(s.hudView.hasClipboardChip(), false, "Sensitive clip hidden & old clip purged");
        s.conn.reset("");
        s.onPasteClipboard("123456");
        assertEq(s.conn.buf.toString(), "", "Cannot paste purged clip");

        ClipData c2 = new ClipData();
        c2.items.add(new ClipItem("654321"));
        s.clipboardManager.primary = c2;
        s.handlePrimaryClipChanged();
        assertEq(s.hudView.hasClipboardChip(), true, "Second clip shown");
        ClipData cImg = new ClipData();
        cImg.items.add(new ClipItem(null)); // image clip without text
        s.clipboardManager.primary = cImg;
        s.handlePrimaryClipChanged();
        assertEq(s.hudView.hasClipboardChip(), false, "Image clip clears cached text clip");

        ClipData c3 = new ClipData();
        c3.items.add(new ClipItem("888777"));
        s.clipboardManager.primary = c3;
        s.handlePrimaryClipChanged();
        SystemClock.nowMs += 180_001L; // 3 min + 1 ms on monotonic clock
        s.conn.reset("");
        s.onPasteClipboard("888777");
        assertEq(s.conn.buf.toString(), "", "Expired clip rejected on paste");
        assertEq(s.hudView.hasClipboardChip(), false, "Expired clip cleared from HUD");

        System.out.println("REMAINING_BIGRAMS=" + d.getLearnedBigramCount());
        System.out.println("JAVA_AUDIT_TESTS_OK");
    }}
}}
""", encoding="utf-8")

    shutil.copy2(ROOT / "tests/Perf.java", work / "Perf.java")

    run(
        [JAVAC, "--release", "11", "-encoding", "UTF-8", "-cp", ANDROID_JAR, "-d", "out",
         "Context.java", "SystemClock.java", "EditorInfo.java", "ExtractedText.java", "ExtractedTextRequest.java",
         "KeyEvent.java", "PassportLayout.java", "SymbolPalette.java", "CjkEngine.java", "ContextualLanguageModel.java",
         "GlideDecoder.java", "Polyglot.java", "ReadingIndex.java", "CompactWords.java", "Dialogue.java", "DialogueMemory.java", "SubwordModel.java", "ResidualModel.java", "RibbonSession.java", "ContextBridge.java", "TypingExtras.java", "GestureTrace.java", "MotorProfile.java", "NextRanker.java", "WindowModel.java", "ShortlistRanker.java", "FinalRanker.java", "SequenceModel.java", "ModelData.java", "ContextDecision.java", "TestV3.java", "Perf.java"],
        cwd=work,
    )


def exercise_edits(work: Path):
    cp = f"out:{ANDROID_JAR}"
    run([JAVAC, "--release", "11", "-encoding", "UTF-8", "-cp", cp, "-d", "out",
         str(ROOT / "tests/Editing.java")], cwd=work)
    command = [JAVA, "-Xmx512m", "-Dmask=3", "-cp", cp, "com.zinwa.p26touch.Editing"]
    assert "EDIT_OK" in run(command, cwd=work)
    assert "EDIT_RESTART_OK" in run(command + ["restart"], cwd=work)
    print("[OK] Deferred decisions, layouts, HUD, selection, undo, refusal persistence and purge")


def build_and_run_java_tests_and_perf(work: Path):
    prepare_java(work)
    out_en = run([JAVA, "-Xmx512m", "-Dmask=2", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.TestV3"], cwd=work)
    assert "JAVA_BENCH_OK" in out_en, out_en
    print("[OK] English v3.5 benchmark passed (" + out_en.strip() + ")")

    out_6 = run([JAVA, "-Xmx512m", "-Dmask=63", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.TestV3"], cwd=work)
    assert "JAVA_BENCH_OK" in out_6, out_6
    print("[OK] 6-Language simultaneous v3.5 benchmark passed (" + out_6.strip() + ")")

    out_9 = run([JAVA, "-Xmx512m", "-Dmask=511", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.TestV3"], cwd=work)
    assert "JAVA_9LANG_CJK_OK" in out_9, out_9
    print("[OK] CJK 9-language tests passed (" + out_9.strip() + ": Chinese Pinyin, Korean 2-Bulsik Hangul + Jamo backspace, Japanese Romaji)")

    out_1 = run([JAVA, "-Dmask=1", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.TestV3"], cwd=work)
    assert "JAVA_AUDIT_TESTS_OK" in out_1, out_1
    m = re.search(r"REMAINING_BIGRAMS=(\d+)", out_1)
    assert m, out_1
    rem_bigrams = m.group(1)

    out_restart = run([JAVA, "-Dmask=1", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.TestV3", "restart", rem_bigrams], cwd=work)
    assert "JAVA_RESTART_CHECK_OK" in out_restart, out_restart
    print("[OK] Java IME & Decoder tests passed (passwords, incognito, Mes Mots restart purge, contractions, AZERTY, cursor/UTF-16, clipboard)")

    # Clean learning dir before running identical Perf benchmark
    shutil.rmtree(work / "nobackup", ignore_errors=True)
    shutil.rmtree(work / "files", ignore_errors=True)

    exercise_edits(work)
    print("\n--- Benchmark Mac ARM64 (60 warmups + 200 runs, -Xmx512m) ---")
    perf_fr = run([JAVA, "-Xmx512m", "-Dmask=1", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.Perf"], cwd=work)
    print(perf_fr.strip())
    perf_all = run([JAVA, "-Xmx512m", "-Dmask=63", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.Perf"], cwd=work)
    print(perf_all.strip())
    perf_9 = run([JAVA, "-Xmx512m", "-Dmask=511", "-cp", f"out:{ANDROID_JAR}", "com.zinwa.p26touch.Perf"], cwd=work)
    print(perf_9.strip())


def main():
    with tempfile.TemporaryDirectory(prefix="p26-v3-verify-") as tmp:
        work = Path(tmp)
        build_and_run_cpp_tests(work)
        build_and_run_java_tests_and_perf(work)
    print("\nALL_V3_AUDIT_CHECKS_PASSED")


if __name__ == "__main__":
    main()
