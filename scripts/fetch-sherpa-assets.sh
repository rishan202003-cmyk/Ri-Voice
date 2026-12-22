#!/usr/bin/env bash
# Downloads and verifies the REAL native engine + Bengali model used by Ri Voice.
# Nothing is committed to git: both local builds and GitHub Actions run this first.
#
#   ./scripts/fetch-sherpa-assets.sh
#
# Outputs:
#   app/libs/sherpa-onnx-2.0.4.aar
#   app/src/main/assets/models/bn-sherpa/{tokens.txt,encoder.onnx,decoder.onnx,joiner.onnx,bpe.model,README.md,model.json}
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CACHE_DIR="${RI_VOICE_ASSET_CACHE:-${TMPDIR:-/tmp}/ri-voice-sherpa-assets}"
AAR_NAME="sherpa-onnx-2.0.4.aar"
AAR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/${AAR_NAME}"
AAR_SHA256="1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"
AAR_MIN_BYTES=50000000

MODEL_ID="sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09"
MODEL_ARCHIVE="${MODEL_ID}.tar.bz2"
MODEL_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/${MODEL_ARCHIVE}"
MODEL_ARCHIVE_SHA256="1bc89d81ee33ba7ddef8454736aeeb55e3cc1593274272485c6da342202b4b18"

MODEL_FILES=(
  "tokens.txt:6252:6f3a4d64d7da07e7dd7f3fd679e07607be3ec149d1b807726dbb8bbcc80a9fe1"
  "encoder.onnx:90994145:779f2412d6fa56f76be9fe71349cdf3edd10434ae9b1fc5e49834fb904320516"
  "decoder.onnx:2093080:fc03e8ca154593b95748198a56de115d4e6048d97c41692f93dfefb05f3693b4"
  "joiner.onnx:1026462:1df7319f4f9c36d7130cacaf629e1d52e904070e7a14bca9d4f209edeb162da6"
  "bpe.model:8485:c0581bb51956c647018fc6c0d6b625e203ca7b6460ea054d76582dc8aee0c8ad"
)
OPTIONAL_DOC_FILES=("README.md")

LIB_DIR="${ROOT}/app/libs"
MODEL_DIR="${ROOT}/app/src/main/assets/models/bn-sherpa"

mkdir -p "${CACHE_DIR}" "${LIB_DIR}" "${MODEL_DIR}"

sha256_of() {
  sha256sum "$1" | awk '{print $1}'
}

fetch_verified() {
  local url="$1"
  local dest="$2"
  local expected_sha="$3"
  local label="$4"

  if [ -f "${dest}" ] && [ "$(sha256_of "${dest}")" = "${expected_sha}" ]; then
    echo "[RiVoice] ${label}: cache hit (${dest})"
    return 0
  fi

  rm -f "${dest}"
  echo "[RiVoice] Downloading ${label}…"
  curl -fL --retry 5 --retry-delay 3 --connect-timeout 30 -o "${dest}" "${url}"
  local actual
  actual="$(sha256_of "${dest}")"
  if [ "${actual}" != "${expected_sha}" ]; then
    echo "[RiVoice] ERROR: ${label} SHA-256 mismatch!" >&2
    echo "  expected: ${expected_sha}" >&2
    echo "  actual:   ${actual}" >&2
    exit 1
  fi
  echo "[RiVoice] ${label}: SHA-256 OK (${actual})"
}

# ---------------------------------------------------------------------------
# 1. Native Sherpa-ONNX AAR (contains arm64-v8a + armeabi-v7a JNI libraries)
# ---------------------------------------------------------------------------
AAR_CACHE="${CACHE_DIR}/${AAR_NAME}"
fetch_verified "${AAR_URL}" "${AAR_CACHE}" "${AAR_SHA256}" "sherpa-onnx AAR"
AAR_BYTES="$(wc -c < "${AAR_CACHE}" | tr -d ' ')"
if [ "${AAR_BYTES}" -lt "${AAR_MIN_BYTES}" ]; then
  echo "[RiVoice] ERROR: AAR is unexpectedly small (${AAR_BYTES} bytes)." >&2
  exit 1
fi

AAR_LISTING="$(unzip -l "${AAR_CACHE}")"
for entry in \
  "classes.jar" \
  "jni/arm64-v8a/libsherpa-onnx-jni.so" \
  "jni/arm64-v8a/libonnxruntime.so" \
  "jni/armeabi-v7a/libsherpa-onnx-jni.so" \
  "jni/armeabi-v7a/libonnxruntime.so"; do
  if ! grep -Fq "${entry}" <<<"${AAR_LISTING}"; then
    echo "[RiVoice] ERROR: AAR does not contain ${entry}" >&2
    exit 1
  fi
