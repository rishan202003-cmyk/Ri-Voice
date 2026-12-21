# Ri Voice — Floating Bengali Voice Operator

An offline-first Android floating assistant (`Kotlin` + `Jetpack Compose` + `AccessibilityService`) that sits over other apps as a draggable robot buddy bubble. Tap to listen for Bengali speech, run system/app actions via Accessibility, or copy/paste recognized Bengali text with one tap.

## Highlights

- **Draggable Floating Robot Bubble (`FloatingAssistantService`)**: Custom vector mascot (`ic_robot_buddy.xml`) with `IDLE`, `LISTENING` (pulsing cyan ring), `PROCESSING` (gold ring), and `DONE` (emerald ring) states. Saves last `(x, y)` coordinates in `SharedPreferences`.
- **Compact Transcript Card**: Long-press the bubble (or tap **Card**) to edit recognized Bengali text, **Copy** (`কপি হয়েছে`), **Run Command** (`চালান`), **Paste into Box** (`বক্সে দিন`), or **Hide** (`লুকান`).
- **Offline Bengali STT Architecture (`stt/`)**:
  - `AudioRecorderHelper`: 16 kHz mono PCM capture with silence detection and clean `AudioRecord` release.
  - `SpeechEngine`: Pluggable interface with zero paid cloud API keys.
  - `SherpaOnnxEngine`: Inspects a configurable local model folder for `tokens.txt` + `encoder*.onnx`/`decoder*.onnx`/`joiner*.onnx` (or `model*.onnx`). Reports honest diagnostics when files or the `sherpa-onnx` AAR are not yet present.
- **Bengali Command Parser (`parser/BengaliCommandParser.kt`)**: Supports `OpenApp`, `ClickTarget`, `Scroll` (`UP`/`DOWN`), `GlobalAction` (`BACK`/`HOME`), and `DictateCopy` (default or `লিখো ...`).
- **App Alias Registry (`registry/AppAliasRegistry.kt`)**: Pre-seeded Bengali & English aliases (WhatsApp, YouTube, Chrome, Camera, Settings, Files, etc.), dynamic launcher app discovery, and custom user-editable aliases.
- **Dark Dashboard (`MainActivity`)**: Permission matrix, Bengali Command Simulator, model folder inspector, alias editor, and local action/transcript log viewer.

## Building the Debug APK

Push to `main`/`master` or trigger **Build Debug APK** from the GitHub Actions tab. The workflow (`.github/workflows/build.yml`) runs `./gradlew assembleDebug` with JDK 17 and uploads `app-debug.apk` as an artifact.

## Post-Install Setup on Phone

1. **Install the APK**: Download `ri-voice-debug-apk` from GitHub Actions, unzip it, and install `app-debug.apk`.
2. **Grant Display over other apps (Overlay)**: Open **Ri Voice** → tap **Allow** on *Floating Overlay* and enable the toggle.
3. **Grant Microphone & Notifications**: Tap **Grant** on *Microphone* (required for 16 kHz capture and the microphone foreground service) and *Notifications* (keeps the bubble alive).
4. **Enable Accessibility Service** *(Android 13+ Restricted Settings note)*:
   - On Android 13 or newer, sideloaded APKs often show *Ri Voice Operator* greyed out in Accessibility.
   - Fix: Open **Settings → Apps → Ri Voice → ⋮ (top-right menu) → Allow restricted settings**, confirm your lock screen, then return to **Settings → Accessibility → Ri Voice Operator** and turn it **On**.
5. **Disable Battery Optimization**: Tap **Open** on *Battery Unrestricted*, find **Ri Voice**, and set it to **Unrestricted / Don't optimize** so the OS does not kill the floating bubble.

## Placing Offline Bengali STT Model Files

Large ML binaries are intentionally excluded from git. To enable offline Bengali transcription:

1. Download a Sherpa-ONNX offline Bengali model (containing `tokens.txt` and `encoder*.onnx` / `decoder*.onnx` / `joiner*.onnx` or `model*.onnx`).
2. Copy the files into either:
   - **App Files folder (default):** `/sdcard/Android/data/com.aistudio.rivoiceoperator.bqnkzm/files/models/bn-sherpa/`
   - **Downloads folder (easier on Android 11+):** `/sdcard/Download/ri-voice-model/` (tap **Downloads** inside the **Offline Bengali STT Model** card).
3. Drop the matching `sherpa-onnx` Android AAR into `app/libs/` and wire `OfflineRecognizer` decoding inside `SherpaOnnxEngine.transcribePcm(...)`, then rebuild.
4. Tap the refresh icon in **Offline Bengali STT Model** to verify readiness.
