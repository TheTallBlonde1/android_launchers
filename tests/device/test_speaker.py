#!/usr/bin/env python
r"""On-device tests for the TV's speaker selection (TV speakers / Soundbar).

    python tests/device/test_speaker.py -v                 the whole set (about 4 minutes; it changes the sound output)
    python tests/device/test_speaker.py -v SpeakerSelection.test_soundbar_to_tv_stops_the_soundbar

Needs: the tools venv (scripts\setup-python.ps1), TV_HOST (default: "host" in .personal_info/tv-settings.json), the soundbar on and in system-audio
mode when the run starts, and the Home screen's speaker pill (launcher-android-tv). It presses the pill like a person does
and then measures what the TV did. The output is put back where it was found.

What is measured, all read from the TV (no microphone, so this is the routing and the soundbar's own state, not sound pressure):

  Sony's setting     getprop persist.vendor.svp.aout            tv_speakers | audio_system
  Soundbar stream    dumpsys hdmi_control mSystemAudioActivated  true = the soundbar is in system-audio mode, i.e. it plays the TV's sound
  CEC traffic        logcat HdmiCecController                    <System Audio Mode Request> sent, the soundbar's <Set System Audio Mode> reply
  Output routing     dumpsys media.audio_flinger "Output device" SPEAKER / HDMI_ARC / SPDIF bits
  Soundbar level     <Report Audio Status> 0x80 = muted          what the soundbar says its own volume/mute is

Requirements these encode (from the bug report): selecting TV speakers must take the soundbar out of system-audio mode
(its stream stops); selecting the soundbar must put it in; the choice must still be there ~20 s later (the TV re-negotiates
ARC about ten seconds after a change, which once made the launcher undo the choice); and the digital (SPDIF) output to the
other speaker system must stay on in every state.
"""
import os
import re
import subprocess
import sys
import time
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import personal  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
HOST = os.environ.get("TV_HOST") or personal.load("tv")["host"]
TV, BAR = "tv_speakers", "audio_system"
PY = os.path.join(ROOT, "tools", "venv", "Scripts", "python.exe")
if not os.path.exists(PY):
    PY = os.path.join(ROOT, "tools", "venv", "bin", "python")
SETTLE = float(os.environ.get("SPEAKER_SETTLE", "8"))      # seconds allowed for the TV to finish a change
FLAP = float(os.environ.get("SPEAKER_FLAP_WAIT", "20"))    # covers the ARC re-negotiation ~10 s after a change


def sh(cmd):
    r = subprocess.run([PY, "-I", os.path.join(ROOT, "tools", "tv.py"), cmd], capture_output=True, text=True,
                       env={**os.environ, "TV_HOST": HOST}, errors="replace", timeout=90)
    return r.stdout


class State:
    """One reading of everything that matters, taken in a single round trip."""

    def __init__(self, refresh=False):
        if refresh:
            # Home's launcher reads the output again when it resumes, which writes the current value to the log.
            sh("input keyevent HOME")
            time.sleep(1.8)
        # Sony's setting is only in the log: the newest of the launcher's read-back, the MTK config write (0 = TV, 1 = soundbar)
        # and the line Sony's BraviaSync logs when the Speakers dialog changes it.
        out = sh("logcat -d -v time | grep -E 'AudioOutputService.*getSpeakers\\(\\) = |g_audio__aud_speaker, value=|Speaker setting change to' | tail -1; "
                 "echo ==; dumpsys hdmi_control | grep -m1 mSystemAudioActivated; echo ==; "
                 "dumpsys media.audio_flinger | grep -m1 'Output device'")
        parts = out.split("==")
        newest = parts[0]
        if "tv_speakers" in newest or re.search(r"value=0\b", newest):
            self.setting = TV
        elif "audio_system" in newest or re.search(r"value=1\b", newest):
            self.setting = BAR
        else:
            self.setting = None
        self.system_audio = "true" in parts[1] if len(parts) > 1 else None
        mask = parts[2] if len(parts) > 2 else ""
        self.speaker = "SPEAKER" in mask
        self.spdif = "SPDIF" in mask
        self.arc = "HDMI_ARC" in mask

    def __repr__(self):
        return (f"setting={self.setting} soundbar_system_audio={self.system_audio} "
                f"outputs[speaker={self.speaker} spdif={self.spdif} arc={self.arc}]")


def now_mark():
    return sh("date +'%m-%d %H:%M:%S'").strip()


def cec_since(mark):
    """CEC lines the TV logged after `mark` that concern system-audio mode and the soundbar's own level."""
    out = sh("logcat -d -v time | grep -E 'HdmiCecController.*<(System Audio Mode Request|Set System Audio Mode|Report Audio Status)>'")
    return [ln.strip() for ln in out.splitlines() if ln[:18] > mark]


def press_pill():
    """What a person does: Home, Up to the speaker pill, OK. Returns the time of the press."""
    sh("input keyevent HOME")
    time.sleep(2.5)
    sh("input keyevent DPAD_UP")
    time.sleep(0.8)
    mark = now_mark()
    sh("input keyevent DPAD_CENTER")
    return mark


def wait_for(predicate, seconds):
    """Polls State until predicate(state) holds; returns the last state either way."""
    deadline = time.time() + seconds
    state = State()
    while not predicate(state) and time.time() < deadline:
        time.sleep(1.0)
        state = State()
    return state


def consistent(target):
    """The TV agrees with itself: Sony's setting is `target` and the soundbar is in system-audio mode only for the soundbar."""
    return lambda s: s.setting == target and s.system_audio == (target == BAR)


