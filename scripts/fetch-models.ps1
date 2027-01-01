<# Downloads/copies the NeuTTS Mini 1 GGUFs into app assets.
   Order: 1) files already next to this script's repo root  2) `hf` CLI  3) instructions.
   The models are gated on Hugging Face: accept the terms at
   https://huggingface.co/neuphonic/neutts-mini-1 then `hf auth login` (or set HF_TOKEN). #>
$ErrorActionPreference = 'Stop'
$root  = Split-Path -Parent $PSScriptRoot
$dest  = Join-Path $root 'app\src\main\assets\models'
New-Item -ItemType Directory -Force $dest | Out-Null
$files = @('neutts-backbone-q8_0.gguf', 'neutts-decoder-q8_0.gguf', 'neutts-voice-encoder-q8_0.gguf')

foreach ($f in $files) {
    $target = Join-Path $dest $f
    if (Test-Path $target) { Write-Host "ok      $f (already present)"; continue }
    $local = Join-Path $root $f
    if (Test-Path $local) {
        Copy-Item $local $target
        Write-Host "copied  $f from repo root"
        continue
    }
    if (Get-Command hf -ErrorAction SilentlyContinue) {
        Write-Host "downloading $f via hf..."
        hf download neuphonic/neutts-mini-1 $f --local-dir $dest
        continue
    }
    Write-Warning @"
Missing $f.
1) Accept the terms at https://huggingface.co/neuphonic/neutts-mini-1
2) Install the HF CLI (pip install huggingface_hub) and run: hf auth login
3) Re-run this script — or download the 3 GGUFs manually into: $dest
"@
}
Write-Host "`nDone. Models in: $dest"
