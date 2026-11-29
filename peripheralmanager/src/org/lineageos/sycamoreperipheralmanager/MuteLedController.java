/*
 * SPDX-FileCopyrightText: 2026 BOBtheBlinker
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sycamoreperipheralmanager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.AudioSystem;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Drives the keyboard folio mute LEDs through the Lenovo pogo keyboard driver.
 *
 * keyboard_status takes DECIMAL commands:
 *   1/2 = speaker-mute LED on/off, 3/4 = mic-mute LED on/off.
 * NEVER write anything else: cmd 8 reboots the tablet; 5/7 are unknown.
 */
public final class MuteLedController {
    private static final String TAG = "SycamoreMuteLed";
    private static final String NODE =
            "/sys/devices/platform/soc/soc:lenovo_kb/keyboard_status";

    private static final int SPK_ON = 1, SPK_OFF = 2, MIC_ON = 3, MIC_OFF = 4;

    private static MuteLedController sInstance;

    private final AudioManager mAudio;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private MuteLedController(Context context) {
        mAudio = context.getSystemService(AudioManager.class);

        IntentFilter f = new IntentFilter();
        f.addAction(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED);
        f.addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION);
        f.addAction(AudioManager.VOLUME_CHANGED_ACTION);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                // Let the audio HAL apply the change before we read it back.
                mHandler.postDelayed(MuteLedController.this::sync, 100);
            }
        }, f, Context.RECEIVER_EXPORTED);

        sync();
    }

    public static synchronized void start(Context context) {
        if (sInstance == null) {
            sInstance = new MuteLedController(context.getApplicationContext());
        }
    }

    /** Called by KeyboardUtils on folio attach: the MCU forgets LED state on detach. */
    public static synchronized void onKeyboardConnected() {
        if (sInstance != null) {
            // Give the pogo driver a moment to finish its handshake.
            sInstance.mHandler.postDelayed(sInstance::sync, 500);
        }
    }

    private void sync() {
        // AudioManager.isMicrophoneMute() misses key-initiated mutes (none of the
        // AudioService mute sources get set); AudioSystem reports the state the
        // audio HAL actually applies.
        boolean micMuted = AudioSystem.isMicrophoneMuted();
        boolean spkMuted = mAudio.isStreamMute(AudioManager.STREAM_MUSIC)
                || mAudio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
        write(micMuted ? MIC_ON : MIC_OFF);
        write(spkMuted ? SPK_ON : SPK_OFF);
        Log.d(TAG, "sync: mic=" + micMuted + " spk=" + spkMuted);
    }

    private static void write(int cmd) {
        if (cmd < 1 || cmd > 4) return; // hard guard, see class comment
        try (FileOutputStream out = new FileOutputStream(NODE)) {
            out.write(Integer.toString(cmd).getBytes());
        } catch (IOException e) {
            Log.w(TAG, "write " + cmd + " failed: " + e.getMessage());
        }
    }
}