def go(target):
    """Makes `target` the output, pressing the pill only if needed."""
    state = State(refresh=True)
    if consistent(target)(state):
        return state
    press_pill()
    return wait_for(consistent(target), SETTLE + 4)


class SpeakerSelection(unittest.TestCase):
    original = None

    @classmethod
    def setUpClass(cls):
        first = State(refresh=True)
        if first.setting not in (TV, BAR):
            raise unittest.SkipTest(f"cannot read the speaker setting from the TV at {HOST} ({first})")
        cls.original = first.setting
        # A known start: soundbar selected, in system-audio mode, settled.
        s = go(BAR)
        if not consistent(BAR)(s):
            raise unittest.SkipTest(f"could not start from a consistent Soundbar state: {s}. Is the soundbar on and in system-audio mode?")
        time.sleep(FLAP)   # let any ARC re-negotiation from earlier changes finish before measuring

    @classmethod
    def tearDownClass(cls):
        if cls.original in (TV, BAR):
            go(cls.original)

    # ------------------------------------------------------------------------------------------ the switches

    def test_tv_to_soundbar_starts_the_soundbar(self):
        s = go(TV)
        self.assertTrue(consistent(TV)(s), f"could not get to TV speakers first: {s}")
        mark = press_pill()
        s = wait_for(consistent(BAR), SETTLE)
        events = cec_since(mark)
        print(f"\n  TV -> Soundbar: {s}\n    " + "\n    ".join(events))
        self.assertEqual(s.setting, BAR)
        self.assertTrue(s.system_audio, "the soundbar is not in system-audio mode: it is not receiving the TV's sound")
        self.assertTrue(any("System Audio Mode Request" in e and "[S]" in e for e in events), "the TV never asked the soundbar to take the sound")
        self.assertTrue(s.spdif, "the digital (SPDIF) output must stay on")

    def test_soundbar_to_tv_stops_the_soundbar(self):
        """The reported bug: choosing TV speakers left the soundbar playing."""
        s = go(BAR)
        self.assertTrue(consistent(BAR)(s), f"could not get to the Soundbar first: {s}")
        mark = press_pill()
        s = wait_for(consistent(TV), SETTLE)
        events = cec_since(mark)
        print(f"\n  Soundbar -> TV: {s}\n    " + "\n    ".join(events))
        self.assertEqual(s.setting, TV)
        self.assertFalse(s.system_audio, "BUG: the soundbar is still in system-audio mode, so it keeps playing the TV's sound")
        requests = [e for e in events if "[S]" in e and "System Audio Mode Request" in e]
        self.assertTrue(requests, "the TV never asked the soundbar to leave system-audio mode")
        replies = [e for e in events if "[R]" in e and "Set System Audio Mode" in e]
        self.assertTrue(replies and replies[-1].rstrip().endswith(":00"), f"the soundbar did not confirm 'off': {replies}")
        self.assertTrue(s.speaker, "the TV speakers must be in the output")
        self.assertTrue(s.spdif, "the digital (SPDIF) output must stay on")
        status = [e for e in events if "Report Audio Status" in e]
        if status:
            level = int(status[-1].split(":")[-1], 16)
            print(f"    soundbar reports muted={bool(level & 0x80)} volume={level & 0x7F}")

    def test_tv_choice_is_still_there_after_the_arc_renegotiation(self):
        """About ten seconds after a change the TV drops and re-adds ARC; the launcher used to answer by re-selecting the soundbar."""
        go(BAR)
        press_pill()
        s = wait_for(consistent(TV), SETTLE)
        self.assertTrue(consistent(TV)(s), f"the switch itself failed: {s}")
        time.sleep(FLAP)
        later = State()
        print(f"\n  {FLAP:.0f} s after choosing TV speakers: {later}")
        self.assertEqual(later.setting, TV, "the launcher put the soundbar back after the ARC flap")
        self.assertFalse(later.system_audio, "the soundbar went back into system-audio mode on its own")

    def test_soundbar_choice_is_still_there_after_the_arc_renegotiation(self):
        go(TV)
        press_pill()
        s = wait_for(consistent(BAR), SETTLE)
        self.assertTrue(consistent(BAR)(s), f"the switch itself failed: {s}")
        time.sleep(FLAP)
        later = State()
        print(f"\n  {FLAP:.0f} s after choosing the Soundbar: {later}")
        self.assertEqual(later.setting, BAR)
        self.assertTrue(later.system_audio)

    def test_three_round_trips_stay_consistent(self):
        """Mutual exclusion: after every press exactly one of 'soundbar in system-audio mode' / 'TV speakers selected' holds."""
        go(BAR)
        for i in range(3):
            for target in (TV, BAR):
                press_pill()
                s = wait_for(consistent(target), SETTLE + 2)
                print(f"\n  round {i + 1} -> {target}: {s}")
                self.assertTrue(consistent(target)(s), f"round {i + 1}: not consistent after choosing {target}: {s}")
                self.assertTrue(s.spdif, "the digital (SPDIF) output must stay on")
                time.sleep(2)

    def test_idle_sends_no_system_audio_requests(self):
        """A settled state is left alone: nothing re-requests system-audio mode while nobody presses anything."""
        s = go(TV)
        self.assertTrue(consistent(TV)(s), f"could not get to TV speakers first: {s}")
        time.sleep(FLAP)   # the ARC re-negotiation after the change is over
        mark = now_mark()
        time.sleep(15)
        quiet = [e for e in cec_since(mark) if "[S]" in e and "System Audio Mode Request" in e]
        self.assertEqual(quiet, [], f"requests sent with nobody pressing anything: {quiet}")
        self.assertTrue(consistent(TV)(State()))


if __name__ == "__main__":
    unittest.main(verbosity=2)
