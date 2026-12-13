# Icono redondeado: packaging\logo.ico y src\main\resources\icon.png a partir de logo.png
Add-Type -AssemblyName System.Drawing
$root = Split-Path $PSScriptRoot
$src = [Drawing.Bitmap]::FromFile("$root\src\main\resources\logo.png")
function Render($s) {
  $b = New-Object Drawing.Bitmap $s, $s, ([Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g = [Drawing.Graphics]::FromImage($b)
  $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'; $g.PixelOffsetMode = 'HighQuality'
  $scaled = New-Object Drawing.Bitmap $s, $s
  $g2 = [Drawing.Graphics]::FromImage($scaled); $g2.InterpolationMode = 'HighQualityBicubic'; $g2.PixelOffsetMode = 'HighQuality'
  $g2.Clear([Drawing.Color]::Black); $g2.DrawImage($src, 0, 0, $s, $s); $g2.Dispose()
  $d = [single]($s * 0.56); $m = [single]($s - 1)
  $p = New-Object Drawing.Drawing2D.GraphicsPath
  $p.AddArc(0, 0, $d, $d, 180, 90); $p.AddArc($m - $d, 0, $d, $d, 270, 90); $p.AddArc($m - $d, $m - $d, $d, $d, 0, 90); $p.AddArc(0, $m - $d, $d, $d, 90, 90); $p.CloseFigure()
  $br = New-Object Drawing.TextureBrush $scaled
  $g.FillPath($br, $p); $g.Dispose(); return $b
}
(Render 256).Save("$root\src\main\resources\icon.png", [Drawing.Imaging.ImageFormat]::Png)
$sizes = 16, 20, 24, 32, 40, 48, 64, 128, 256
$imgs = @(); foreach ($s in $sizes) { $ms = New-Object IO.MemoryStream; (Render $s).Save($ms, [Drawing.Imaging.ImageFormat]::Png); $imgs += , $ms.ToArray() }
$out = New-Object IO.MemoryStream; $w = New-Object IO.BinaryWriter $out
$w.Write([uint16]0); $w.Write([uint16]1); $w.Write([uint16]$sizes.Count)
$off = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
  $n = if ($sizes[$i] -eq 256) { 0 } else { $sizes[$i] }
  $w.Write([byte]$n); $w.Write([byte]$n); $w.Write([byte]0); $w.Write([byte]0); $w.Write([uint16]1); $w.Write([uint16]32); $w.Write([uint32]$imgs[$i].Length); $w.Write([uint32]$off); $off += $imgs[$i].Length
}
foreach ($x in $imgs) { $w.Write($x) }
$src.Dispose()
[IO.File]::WriteAllBytes("$root\packaging\logo.ico", $out.ToArray())
"ok"