done

rm -f "${LIB_DIR}"/*.aar
cp "${AAR_CACHE}" "${LIB_DIR}/${AAR_NAME}"
echo "[RiVoice] Native AAR installed: ${LIB_DIR}/${AAR_NAME} ($(du -h "${LIB_DIR}/${AAR_NAME}" | cut -f1))"

# ---------------------------------------------------------------------------
# 2. Official Bengali streaming Zipformer model
# ---------------------------------------------------------------------------
MODEL_CACHE="${CACHE_DIR}/${MODEL_ARCHIVE}"
fetch_verified "${MODEL_URL}" "${MODEL_CACHE}" "${MODEL_ARCHIVE_SHA256}" "Bengali model archive"

EXTRACT_DIR="${CACHE_DIR}/extracted/${MODEL_ID}"
if [ ! -f "${EXTRACT_DIR}/encoder.onnx" ]; then
  rm -rf "${EXTRACT_DIR}"
  mkdir -p "${EXTRACT_DIR}"
  tar -xjf "${MODEL_CACHE}" -C "${EXTRACT_DIR}" --strip-components=1
fi

# Clean only generated binaries, keeping the tracked .gitkeep.
find "${MODEL_DIR}" -maxdepth 1 -type f ! -name '.gitkeep' -delete

for spec in "${MODEL_FILES[@]}"; do
  IFS=':' read -r name expected_size expected_sha <<<"${spec}"
  src="${EXTRACT_DIR}/${name}"
  if [ ! -f "${src}" ]; then
    echo "[RiVoice] ERROR: model archive is missing ${name}" >&2
    exit 1
  fi
  cp "${src}" "${MODEL_DIR}/${name}"
  actual_size="$(wc -c < "${MODEL_DIR}/${name}" | tr -d ' ')"
  actual_sha="$(sha256_of "${MODEL_DIR}/${name}")"
  if [ "${actual_size}" != "${expected_size}" ] || [ "${actual_sha}" != "${expected_sha}" ]; then
    echo "[RiVoice] ERROR: ${name} failed verification (size=${actual_size}, sha=${actual_sha})" >&2
    exit 1
  fi
  echo "[RiVoice] Bundled asset OK: ${name} (${actual_size} bytes, sha256=${actual_sha:0:12}…)"
done

for doc in "${OPTIONAL_DOC_FILES[@]}"; do
  if [ -f "${EXTRACT_DIR}/${doc}" ]; then
    cp "${EXTRACT_DIR}/${doc}" "${MODEL_DIR}/${doc}"
  fi
done

# Read by SherpaOnnxEngine to select OnlineRecognizer (streaming) instead of OfflineRecognizer.
cat > "${MODEL_DIR}/model.json" <<JSON
{
  "id": "${MODEL_ID}",
  "language": "bn-BD, bn-IN",
  "architecture": "streaming_transducer",
  "runtime": "sherpa-onnx OnlineRecognizer (Zipformer transducer)",
  "sampleRate": 16000,
  "featureDim": 80,
  "requiredFiles": ["tokens.txt", "encoder.onnx", "decoder.onnx", "joiner.onnx"],
  "source": "${MODEL_URL}",
  "sourceSha256": "${MODEL_ARCHIVE_SHA256}"
}
JSON

# ---------------------------------------------------------------------------
# 3. Final fail-fast checks so CI can never build an APK with placeholders
# ---------------------------------------------------------------------------
for required in tokens.txt encoder.onnx decoder.onnx joiner.onnx model.json; do
  if [ ! -s "${MODEL_DIR}/${required}" ]; then
    echo "[RiVoice] ERROR: bundled model file missing/empty: ${MODEL_DIR}/${required}" >&2
    exit 1
  fi
done
if [ "$(wc -c < "${MODEL_DIR}/encoder.onnx" | tr -d ' ')" -lt 85000000 ]; then
  echo "[RiVoice] ERROR: encoder.onnx looks like a placeholder." >&2
  exit 1
fi

echo "[RiVoice] Bundled Bengali model ready in ${MODEL_DIR}:"
ls -lh "${MODEL_DIR}"
echo "[RiVoice] Total bundled model size: $(du -sh "${MODEL_DIR}" | cut -f1)"
echo "[RiVoice] Native AAR size: $(du -h "${LIB_DIR}/${AAR_NAME}" | cut -f1)"
