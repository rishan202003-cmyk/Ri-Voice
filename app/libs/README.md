# Native engine (`app/libs/`)

Do not commit the AAR here. Run the fetch script from the repository root:

```bash
./scripts/fetch-sherpa-assets.sh
```

It downloads the official `sherpa-onnx-2.0.4.aar`, verifies its SHA-256, checks the
ARM JNI libraries, and places it at `app/libs/sherpa-onnx-2.0.4.aar`. The same script
also installs the bundled Bengali model under `app/src/main/assets/models/bn-sherpa/`.

GitHub Actions runs this script automatically before every build, and the Gradle
`verifyBundledSherpaAssets` task fails the build if the AAR or model files are missing
or look like placeholders.
