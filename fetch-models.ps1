# Downloads the AI models, which are too large to keep in git. Run once after cloning.
# Each file is checked against its SHA-256, so a changed download is refused.
param([string]$Destination = "$PSScriptRoot\app\src\main\assets")

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$clip = 'https://huggingface.co/Xenova/mobileclip_s2/resolve/main/onnx'
$models = @(
    @{ File = 'face_detector.onnx'
       Url = 'https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx'
       Sha = '8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4' }
    @{ File = 'face_embedder.onnx'
       Url = 'https://github.com/deepinsight/insightface/releases/download/v0.7/buffalo_s.zip'
       Inside = 'w600k_mbf.onnx'
       Sha = '9cc6e4a75f0e2bf0b1aed94578f144d15175f357bdc05e815e5c4a02b319eb4f' }
    @{ File = 'mobilenet_v3_small.tflite'
       Url = 'https://storage.googleapis.com/mediapipe-models/image_embedder/mobilenet_v3_small/float32/1/mobilenet_v3_small.tflite'
       Sha = 'bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40' }
    @{ File = 'search_image.onnx'
       Url = "$clip/vision_model_fp16.onnx"
       Sha = 'e011629d1490897f039fd8fbf1d6c677a03e0ffd1b5cea7cec5099bd8fea9476' }
    @{ File = 'search_text.onnx'
       Url = "$clip/text_model_int8.onnx"
       Sha = 'f8aaa97cf17fbadd78b0bd6d5f6a1c57f712402cacc3055ea92c1a3331357dfe' }
)

function Test-Model($Path, $Sha) {
    (Test-Path $Path) -and ((Get-FileHash $Path -Algorithm SHA256).Hash -eq $Sha)
}

New-Item -ItemType Directory -Force $Destination | Out-Null
foreach ($model in $models) {
    $target = Join-Path $Destination $model.File
    if (Test-Model $target $model.Sha) { Write-Host "have $($model.File)"; continue }
    Write-Host "downloading $($model.File)"
    $download = "$target.part"
    Invoke-WebRequest $model.Url -OutFile $download -UseBasicParsing
    if ($model.Inside) {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [IO.Compression.ZipFile]::OpenRead($download)
        $entry = $zip.Entries | Where-Object Name -eq $model.Inside
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, "$target.tmp", $true)
        $zip.Dispose()
        Move-Item "$target.tmp" $download -Force
    }
    if (-not (Test-Model $download $model.Sha)) {
        Remove-Item $download
        throw "$($model.File) did not match its checksum."
    }
    Move-Item $download $target -Force
}
