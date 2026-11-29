/*
 * SPDX-FileCopyrightText: 2026 BOBtheBlinker
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sycamoreperipheralmanager;

import android.content.Context;
import android.hardware.input.InputManager;
import android.hardware.input.InputManagerGlobal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import com.android.internal.os.DeviceKeyHandler;

/**
 * Lineage DeviceKeyHandler for the keyboard folio's multitasking keys.
 * Loaded into system_server by PhoneWindowManager (config_deviceKeyHandlerLibs/Classes).
 *
 * The folio's full-screen / split-screen keys arrive as MACRO_1 / MACRO_2
 * (remapped in Vendor_17ef_Product_61ba.kl), which AOSP ignores. We translate them
 * into the system's own keyboard shortcuts:
 *   MACRO_1 (full screen)  -> Meta+Ctrl+DPAD_UP
 *   MACRO_2 (split screen) -> Meta+Ctrl+DPAD_RIGHT
 */
public class KeyHandler implements DeviceKeyHandler {
    private static final String TAG = "SycamoreKeyHandler";

    // Swap these if the shortcut helper (Meta+/) lists them differently.
    private static final int FULLSCREEN_ARROW = KeyEvent.KEYCODE_DPAD_UP;
    private static final int SPLITSCREEN_ARROW = KeyEvent.KEYCODE_DPAD_RIGHT;

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    public KeyHandler(Context context) {
    }

    @Override
    public KeyEvent handleKeyEvent(KeyEvent event) {
        final int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_MACRO_1 && code != KeyEvent.KEYCODE_MACRO_2) {
            return event; // not ours, pass through
        }
        if (!isFolio(event.getDeviceId())) {
            return event;
        }
        // Consume both down and up; fire the shortcut once, on key up.
        if (event.getAction() == KeyEvent.ACTION_UP) {
            final int arrow = code == KeyEvent.KEYCODE_MACRO_1
                    ? FULLSCREEN_ARROW : SPLITSCREEN_ARROW;
            // Inject asynchronously, off the policy callback, to avoid re-entrancy.
            mHandler.post(() -> sendMetaCtrl(arrow));
        }
        return null;
    }

    private static boolean isFolio(int deviceId) {
        InputDevice dev = InputDevice.getDevice(deviceId);
        return dev != null
                && dev.getVendorId() == KeyboardUtils.KEYBOARD_VENDOR_ID
                && dev.getProductId() == KeyboardUtils.KEYBOARD_PRODUCT_ID;
    }

    private static void sendMetaCtrl(int arrow) {
        final long now = SystemClock.uptimeMillis();
        final int meta = KeyEvent.META_META_ON | KeyEvent.META_META_LEFT_ON;
        final int metaCtrl = meta | KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;

        inject(now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_META_LEFT, meta);
        inject(now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, metaCtrl);
        inject(now, KeyEvent.ACTION_DOWN, arrow, metaCtrl);
        inject(now, KeyEvent.ACTION_UP, arrow, metaCtrl);
        inject(now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, meta);
        inject(now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_META_LEFT, 0);
        Log.d(TAG, "sent Meta+Ctrl+" + KeyEvent.keyCodeToString(arrow));
    }

    private static void inject(long downTime, int action, int code, int metaState) {
        KeyEvent ev = new KeyEvent(downTime, SystemClock.uptimeMillis(), action, code,
                0 /* repeat */, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0 /* scancode */,
                KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD);
        InputManagerGlobal.getInstance().injectInputEvent(ev,
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
    }
}
