package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The speaker-selection truth table: when a press must switch, and to what. */
public class SpeakerPlanTest {
    private static final String TV = SpeakerOutput.TV;
    private static final String BAR = SpeakerOutput.AUDIO_SYSTEM;

    @Test
    public void tvToSoundbarSwitches() {
        assertTrue(SpeakerPlan.needsSwitch(TV, BAR));
    }

    @Test
    public void soundbarToTvSwitches() {
        // The bug case: this one has to send the soundbar its "leave system-audio mode" request.
        assertTrue(SpeakerPlan.needsSwitch(BAR, TV));
    }

    @Test
    public void choosingTheCurrentOutputDoesNothing() {
        assertFalse(SpeakerPlan.needsSwitch(TV, TV));
        assertFalse(SpeakerPlan.needsSwitch(BAR, BAR));
    }

    @Test
    public void anUnknownCurrentOutputStillSwitchesToWhatWasAsked() {
        assertTrue(SpeakerPlan.needsSwitch(null, TV));
        assertTrue(SpeakerPlan.needsSwitch(null, BAR));
    }

    @Test
    public void anUnknownTargetNeverSwitches() {
        assertFalse(SpeakerPlan.needsSwitch(TV, null));
        assertFalse(SpeakerPlan.needsSwitch(BAR, "headphone"));
    }

    @Test
    public void otherFlipsAndTreatsUnknownAsTv() {
        assertEquals(BAR, SpeakerPlan.other(TV));
        assertEquals(TV, SpeakerPlan.other(BAR));
        assertEquals(BAR, SpeakerPlan.other(null));
    }
}
