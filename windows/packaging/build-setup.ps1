# Crea build\AgommMusic-Instalador.exe (antes: gradlew bundle). Usa el Java que ya está instalado con la app.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot; $pk = $PSScriptRoot
$csc = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$rt = "$env:LOCALAPPDATA\Programs\AgommMusic\runtime"
$out = "$root\build\setup"; New-Item -ItemType Directory -Force $out | Out-Null
function Build($o, $src, $extra) { & $csc /nologo /target:winexe /platform:anycpu /optimize+ /codepage:65001 "/win32icon:$pk\logo.ico" "/out:$o" $extra $src; if ($LASTEXITCODE -ne 0) { throw "csc $src" } }
Build "$out\AgommMusic.exe" "$pk\Launcher.cs" @('/r:System.Windows.Forms.dll')
Build "$out\Desinstalar.exe" "$pk\Uninstall.cs" @('/r:System.Windows.Forms.dll')
# javaw.exe con el nombre, la descripción y el icono de AgommMusic (lo que se ve en el Administrador de tareas)
& $csc /nologo /target:exe /platform:anycpu /optimize+ /codepage:65001 "/out:$out\PatchExe.exe" "$pk\PatchExe.cs"; if ($LASTEXITCODE -ne 0) { throw "csc PatchExe" }
& "$out\PatchExe.exe" "$rt\bin\javaw.exe" "$out\AgommMusic.exe" "$out\AgommMusicRun.exe"; if ($LASTEXITCODE -ne 0) { throw "PatchExe" }
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$zip = "$out\payload.zip"; if (Test-Path $zip) { Remove-Item $zip -Confirm:$false }
$z = [IO.Compression.ZipFile]::Open($zip, 'Create')
$skip = 'bin\\AgommMusic\.exe$', 'lib\\ct\.sym$', '\.lib$', '\.src$', '\.pdb$'
try {
  Get-ChildItem $rt -Recurse -File | ForEach-Object {
    $rel = $_.FullName.Substring($rt.Length + 1)
    foreach ($s in $skip) { if ($rel -match $s) { return } }
    [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z, $_.FullName, ("runtime/" + $rel.Replace('\', '/')), 'Optimal')
  }
  [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z, "$out\AgommMusicRun.exe", "runtime/bin/AgommMusic.exe", 'Optimal')
  Get-ChildItem "$root\build\bundle\lib" -Filter *.jar | ForEach-Object { [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z, $_.FullName, "lib/" + $_.Name, 'Optimal') }
  foreach ($f in "$out\AgommMusic.exe", "$out\Desinstalar.exe", "$pk\logo.ico") { [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z, $f, (Split-Path $f -Leaf), 'Optimal') }
} finally { $z.Dispose() }
Build "$root\build\AgommMusic-Instalador.exe" "$pk\Setup.cs" @('/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', '/r:System.IO.Compression.dll', '/r:System.IO.Compression.FileSystem.dll', "/res:$zip,payload.zip", "/res:$root\src\main\resources\icon.png,icon.png")
"{0:N0} MB" -f ((Get-Item "$root\build\AgommMusic-Instalador.exe").Length / 1MB)
