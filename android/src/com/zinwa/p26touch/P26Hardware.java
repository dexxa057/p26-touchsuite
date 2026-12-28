package com.zinwa.p26touch;

import android.view.InputDevice;

/** Only the two internal keyboard sensors. Never match the display or a USB mouse by source alone. */
final class P26Hardware {
    private P26Hardware() {}

    static boolean isKeyboardPad(InputDevice device) {
        if (device == null || device.isVirtual() || device.isExternal()) return false;
        String name = device.getName();
        return "touch_kbd".equals(name) || "touch_keypad".equals(name);
    }

    static boolean hasPadMotion(InputDevice device) {
        return isKeyboardPad(device) && (device.supportsSource(InputDevice.SOURCE_TOUCHSCREEN)
                || device.supportsSource(InputDevice.SOURCE_TOUCHPAD)
                || device.supportsSource(InputDevice.SOURCE_MOUSE)
                || device.supportsSource(InputDevice.SOURCE_TOUCH_NAVIGATION));
    }
}
