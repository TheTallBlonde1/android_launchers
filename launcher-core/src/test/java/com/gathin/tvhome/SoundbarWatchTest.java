package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the launcher does when the soundbar's ARC output comes and goes, and what it must leave alone. */
public class SoundbarWatchTest {
    private static final String TV = SpeakerOutput.TV;
    private static final String BAR = SpeakerOutput.AUDIO_SYSTEM;

    private static SoundbarWatch watching(boolean barPresent) {
        SoundbarWatch watch = new SoundbarWatch();
        watch.start(barPresent);
        return watch;
    }

    @Test
    public void aSteadyBarChangesNothing() {
        SoundbarWatch watch = watching(true);
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, BAR));
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, TV));
    }

    @Test
    public void theFlapAfterChoosingTvSpeakersDoesNotUndoTheChoice() {
        // ARC drops and returns within a moment, ten seconds after the person chose TV speakers. By the time the change has
        // held long enough to be reported the bar is back, so the state is unchanged and nothing is selected.
        SoundbarWatch watch = watching(true);
        watch.userChose();
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, TV));
    }

    @Test
    public void aBarThatReturnsAfterAPersonChoseTvStaysOnTv() {
        // Even a real outage must not undo a choice made by hand.
        SoundbarWatch watch = watching(true);
        watch.userChose();
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(false, TV));
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, TV));
    }

    @Test
    public void theBarGoingAwayWhileSelectedMovesTheSoundToTheTv() {
        SoundbarWatch watch = watching(true);
        assertEquals(SoundbarWatch.Action.GO_TV, watch.settle(false, BAR));
    }

    @Test
    public void thatBarComingBackIsSelectedAgain() {
        SoundbarWatch watch = watching(true);
        watch.settle(false, BAR);
        assertEquals(SoundbarWatch.Action.GO_BAR, watch.settle(true, TV));
        // and only once
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, BAR));
    }

    @Test
    public void aPersonChoosingTvWhileTheBarIsOutStopsTheAutomaticReturn() {
        SoundbarWatch watch = watching(true);
        watch.settle(false, BAR);          // moved to the TV automatically
        watch.userChose();                 // then the person chose the TV on purpose
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(true, TV));
    }

    @Test
    public void startUpWithSoundbarSelectedButAbsentReturnsWhenTheBarDoes() {
        SoundbarWatch watch = watching(false);
        watch.markAutoSwitched();          // the launcher moved to the TV at start because the bar was off
        assertEquals(SoundbarWatch.Action.GO_BAR, watch.settle(true, TV));
    }

    @Test
    public void theBarGoingAwayWhileTvIsSelectedChangesNothing() {
        SoundbarWatch watch = watching(true);
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(false, TV));
    }

    @Test
    public void theFirstReportOnlyRecordsTheState() {
        SoundbarWatch watch = new SoundbarWatch();
        assertEquals(SoundbarWatch.Action.NONE, watch.settle(false, BAR));
    }
}
