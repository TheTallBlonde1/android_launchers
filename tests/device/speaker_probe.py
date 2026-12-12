#!/usr/bin/env python
r"""Probe for the BRAVIA speaker toggle: press the Home pill and report what the TV did, event by event.

    python tests/device/speaker_probe.py            one toggle from the current state, then back
    python tests/device/speaker_probe.py --to tv   make sure the output ends on TV speakers (or: soundbar)

Read-only apart from the pill press. Needs the tools venv (tools\venv) and TV_HOST (default: "host" in .personal_info/tv-settings.json).
Facts it reads, all from the TV itself:
  * Sony's setting      logcat  "AudioOutputService: getSpeakers() = ..."
  * HDMI-CEC            dumpsys hdmi_control: mSystemAudioActivated (soundbar is in system-audio mode = it plays the TV's sound)
  * output mask         dumpsys media.audio_flinger "Output device" (SPEAKER / HDMI_ARC / SPDIF)
  * CEC traffic         logcat HdmiCecController lines after the press
"""
import os
import re
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import personal  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
HOST = os.environ.get("TV_HOST") or personal.load("tv")["host"]


def sh(cmd):
    return subprocess.run(
        [os.path.join(ROOT, "tools", "venv", "Scripts", "python.exe"), "-I", os.path.join(ROOT, "tools", "tv.py"), cmd],
        capture_output=True, text=True, env={**os.environ, "TV_HOST": HOST}, errors="replace").stdout


def state():
    out = sh("logcat -d -t 4000 | grep 'AudioOutputService: getSpeakers()' | tail -1")
    spk = (re.search(r"(tv_speakers|audio_system)", out) or [None, None])[1]
    sam = "true" in sh("dumpsys hdmi_control | grep mSystemAudioActivated")
    mask = sh("dumpsys media.audio_flinger | grep -m1 'Output device'")
    return spk, sam, ("HDMI_ARC" in mask, "SPDIF" in mask, "SPEAKER" in mask)


def events(since_epoch_marker):
    out = sh("logcat -d -v time | grep -E 'HdmiCecController.*(System Audio|Give Audio|Report Audio)|setSpeakers\\(|I/Soundbar|MtkTvConfig.*aud_speaker'")
    return [ln for ln in out.splitlines() if ln[:18] > since_epoch_marker]


def press_pill():
    sh("input keyevent HOME")
    time.sleep(2.5)
    sh("input keyevent DPAD_UP")
    time.sleep(0.8)
    mark = sh("date +'%m-%d %H:%M:%S'").strip()
    sh("input keyevent DPAD_CENTER")
    return mark


def main():
    print("before:", state())
    mark = press_pill()
    time.sleep(float(os.environ.get("WAIT", "7")))   # the launcher's ARC workaround can re-select ~10 s after a change
    print("after :", state())
    for ln in events(mark):
        print("   ", ln[:170])


if __name__ == "__main__":
    main()
