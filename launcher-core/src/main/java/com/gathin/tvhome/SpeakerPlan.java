package com.gathin.tvhome;

/**
 * What a speaker-selection press has to do. The truth table, for the BRAVIA with a soundbar on HDMI ARC:
 *
 * <pre>
 *   now           asked for     what happens
 *   TV speakers   Soundbar      Sony's picker: the TV asks the bar to take the sound (waking it if it is off)
 *   Soundbar      TV speakers   Sony's picker: the TV asks the bar to LEAVE system-audio mode (its stream stops),
 *                               and the TV speakers come on
 *   same          same          nothing: no request is sent, so nothing flaps
 * </pre>
 *
 * Both real switches go through Sony's own Speakers picker (see {@link SpeakerPicker}) because only that route makes
 * the TV send the soundbar the HDMI-CEC request. Sony's {@code setSpeakers} call changes the TV's side only, which is
 * why choosing TV speakers used to leave the soundbar playing.
 */
final class SpeakerPlan {
    private SpeakerPlan() {
    }

    /** The other output; an unknown state counts as TV speakers, so a press goes to the soundbar. */
    static String other(String current) {
        return SpeakerOutput.AUDIO_SYSTEM.equals(current) ? SpeakerOutput.TV : SpeakerOutput.AUDIO_SYSTEM;
    }

    /** False when the TV is already on {@code wanted}, or {@code wanted} is not one of the two outputs. */
    static boolean needsSwitch(String current, String wanted) {
        if (!SpeakerOutput.TV.equals(wanted) && !SpeakerOutput.AUDIO_SYSTEM.equals(wanted)) return false;
        return !wanted.equals(current);
    }
}
