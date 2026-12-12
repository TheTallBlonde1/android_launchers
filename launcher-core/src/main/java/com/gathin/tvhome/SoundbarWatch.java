package com.gathin.tvhome;

/**
 * Keeps the sound output sensible when the soundbar goes away or comes back, without overriding what a person chose.
 *
 * Android lists the HDMI ARC output only while the bar is there. The TV also drops and re-adds it for about 80 ms,
 * roughly ten seconds after every speaker change (it re-negotiates ARC). The first version of this logic reacted to every
 * add and remove, so ten seconds after someone chose TV speakers the bar "came back" and the launcher selected it again.
 *
 * Two rules fix that. The caller waits {@link #SETTLE_MS} after each change and reports only the state it then finds
 * (a flap is over by then, so it reports "no change"). And the bar is re-selected only when this class moved the sound
 * to the TV itself because the bar had gone: a person's own choice is never undone.
 */
final class SoundbarWatch {
    /** How long an ARC change must hold before it counts. The flap lasts under a second; a bar that is switched off does not return. */
    static final long SETTLE_MS = 3000;

    enum Action { NONE, GO_TV, GO_BAR }

    /** Whether the bar was present when last reported; null until the first report. */
    private Boolean present;
    /** The sound is on the TV because the bar vanished, not because anyone chose it. */
    private boolean autoSwitched;

    /** Seeds the state without acting, from what Android lists at start. */
    void start(boolean barPresent) {
        present = barPresent;
    }

    /** The bar's state after it has held for {@link #SETTLE_MS}; says what, if anything, to do about it. */
    Action settle(boolean barPresent, String selected) {
        Boolean before = present;
        present = barPresent;
        if (before == null || before == barPresent) return Action.NONE;
        if (!barPresent) {
            if (!SpeakerOutput.AUDIO_SYSTEM.equals(selected)) return Action.NONE;
            autoSwitched = true;
            return Action.GO_TV;
        }
        if (autoSwitched) {
            autoSwitched = false;
            return Action.GO_BAR;
        }
        return Action.NONE;
    }

    /** A person chose an output: the sound stays where they put it. */
    void userChose() {
        autoSwitched = false;
    }

    /** The launcher moved the sound to the TV because the bar is not there (the start-up check). */
    void markAutoSwitched() {
        autoSwitched = true;
    }
}
