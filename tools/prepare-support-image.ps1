param([string]$Source = 'D:\网易uu\GameViewer\Download\35051.png')
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$sourceImage = [System.Drawing.Bitmap]::FromFile($Source)
try {
    # Preserve the original QR modules, portrait and white quiet zone.
    $rectangle = [System.Drawing.Rectangle]::new(289, 361, 540, 540)
    $qrImage = $sourceImage.Clone($rectangle, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    try {
        $output = Join-Path (Split-Path $PSScriptRoot -Parent) 'app\src\main\res\drawable-nodpi'
        New-Item -ItemType Directory -Force -Path $output | Out-Null
        $qrImage.Save((Join-Path $output 'developer_support.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    } finally { $qrImage.Dispose() }
} finally { $sourceImage.Dispose() }
