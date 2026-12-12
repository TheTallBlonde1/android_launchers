# Speaker selection (Sony BRAVIA): TV speakers / Soundbar

## The bug

Choosing **TV speakers** from the Home pill or the remote button turned the TV speakers on but left the soundbar playing.

## Root cause (measured on the BRAVIA, Android 9, soundbar HT-SF150 on HDMI-ARC)

The soundbar plays the TV's sound while HDMI-CEC **system-audio mode** is on (`dumpsys hdmi_control`:
`mSystemAudioActivated`). To stop it, the TV must send it `<System Audio Mode Request>` without a physical address.

* Sony's **Speakers dialog** writes the choice to Sony's settings provider (`audio.speakers`). Two services listen:
  `AudioOutputService` (sets the TV side: MTK config `g_audio__aud_speaker`, the audio patch) and
  **`BraviaSyncService.CecAudioController`** (sends the CEC request to the soundbar).
* The launcher called `IAudioOutputService.setSpeakers` directly. That does only the TV side, so the soundbar stayed in
  system-audio mode (`mSystemAudioActivated: true`, no CEC request in the log).
* Sony's audio patch always includes SPEAKER + SPDIF + HDMI_ARC (`SPK = true`, `SPDIF/ARC = true` in every state); the
  selection only works through the MTK speaker config and the CEC handover.

A second bug made it worse. About ten seconds after any speaker change the TV drops and re-adds ARC for ~80 ms. The
launcher's "soundbar came back, so select it" rule treated that as the bar returning and re-selected the soundbar,
sometimes leaving Sony's setting on Soundbar while the soundbar was not in system-audio mode (silence).

## What was tried, and why it is not enough

| Route available to a normal app | Result |
|---|---|
| `IAudioOutputService.setSpeakers` (the old way) | TV side only; soundbar keeps playing |
| `Settings.Global hdmi_system_audio_control_enabled = 0` | Changes a flag; no CEC request is sent |
| `content://com.sony.dtv.settingsprovider` write | Needs `WRITE_SETTINGS`, protection level `signature` |
| BraviaSyncService messages | Config items for HDMI-control only; nothing for speakers |
| Other Sony packages (`HomeTheatreControl`, `tvsettingsbroadcast`) | Nothing exported for this |
| Toggling `hdmi_control_enabled` off/on | Would reset every CEC device each press; not shipped |

The only thing that makes the TV hand the soundbar over is Sony's Speakers dialog, so the launcher drives it.

## The fix

1. **`SpeakerPicker`**: a press opens Sony's `SpeakerDialogActivity` and taps the wanted row with an accessibility
   gesture (`canPerformGestures`, no window content is read), then waits until the TV reports the new value. The dialog closes
   itself. Without the gesture helper it falls back to the old direct call.
2. **`SpeakerPlan`**: nothing is sent when the TV is already on the wanted output.
3. **`SoundbarWatch`**: an ARC change must hold 3 s before it counts, and the soundbar is re-selected only when the
   launcher itself moved the sound away because the bar vanished. A person's choice is never undone.

Applies to the Home pill and to the remote's Guide button (both go through `SpeakerOutput.switchTo`). The
`launcher-mitv` module keeps a narrower accessibility config (no gestures): the stick has no speaker button.

## Tests

* JVM (`launcher-core`): `SpeakerPlanTest`, `SoundbarWatchTest`: the truth table and the flap cases.
* On the TV: `python tests/device/test_speaker.py -v` (about 7 minutes; changes the sound, restores it). Measures Sony's
  setting, `mSystemAudioActivated`, the CEC request and the soundbar's reply, the soundbar's own mute/volume report, the
  audio-flinger output mask (SPDIF must stay on), and the state 20 s after each change.
* `python tests/device/speaker_probe.py`: one press, with the events.

## Not covered

* **Soundbar off** (power-on on selection, and the "TV silent when the bar is off" handling) needs the soundbar in
  standby and is not automated. The pill still refuses to select a soundbar that is not there.
* The remote button path is the same code as the pill but is not part of the automated set (it needs the real remote).
* The tests measure routing and the soundbar's reported state, not sound pressure: there is no microphone.
