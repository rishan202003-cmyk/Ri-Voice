# Ri Voice — Offline Bengali Voice Operator

An offline-first Android floating assistant (`Kotlin` + `Jetpack Compose` + `AccessibilityService`) that sits over other apps as a draggable robot bubble. Tap to listen for Bengali speech, run system/app actions via Accessibility, or copy/paste recognized Bengali text with one tap.

The app **ships with a real Bengali speech recognition model inside the APK**, so after installing the APK you can speak Bengali immediately — no model download, no `/sdcard/Download/ri-voice-model`, no account and no internet required.

## Highlights

- **Bundled 100% offline Bengali STT**:
  - Official model: `sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09` (streaming Zipformer transducer, Bengali `bn-BD` / `bn-IN`).
  - Official native engine: `sherpa-onnx` **v2.0.4** Android AAR (`OnlineRecognizer`, JNI libraries for `arm64-v8a` + `armeabi-v7a`).
  - First launch extracts the model from APK assets to internal app storage (`filesDir/models/bn-sherpa`) and verifies exact byte sizes + SHA-256 hashes. No external storage permission is needed.
  - Default engine is **Sherpa-ONNX (100% Offline)**. Android/Google speech is an explicit opt-in fallback switch in the dashboard and is never triggered silently by the offline engine.
- **Model status & diagnostics card**:
  - **Bundled / Extracted / Ready** status pills.
  - **Re-extract / Verify Model** button that re-copies the model from APK assets and recomputes SHA-256.
  - Exact loaded paths for `tokens.txt`, `encoder.onnx`, `decoder.onnx`, `joiner.onnx`, extraction folder, architecture and native backend.
- **Draggable Floating Robot Bubble (`FloatingAssistantService`)**: Custom vector mascot (`ic_robot_buddy.xml`) with `IDLE`, `LISTENING`, `PROCESSING`, and `DONE` states. Saves last `(x, y)` position.
- **Compact Transcript Card**: Long-press the bubble (or tap **Card**) to edit recognized Bengali text, **Copy** (`কপি হয়েছে`), **Run Command** (`চালান`), **Paste into Box** (`বক্সে দিন`), or **Hide** (`লুকান`).
- **Audio & Commands**:
  - `AudioRecorderHelper`: 16 kHz mono PCM capture with silence detection and clean `AudioRecord` release.
  - `BengaliCommandParser`: `OpenApp`, `ClickTarget`, `Scroll` (`UP`/`DOWN`), `GlobalAction` (`BACK`/`HOME`), and `DictateCopy` (default or `লিখো ...`).
  - `AppAliasRegistry`: Pre-seeded Bengali & English aliases (WhatsApp, YouTube, Chrome, Camera, Settings, Files, etc.), dynamic launcher app discovery, and custom user-editable aliases.
- **Dark Dashboard (`MainActivity`)**: Permission matrix, Bengali Command Simulator, bundled-model diagnostics, alias editor, and local action/transcript log viewer.

## Building the APK

Large binaries are **not committed to git**. A pinned fetch script downloads and verifies them, and the Gradle build **fails loudly** if the real model files or AAR are missing or look like placeholders.

### GitHub Actions (recommended)

Push to `main`/`master` or run **Build Debug APK** from the Actions tab. The workflow (`.github/workflows/build.yml`):

1. Runs `./scripts/fetch-sherpa-assets.sh` to download the native AAR and Bengali model with pinned SHA-256 checks.
2. Logs the real files on disk (`tokens.txt`, `encoder.onnx`, `decoder.onnx`, `joiner.onnx`, AAR JNI contents).
3. Runs unit tests and `./gradlew assembleDebug`.
4. Verifies the built APK actually contains the **90,994,145-byte `encoder.onnx`**, `tokens.txt`, `model.json`, and ARM JNI libraries (and no x86 slices).
5. Uploads `ri-voice-debug-apk` and updates the `latest-debug` GitHub Release.

### Local build

Requirements: JDK 17, Android SDK (platform 37), `curl`, `unzip`, `tar`/`bzip2`, `sha256sum`.

