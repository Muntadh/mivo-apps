# Builds the app for 32 and 64 bit Windows and makes the file for the Microsoft Store: windows\pack.ps1 -Version 1.0.12
#   out\Mivo.msixbundle    to install and try (signed here with a throw-away certificate by test\try.ps1)
#   out\Mivo.msixupload    to upload in Partner Center. The Store signs it: there is no key to keep.
param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'; Set-Location $PSScriptRoot
$id = Get-Content package\identity.json -Raw -Encoding UTF8 | ConvertFrom-Json
$kit = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\makeappx.exe" | Sort-Object { [version]$_.Directory.Parent.Name } | Select-Object -Last 1 -ExpandProperty DirectoryName
function Run($exe) { & $exe @args; if ($LASTEXITCODE) { throw "$exe $LASTEXITCODE" } }
Remove-Item out, stage -Recurse -Force -ErrorAction SilentlyContinue; New-Item -ItemType Directory out, stage\msix | Out-Null
foreach ($arch in 'x64', 'x86') {
  $d = "stage\$arch"
  Run dotnet build Mivo.csproj -c Release -p:Platform=$arch -p:Version=$Version -o $d --nologo -v minimal
  Get-ChildItem $d -Recurse -Include *.pdb, *.xml, *Wpf* | Remove-Item -Force
  if (Test-Path $d\runtimes) { # only this Windows' own loader
    if (-not (Test-Path $d\WebView2Loader.dll)) { Copy-Item "$d\runtimes\win-$arch\native\WebView2Loader.dll" $d }
    Remove-Item $d\runtimes -Recurse -Force }
  Copy-Item package\Assets, package\Strings $d -Recurse
  $m = (Get-Content package\AppxManifest.xml -Raw -Encoding UTF8).Replace('@name@', $id.name).Replace('@publisher@', $id.publisher).Replace('@publisherName@', $id.publisherName).Replace('@display@', $id.display).Replace('@version@', "$Version.0").Replace('@arch@', $arch)
  [IO.File]::WriteAllText("$PSScriptRoot\$d\AppxManifest.xml", $m)
  Run "$kit\makepri.exe" createconfig /cf stage\pri.xml /dq ar /pv 10.0.0 /o
  # one resources file in each package, whatever the language and the size of the screen
  [xml]$c = Get-Content stage\pri.xml; $p = $c.SelectSingleNode('//packaging'); if ($p) { [void]$p.ParentNode.RemoveChild($p) }; $c.Save("$PSScriptRoot\stage\pri.xml")
  Run "$kit\makepri.exe" new /pr $d /cf stage\pri.xml /of $d\resources.pri /mn $d\AppxManifest.xml /o
  Remove-Item $d\Strings -Recurse -Force
  Run "$kit\makeappx.exe" pack /d $d /p "stage\msix\Mivo_${Version}_$arch.msix" /o
}
Run "$kit\makeappx.exe" bundle /d stage\msix /p out\Mivo.msixbundle /bv "$Version.0" /o
Compress-Archive out\Mivo.msixbundle out\Mivo.zip; Rename-Item out\Mivo.zip Mivo.msixupload
Get-ChildItem out, stage\msix, stage\x64 | Format-Table Name, Length
