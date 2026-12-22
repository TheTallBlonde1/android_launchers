package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.util.Log;

import java.util.function.Consumer;

/**
 * speaker_pill (Sony BRAVIA, Android 9): TV speakers or an audio system on HDMI ARC, through Sony's own
 * com.sony.dtv.audiooutput service, the one behind Settings > Sound > Speakers. Its AIDL interface
 * (com.sony.dtv.audiooutput.IAudioOutputService) is exported without a permission; this talks to it with raw
 * transactions, read from the service's onTransact: 1 getSpeakers() -> String, 2 setSpeakers(String). The values are
 * "tv_speakers" and "audio_system". Every call runs on a worker thread and answers on the main thread; on a TV
 * without the service nothing is bound and the pill stays hidden.
 */
final class SpeakerOutput {
    static final String TV = "tv_speakers", AUDIO_SYSTEM = "audio_system";

    private static final String TAG = "SpeakerOutput";
    private static final String PKG = "com.sony.dtv.audiooutput";
    private static final String DESCRIPTOR = "com.sony.dtv.audiooutput.IAudioOutputService";
    private static final int TX_GET_SPEAKERS = IBinder.FIRST_CALL_TRANSACTION;       // 1
    private static final int TX_SET_SPEAKERS = IBinder.FIRST_CALL_TRANSACTION + 1;   // 2

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private volatile IBinder binder;
    private boolean bound;
    /** Runs on the main thread with the current value ("tv_speakers", "audio_system", or null when unknown). */
    private final Consumer<String> onState;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            binder = service;
            if (onBound != null) onBound.run();
            else refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            binder = null;
            main.post(() -> onState.accept(null));
        }
    };

    SpeakerOutput(Context ctx, Consumer<String> onState) {
        this.ctx = ctx.getApplicationContext();
        this.onState = onState;
    }

    /** Whether the TV has the service at all (decides if the pill is shown). */
    static boolean available(Context ctx) {
        return ctx.getPackageManager().resolveService(intent(), 0) != null;
    }

    private static Intent intent() {
        return new Intent(DESCRIPTOR).setPackage(PKG);
    }

    void start() {
        if (bound) return;
        if (thread == null) {
            thread = new HandlerThread("speaker-output");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        try {
            bound = ctx.bindService(intent(), connection, Context.BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            Log.w(TAG, "cannot bind " + PKG + ": " + e.getMessage());
            bound = false;
        }
    }

    void stop() {
        if (bound) {
            try {
                ctx.unbindService(connection);
            } catch (IllegalArgumentException ignored) {
                // already gone
            }
        }
        bound = false;
        binder = null;
        if (thread != null) thread.quitSafely();
        thread = null;
        worker = null;
    }

    /** Reads the current output and reports it. */
    void refresh() {
        Handler w = worker;
        if (w == null) return;
        w.post(() -> {
            String value = get();
            main.post(() -> onState.accept(value));
        });
    }

    /** Switches between TV speakers and the audio system, then reports what the TV says it is now. */
    void toggle(String current) {
        choose(SpeakerPlan.other(current));
    }

    /**
     * A person's choice of output ({@code TV} or {@code AUDIO_SYSTEM}): done through Sony's own Speakers picker so the TV
     * also hands the soundbar over or takes it back (see {@link SpeakerPicker}), then reports what the TV says it is now.
     */
    void choose(String wanted) {
        Handler w = worker;
        if (w == null) return;
        w.post(() -> {
            String value = switchTo(wanted);
            main.post(() -> onState.accept(value));
        });
    }

    /**
     * Blocking, on the worker thread: makes {@code wanted} the output and returns what the TV reports afterwards. Nothing is
     * sent when the TV is already there. If Sony's picker cannot be driven (the gesture helper is not running) it falls back
     * to the direct call, which only changes the TV's side: the soundbar stays in system-audio mode.
     */
    private String switchTo(String wanted) {
        String now = get();
        if (!SpeakerPlan.needsSwitch(now, wanted)) return now;
        if (!SpeakerPicker.pick(wanted, this::get)) {
            Log.w(TAG, "Sony's picker was not usable; setting " + wanted + " directly (the soundbar may keep playing)");
            set(wanted);
        }
        // The service applies the change asynchronously; read back once it has settled.
        try {
            Thread.sleep(400);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return get();
    }

    /**
     * Sets the output to {@code value} (TV or AUDIO_SYSTEM) directly, then reports what the TV says it is now. Only the
     * TV's side changes. For the launcher's own corrections (the soundbar went away or came back), not for a person's
     * choice, which goes through {@link #choose}.
     */
    void setOutput(String value) {
        Handler w = worker;
        if (w == null) return;
        w.post(() -> {
            set(value);
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            String now = get();
            main.post(() -> onState.accept(now));
        });
    }

    /** Set by Home while it is on screen: run after a remote button switched the output, so the pill reads it again. */
    static Runnable onRemoteToggle;

    /**
     * The "speaker" app_keys action (a remote button, through the key helpers): bind, switch to the other output, read
     * it back, say it in a toast, tell Home, and unbind. Self-contained, so it works over any app or HDMI input.
     */
    static void toggleOnce(Context context) {
        Context app = context.getApplicationContext();
        if (!available(app)) {
            Log.w(TAG, "toggleOnce: audio output service not found");
            return;
        }
        final SpeakerOutput[] holder = new SpeakerOutput[1];
        holder[0] = new SpeakerOutput(app, state -> {
            if (state == null) return;   // the disconnect that follows our own unbind
            String label = app.getString(AUDIO_SYSTEM.equals(state) ? R.string.speaker_soundbar : R.string.speaker_tv);
            android.widget.Toast.makeText(app, app.getString(R.string.speaker_now, label), android.widget.Toast.LENGTH_SHORT).show();
            Runnable home = onRemoteToggle;
            if (home != null) home.run();
            holder[0].stop();
        });
        holder[0].onBound = () -> {
            Handler w = holder[0].worker;
            if (w == null) return;
            w.post(() -> {
                String now = holder[0].get();
                if (now == null) {
                    holder[0].main.post(holder[0]::stop);
                    return;
                }
                String after = holder[0].switchTo(SpeakerPlan.other(now));
                holder[0].main.post(() -> holder[0].onState.accept(after));
            });
        };
        holder[0].start();
    }

    /** toggleOnce: runs once the service is bound, instead of the usual read. */
    private Runnable onBound;

    private String get() {
        IBinder b = binder;
        if (b == null) return null;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            b.transact(TX_GET_SPEAKERS, data, reply, 0);
            reply.readException();
            return reply.readString();
        } catch (Exception e) {
            Log.w(TAG, "getSpeakers failed: " + e);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void set(String value) {
        IBinder b = binder;
        if (b == null) return;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeString(value);
            b.transact(TX_SET_SPEAKERS, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "setSpeakers(" + value + ") failed: " + e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
