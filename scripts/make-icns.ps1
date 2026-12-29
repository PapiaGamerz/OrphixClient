# Generates src\main\packaging\orphix.icns from the existing 512px logo.
# ICNS is a container of PNG chunks; jpackage --icon needs it for the Mac .app.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$src = 'E:\OrphixClient\src\main\resources\images\orphix_512.png'
$dst = 'E:\OrphixClient\src\main\packaging\orphix.icns'
$img = [System.Drawing.Image]::FromFile($src)
# type, pixel size (ic11=16@2x, ic12=32@2x, ic07=128, ic13=128@2x, ic08=256, ic14=256@2x, ic09=512)
$specs = @(@('ic11',32),@('ic12',64),@('ic07',128),@('ic13',256),@('ic08',256),@('ic14',512),@('ic09',512))
$body = New-Object System.IO.MemoryStream
foreach ($s in $specs) {
    $bmp = New-Object System.Drawing.Bitmap($s[1], $s[1])
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.DrawImage($img, 0, 0, $s[1], $s[1])
    $ms = New-Object System.IO.MemoryStream
    $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
    $png = $ms.ToArray()
    $type = [System.Text.Encoding]::ASCII.GetBytes($s[0])
    $len = $png.Length + 8
    $lenBytes = [BitConverter]::GetBytes([int]$len); [Array]::Reverse($lenBytes)
    $body.Write($type, 0, 4); $body.Write($lenBytes, 0, 4); $body.Write($png, 0, $png.Length)
    $g.Dispose(); $bmp.Dispose(); $ms.Dispose()
}
$bodyBytes = $body.ToArray()
$out = New-Object System.IO.MemoryStream
$magic = [System.Text.Encoding]::ASCII.GetBytes('icns')
$total = [BitConverter]::GetBytes([int]($bodyBytes.Length + 8)); [Array]::Reverse($total)
$out.Write($magic, 0, 4); $out.Write($total, 0, 4); $out.Write($bodyBytes, 0, $bodyBytes.Length)
[IO.File]::WriteAllBytes($dst, $out.ToArray())
$img.Dispose()
Write-Output ("icns written: " + (Get-Item $dst).Length + " bytes")