```bash
# 1. Download + verify the real AAR and Bengali model into app/libs and app/src/main/assets
./scripts/fetch-sherpa-assets.sh

# 2. Create the debug keystore referenced by app/build.gradle.kts if it does not exist
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -v -keystore debug.keystore -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi

# 3. Build (preBuild runs :app:verifyBundledSherpaAssets first)
./gradlew testDebugUnitTest assembleDebug

# 4. Confirm the APK contents
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -E 'assets/models/bn-sherpa|lib/(arm64-v8a|armeabi-v7a)'
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

### Pinned assets

| Asset | Source | SHA-256 |
| --- | --- | --- |
| `sherpa-onnx-2.0.4.aar` (56 MB) | `https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar` | `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc` |
| Bengali model archive (84 MB) | `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09.tar.bz2` | `1bc89d81ee33ba7ddef8454736aeeb55e3cc1593274272485c6da342202b4b18` |

Bundled model files (verified by `scripts/fetch-sherpa-assets.sh`, `BundledModelExtractor` at runtime, and `verifyBundledSherpaAssets` at build time):

| File | Bytes | SHA-256 |
| --- | ---: | --- |
| `tokens.txt` | 6,252 | `6f3a4d64d7da07e7dd7f3fd679e07607be3ec149d1b807726dbb8bbcc80a9fe1` |
| `encoder.onnx` | 90,994,145 | `779f2412d6fa56f76be9fe71349cdf3edd10434ae9b1fc5e49834fb904320516` |
| `decoder.onnx` | 2,093,080 | `fc03e8ca154593b95748198a56de115d4e6048d97c41692f93dfefb05f3693b4` |
| `joiner.onnx` | 1,026,462 | `1df7319f4f9c36d7130cacaf629e1d52e904070e7a14bca9d4f209edeb162da6` |
| `bpe.model` | 8,485 | `c0581bb51956c647018fc6c0d6b625e203ca7b6460ea054d76582dc8aee0c8ad` |

`model.json` tells `SherpaOnnxEngine` to decode this model with `OnlineRecognizer` (streaming) in 100 ms chunks.

## APK size & memory trade-offs

- **APK size**: the uncompressed Bengali model is ~95 MB and the ARM native engine adds ~35 MB, so the debug APK is roughly **120–140 MB** depending on asset compression. This is the cost of working fully offline with no first-run download.
- **ABIs**: only `arm64-v8a` (virtually all 4–8 GB phones) and `armeabi-v7a` (older 32-bit phones) are packaged. `x86`/`x86_64` emulator slices are removed. Unused `libsherpa-onnx-c-api.so` / `libsherpa-onnx-cxx-api.so` wrappers are excluded, keeping only `libsherpa-onnx-jni.so` + `libonnxruntime.so`.
- **Installed storage**: ~95 MB for the extracted model in internal app storage plus the APK. Native libraries are stored uncompressed in the APK and loaded directly (no second extracted copy). The model folder is excluded from Android cloud backup and device transfer.
- **RAM / low-end safety**:
  - `OnlineRecognizer` is created lazily only when Sherpa is actually used, with `numThreads = 2` and a single stream per utterance; streams and the recognizer are released synchronously.
  - Recording is capped at **10 seconds** (~320 KB of 16-bit PCM) and decoded in 100 ms chunks, so memory stays bounded on 6 GB (and lower) devices.
  - Only one recognition runs at a time (`VoiceCaptureController` guard); extraction and decoding run on `Dispatchers.IO`, keeping the UI thread free.
  - The engine reports `INIT_ERROR`/`MISSING_*` honestly instead of crashing or faking a transcript when the model or native library is unavailable.

## Post-Install Setup on Phone

1. **Install the APK**: Download `ri-voice-debug-apk` from GitHub Actions (or `latest-debug` Release), unzip it, and install `app-debug.apk`. The first launch extracts the Bengali model from APK assets (a few seconds, once).
2. **Wait for "Bundled · Extracted · Ready"**: Open **Ri Voice** → the *Offline Bengali STT · Bundled Sherpa-ONNX* card shows the status pills and exact paths. If anything looks wrong, tap **Re-extract / Verify Model**.
3. **Grant Display over other apps (Overlay)**: Tap **Allow** on *Floating Overlay* and enable the toggle.
4. **Grant Microphone & Notifications**: Tap **Grant** on *Microphone* (16 kHz capture + microphone foreground service) and *Notifications* (keeps the bubble alive).
5. **Enable Accessibility Service** *(Android 13+ Restricted Settings note)*:
   - Sideloaded APKs often show *Ri Voice Operator* greyed out in Accessibility.
   - Fix: **Settings → Apps → Ri Voice → ⋮ → Allow restricted settings**, confirm your lock screen, then return to **Settings → Accessibility → Ri Voice Operator** and turn it **On**.
6. **Disable Battery Optimization**: Tap **Open** on *Battery Unrestricted*, find **Ri Voice**, and set it to **Unrestricted / Don't optimize**.
7. **Speak**: Tap **বাংলায় বলুন** (or bubble → mic). No internet is required. Android/Google speech is only used if you explicitly enable the optional fallback switch.

## Troubleshooting

- **"Bundled বাংলা মডেল প্রস্তুত নয়" or `AWAITING_SHERPA_AAR`**: The APK was built without running `./scripts/fetch-sherpa-assets.sh` (build should already fail in that case). Re-run the script and rebuild.
- **No text recognized**: speak clearly within ~10 seconds; check the diagnostics card lists all four model files and a streaming architecture.
- **Overlay or microphone stops**: allow notifications, disable battery optimization, and keep the Ri Voice foreground notification visible.
