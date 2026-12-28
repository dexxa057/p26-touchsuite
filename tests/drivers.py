"""Run the real evdev scanner and Android source filters on fixtures only."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

here = Path(__file__).resolve().parent
sdk = Path(os.environ.get("ANDROID_SDK_ROOT", Path.home() / "Library/Android/sdk"))
app = here.parent / "android/src/com/zinwa/p26touch"
java = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home")) / "bin"


def run(*cmd):
    result = subprocess.run(cmd, cwd=work, text=True, capture_output=True)
    if result.returncode:
        sys.stderr.write(result.stdout + result.stderr)
        result.check_returncode()
    print(result.stdout, end="")


with tempfile.TemporaryDirectory(prefix="p26-inputs-") as folder:
    work = Path(folder)
    flags = []
    if sys.platform == "darwin":
        # Import only the NDK's input headers. Use host ioctl encodings on both
        # sides of the mock, with real Linux key codes and input structure fields.
        ndk = sdk / "ndk/28.0.12674087/toolchains/llvm/prebuilt/darwin-x86_64/sysroot/usr/include/linux"
        (work / "linux").mkdir()
        for f in ("input.h", "input-event-codes.h"):
            shutil.copyfile(ndk / f, work / "linux" / f)
        (work / "linux/types.h").write_text("""
#include <stdint.h>
using __u8 = uint8_t;
using __u16 = uint16_t;
using __s16 = int16_t;
using __u32 = uint32_t;
using __s32 = int32_t;
using __u64 = uint64_t;
#define _IOC_READ IOC_OUT
#define _IOC_WRITE IOC_IN
""")
        flags = ["-I", work, "-isysroot", subprocess.check_output(["xcrun", "--show-sdk-path"], text=True).strip()]
    run("clang++", "-std=c++20", "-Wall", "-Wextra", "-Werror", *flags,
        here / "driver_inputs.cpp", "-o", "inputs")
    run("./inputs")

    (work / "InputDevice.java").write_text("""
package android.view;
public final class InputDevice {
    public static final int SOURCE_TOUCHSCREEN=0x1002, SOURCE_MOUSE=0x2002,
            SOURCE_TOUCHPAD=0x100008, SOURCE_TOUCH_NAVIGATION=0x200000;
    private final String name;
    private final int source;
    public InputDevice(String name, int source) { this.name=name; this.source=source; }
    public String getName() { return name; }
    public boolean isVirtual() { return source == -1; }
    public boolean isExternal() { return source == -2; }
    public boolean supportsSource(int mask) { return (source & mask) == mask; }
}
""")
    (work / "CheckPads.java").write_text("""
package com.zinwa.p26touch;
import android.view.InputDevice;
import static android.view.InputDevice.*;
public final class CheckPads {
    public static void main(String[] args) {
        assert !P26Hardware.isKeyboardPad(null);
        for (String name : new String[]{"touch_kbd", "touch_keypad"}) {
            for (int source : new int[]{SOURCE_TOUCHSCREEN, SOURCE_MOUSE, SOURCE_TOUCHPAD,
                    SOURCE_TOUCH_NAVIGATION, SOURCE_MOUSE | SOURCE_TOUCHPAD}) {
                assert P26Hardware.hasPadMotion(new InputDevice(name, source));
            }
            assert !P26Hardware.hasPadMotion(new InputDevice(name, 0x101));
            assert !P26Hardware.isKeyboardPad(new InputDevice(name, -1));
            assert !P26Hardware.isKeyboardPad(new InputDevice(name, -2));
        }
        for (String name : new String[]{"touch_display", "touch_kbd2", "p26-virtual-touch",
                "P26-keyboard", "qpnp_keypad", "mouse"}) {
            assert !P26Hardware.isKeyboardPad(new InputDevice(name, SOURCE_TOUCHSCREEN));
        }
        System.out.println("[OK] Android pad names, touchscreen, mouse, touchpad, navigation and exclusions");
    }
}
""")
    run(java / "javac", "--release", "11", "-d", ".", app / "P26Hardware.java", "InputDevice.java", "CheckPads.java")
    run(java / "java", "-ea", "com.zinwa.p26touch.CheckPads")
