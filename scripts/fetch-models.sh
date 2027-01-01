#!/usr/bin/env bash
# Fetch NeuTTS Mini 1 GGUFs into app assets.
# Order: 1) files already in the repo root  2) `hf` CLI  3) instructions.
# Models are gated on Hugging Face: accept the terms at
# https://huggingface.co/neuphonic/neutts-mini-1 then `hf auth login` (or set HF_TOKEN).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/app/src/main/assets/models"
mkdir -p "$DEST"
FILES=(neutts-backbone-q8_0.gguf neutts-decoder-q8_0.gguf neutts-voice-encoder-q8_0.gguf)

for f in "${FILES[@]}"; do
  if [ -f "$DEST/$f" ]; then echo "ok      $f (already present)"; continue; fi
  if [ -f "$ROOT/$f" ]; then cp "$ROOT/$f" "$DEST/$f"; echo "copied  $f from repo root"; continue; fi
  if command -v hf >/dev/null 2>&1; then
    echo "downloading $f via hf..."
    hf download neuphonic/neutts-mini-1 "$f" --local-dir "$DEST"
    continue
  fi
  echo "Missing $f. Accept https://huggingface.co/neuphonic/neutts-mini-1 terms," >&2
  echo "run 'hf auth login', then re-run this script — or place the GGUFs in $DEST manually." >&2
done
echo "Done. Models in: $DEST"
