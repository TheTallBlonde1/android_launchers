package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Chooses TV speakers or the soundbar the way Sony's own Settings does, because that is the only way that works.
 *
 * Sony's Speakers dialog writes the choice to Sony's settings provider ({@code audio.speakers}, writable only by Sony's
 * signed apps). Two services listen to that value. AudioOutputService sets the TV's side: the MTK speaker config and
 * the audio patch. BraviaSyncService.CecAudioController sends the soundbar its HDMI-CEC
 * {@code <System Audio Mode Request>}: "leave system-audio mode" for TV speakers, "take the sound" (waking it) for the
 * soundbar. {@code IAudioOutputService.setSpeakers}, which {@link SpeakerOutput} calls directly, only does the first
 * half, so choosing TV speakers left the soundbar in system-audio mode and still playing.
 *
 * So this opens Sony's dialog and taps the wanted row with an accessibility gesture, which is the same as pressing it
 * with a finger. The service never reads the screen: HomeKeyService declares canPerformGestures, not
 * canRetrieveWindowContent. The dialog closes itself after the tap. If the gesture service is not running the caller
 * falls back to the direct call (TV side only).
 */
final class SpeakerPicker {
    static final String PKG = "com.android.tv.settings";
    static final String ACTIVITY = "com.sony.dtv.settings.sound.SpeakerDialogActivity";

    /** Where the rows sit in Sony's side panel, as fractions of the screen (read from a 1080p screenshot of it). */
    static final float COLUMN = 0.75f;
    static final float ROW_TV = 0.213f;
    static final float ROW_BAR = 0.298f;

    private static final String TAG = "SpeakerPicker";
    /** Counted down by HomeKeyService when the dialog's window appears. */
    private static volatile CountDownLatch shown;

    private SpeakerPicker() {
    }

    /** Whether the dialog can be driven: the gesture service is running with its capability, and Sony's dialog exists. */
    static boolean available(Context ctx) {
        HomeKeyService service = HomeKeyService.running;
        if (service == null) return false;
        AccessibilityServiceInfo info = service.getServiceInfo();
        if (info == null || (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) == 0) return false;
        return ctx.getPackageManager().resolveActivity(dialogIntent(), 0) != null;
    }

    private static Intent dialogIntent() {
        return new Intent().setComponent(new ComponentName(PKG, ACTIVITY)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Where to tap, as fractions of the screen, for an output ({@code SpeakerOutput.TV} or {@code AUDIO_SYSTEM}). */
    static float rowFor(String output) {
        return SpeakerOutput.TV.equals(output) ? ROW_TV : ROW_BAR;
    }

    /** HomeKeyService reports every window change here; the dialog's arrival releases {@link #pick}. */
    static void onWindow(CharSequence pkg, CharSequence cls) {
        CountDownLatch latch = shown;
        if (latch != null && pkg != null && cls != null && PKG.contentEquals(pkg) && cls.toString().endsWith("SpeakerDialogActivity")) {
            latch.countDown();
        }
    }

    /**
     * Opens the dialog, taps {@code wanted}, and waits until {@code read} reports it. Blocks the calling worker thread
     * for up to about ten seconds. Returns false, having tapped nothing the dialog did not show for, when the dialog
     * never appears or the TV never reports the new value.
     */
    static boolean pick(String wanted, Supplier<String> read) {
        HomeKeyService service = HomeKeyService.running;
        if (service == null) return false;
        CountDownLatch latch = new CountDownLatch(1);
        shown = latch;
        try {
            service.startActivity(dialogIntent());
            // No tap until the dialog's window is up: a tap with nothing there would land on Home.
            if (!latch.await(4, TimeUnit.SECONDS)) {
                Log.w(TAG, "Sony's Speakers dialog did not appear");
                return false;
            }
            Thread.sleep(700);   // let the panel finish sliding in
            for (int attempt = 0; attempt < 2; attempt++) {
                tap(service, wanted);
                // The dialog applies the choice at once; wait long enough that a second tap is never sent after it closed.
                for (int i = 0; i < 6; i++) {
                    Thread.sleep(250);
                    if (wanted.equals(read.get())) return true;
                }
            }
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);   // do not leave Sony's dialog open
            Log.w(TAG, "tapped " + wanted + " but the TV still reports " + read.get());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (RuntimeException e) {
            Log.w(TAG, "could not drive Sony's Speakers dialog: " + e);
            return false;
        } finally {
            shown = null;
        }
    }

    private static void tap(AccessibilityService service, String output) throws InterruptedException {
        DisplayMetrics screen = service.getResources().getDisplayMetrics();
        Path point = new Path();
        point.moveTo(screen.widthPixels * COLUMN, screen.heightPixels * rowFor(output));
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point, 0, 60)).build();
        CountDownLatch done = new CountDownLatch(1);
        boolean sent = service.dispatchGesture(gesture, new AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                done.countDown();
            }
            @Override public void onCancelled(GestureDescription g) {
                done.countDown();
            }
        }, null);
        if (sent) done.await(1, TimeUnit.SECONDS);
    }
}
