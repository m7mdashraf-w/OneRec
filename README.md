# OneRec

A screen recorder for Samsung phones that do not ship Samsung's own.

Some Galaxy models leave the firmware's screen recorder switched off, and there is no tile to add and nothing on Galaxy Store to install. OneRec fills that gap with the same three things Samsung's recorder gives you: a **Quick Settings tile**, a **small floating panel while recording**, and **stop, pause/resume and a microphone switch** that work during the recording.

![Recording, with the floating panel](screenshots/recording.png)

The panel sits over whatever you are recording. Microphone on, ready to pause, stop at the bottom:

| Paused | Microphone off |
| --- | --- |
| ![Paused](screenshots/paused.png) | ![Microphone off](screenshots/mic-off.png) |

## What it does

- **Starts from the panel.** OneRec registers a Quick Settings tile, so recording starts from the same place as every other toggle.
- **A small vertical floating panel.** Three icon buttons, no words, stacked top to bottom: microphone on/off, pause/resume, stop and save. Each state is carried by the icon itself: a mic and a slashed mic, bars for pause and a triangle for resume, so it reads without relying on colour. Drag it by the handle above the buttons and it stays where you put it, remembered for the next recording.
- **The microphone can be switched during a recording.** That is the part a stock MediaRecorder cannot do: the audio track stays continuous and simply goes silent, so muting and unmuting never breaks the file.
- **Pause and resume during a recording.** The video freezes and the timeline continues where you left it.
- **Saved where the Gallery sees it.** Files land in `Movies/OneRec`, named `OneRec_YYYYMMDD_HHMMSS.mp4`.
- **H.264 video and AAC audio in one MP4**, 1080p at 30 fps, 8 Mbps.

## Requirements

- Android 10 or newer. Built and tested on a Samsung Galaxy A16 (One UI 8).
- No root, and nothing else to install.

## The one honest limitation

Android requires a screen-capture consent prompt from any app that is not part of the firmware, every single time a recording starts. Samsung's own recorder escapes it because it is a privileged system app. OneRec cannot, and neither can anything else installed from a store or an APK. Without root, that prompt is the one extra tap. Everything after it is seamless.

If a Samsung build ever ships a working recorder, use it. This app exists for the models where that is not an option.

## Build

```bash
./build.sh
```

This uses the Android SDK command line tools only: `aapt2`, the Eclipse compiler, `d8`, `zipalign` and `apksigner`. No Gradle, no Android Studio, no network in the build path. It produces `OneRec.apk`.

The signing key lives in `signing/onerec.jks` with the password `onerec`, checked in on purpose so that builds stay updatable by anyone rebuilding this. It is a hobby key: do not use it for anything that matters.

## Install

```bash
adb install -r OneRec.apk
```

Then open OneRec once and:

1. Allow **Display over other apps**, which the floating panel needs.
2. Allow the **microphone** if you want sound.
3. Open the Quick Settings panel, tap the pencil (Edit buttons), and drag **OneRec** in.

## How it works

- `RecorderService` runs a `MediaProjection` foreground service with a `VirtualDisplay` feeding a `MediaCodec` H.264 encoder, plus an `AudioRecord` microphone feeding an AAC encoder. Both are muxed into one MP4 with `MediaMuxer`.
- Pause is implemented by dropping samples while paused and subtracting the paused interval from the presentation timestamps, so the file has no gap and no frozen tail.
- The microphone switch feeds digital silence into the AAC encoder instead of stopping the microphone, which is what keeps the audio track continuous.
- `RecorderTile` is the Quick Settings tile, `ConsentActivity` is the invisible activity that asks for capture consent, and `OverlayPanel` is the floating panel.

## Credits

The idea, the taste and the testing are mine. The code came from working with AI, and every build in this repository was run on a real Galaxy A16 before it was published.
