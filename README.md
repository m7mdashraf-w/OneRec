# OneRec

A screen recorder for Samsung phones that do not ship Samsung's own.

Some Galaxy models leave the firmware's screen recorder switched off. There is no tile to add, nothing on Galaxy Store to install, and no root-free way to switch the firmware one on. OneRec fills that gap with the same three things Samsung's recorder gives you: a **Quick Settings tile**, a **small floating panel while recording**, and **stop, pause/resume and a microphone switch** that work during the recording. It adds one thing Samsung's does not: **a pen you can draw on the screen with while it records**.

The panel is vertical and sits over whatever you are recording: drag handle, microphone, pen, pause, stop and save. Icons only, and each state reads from the icon itself rather than from colour.

![A frame from an actual recording, with two strokes drawn on the screen](screenshots/drawing.png)

That is a frame taken from the MP4 itself, not a screenshot: what you draw with the pen is on the screen, so it is in the video.

| Paused | Microphone off | Pen colour and thickness |
| --- | --- | --- |
| ![Paused](screenshots/paused.png) | ![Microphone off](screenshots/mic-off.png) | ![Pen options](screenshots/pen-options.png) |

The panel alone, all four buttons: ![The panel](screenshots/panel.png)

## What it does

- **Starts from the panel.** OneRec registers a Quick Settings tile, so recording starts from the same place as every other toggle.
- **A vertical floating panel with four icon buttons.** Top to bottom: microphone on/off, pen, pause/resume, stop and save. Bars mean pause, a triangle means resume, a mic means on, a slashed mic means off, a pen with three red dots means drawing is on. No words anywhere.
- **It can be dragged anywhere.** Grab the handle above the buttons and drop the panel where you want it; it does not fight the recording, and it comes back in the same place next time.
- **Draw on the screen while recording.** Tap the pen and a transparent layer starts taking your finger: write or draw anywhere, over the app you are recording. Tap the pen again and everything drawn is erased and touches go back to the app underneath. Long-press the pen for colour and thickness. What you draw is on the screen, so it is in the video.
- **A chooser that shows what you are picking.** Six colours and four thicknesses, each with a thick white ring around the current choice, thicknesses drawn as real strokes at that width, and a live preview of the line in the selected colour and width. Choices are remembered.
- **The microphone can be switched during a recording.** That is the part a stock MediaRecorder cannot do: the audio track stays continuous and goes digitally silent, so muting and unmuting never breaks the file.
- **Pause and resume during a recording.** The paused stretch is left out of the file rather than frozen into it.
- **Saved where the Gallery sees it.** Files land in `Movies/OneRec`, named `OneRec_YYYYMMDD_HHMMSS.mp4`.
- **H.264 video and AAC audio in one MP4**, 1080p at 30 fps.

## Requirements

- Android 10 or newer. Built and tested on a Samsung Galaxy A16, One UI 8.
- No root, and nothing else to install.

## The two honest limitations

1. **Android asks for screen-capture permission every single time a recording starts**, for any app that is not part of the firmware. Samsung's own recorder is exempt because it is a privileged system app. OneRec cannot be, and neither can anything else installed from a store or an APK. Without root, that prompt is the one extra tap: pick "Share entire screen" in the dialog and confirm. Everything after it is seamless.
2. **The tile has to be dragged into place once.** Open the Quick Settings panel, tap the pencil (Edit buttons), find OneRec and drag it where you want it. Android does not let an app put its own tile into your panel without that.

If a Samsung build ever ships a working recorder, use it. This app exists for the models where that is not an option.

## Build

You need a JDK (11 or newer), the Android SDK build-tools and one platform `android.jar`. No Gradle, no Android Studio, no network in the build path.

```bash
export ANDROID_SDK=/path/to/sdk     # must contain build-tools 36 (as android-16/) and android-36/android.jar
./build.sh
```

`build.sh` runs `aapt2` for the resources, the Eclipse compiler (`ecj`) for the Java, `d8` for the dex, `zipalign`, and `apksigner` with `signing/onerec.jks` (password `onerec`). The key is checked in on purpose so anyone rebuilding keeps a signature that can update the installed app. It is a hobby key: do not use it for anything that matters. The output is `OneRec.apk`.

The compiler is `ecj` rather than `javac` because it needs nothing beyond a JRE, so the whole build works with the JDK's runtime alone.

## Install

```bash
adb install -r OneRec.apk
```

Then open OneRec once and:

1. Allow **Display over other apps**, which the panel and the pen need.
2. Allow the **microphone** if you want sound.
3. Open the Quick Settings panel, tap the pencil (Edit buttons) and drag **OneRec** in.

The app screen has a "Pen colour and thickness" button, so the pen can be set up outside a recording too.

## How it works

- `RecorderService` runs a `MediaProjection` foreground service with a `VirtualDisplay` feeding a `MediaCodec` H.264 encoder, plus an `AudioRecord` microphone feeding an AAC encoder. Both are muxed into one MP4 with `MediaMuxer`.
- Pause drops samples while paused and subtracts the paused interval from the presentation timestamps, so the file has no gap and no frozen tail.
- The microphone switch feeds digital silence into the AAC encoder instead of stopping the microphone, which is what keeps the audio track continuous. The muted stretch measures as -120 dB in the output file.
- `OverlayPanel` is the floating panel; its drag handle and its buttons have separate touch handling, so dragging never fires a button. Its position is stored and restored.
- `PenOverlay` is the drawing layer: a full-screen overlay that ignores touches until the pen is on, then takes them and draws one smoothed path per stroke. It is added before the panel window, so the panel stays above it and its buttons keep working while you draw.
- `RecorderTile` is the Quick Settings tile, and `ConsentActivity` is the invisible activity that asks for the capture permission.

## Credits

The idea, the taste and the testing are mine. The code came from working with AI, and every build in this repository was run on a real Galaxy A16 before it was published.
