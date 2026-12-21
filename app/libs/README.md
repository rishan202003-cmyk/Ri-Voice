# Drop-in Offline Libraries (`app/libs/`)

To enable **100% offline Bengali speech recognition** without Google services or internet:

1. Download the official Android AAR from `k2-fsa/sherpa-onnx` releases (`sherpa-onnx-<version>.aar`).
2. Place it inside this folder (`app/libs/`). `app/build.gradle.kts` automatically picks up all `*.aar` and `*.jar` files here.
3. Download a Bengali offline ONNX model (`tokens.txt` plus `encoder*.onnx`/`decoder*.onnx`/`joiner*.onnx` or `model*.onnx`) and copy it to `/sdcard/Download/ri-voice-model/` on your phone.
4. Rebuild the APK (locally or via GitHub Actions). `SherpaOnnxEngine` automatically detects and loads `OfflineRecognizer` via reflection with zero code changes.
