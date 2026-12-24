# Installs the package on this test Windows as the Store would, with pretend printers and a stand-in for mivoo.cloud, and runs try.mjs.
# Only for a throw-away computer (GitHub's): it trusts certificates it makes itself and points mivoo.cloud at itself.
param([Parameter(Mandatory)][string]$Shots, [string]$Part = '')
$ErrorActionPreference = 'Stop'; $here = $PSScriptRoot; $T = 'C:\mivo-try'; New-Item -ItemType Directory -Force $T, $Shots | Out-Null
$ssl = @(Get-Command openssl -ErrorAction SilentlyContinue).Source; if (-not $ssl) { $ssl = "$env:ProgramFiles\Git\usr\bin\openssl.exe" }
$kit = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\signtool.exe" | Sort-Object { [version]$_.Directory.Parent.Name } | Select-Object -Last 1 -ExpandProperty DirectoryName

# the package, signed with a throw-away certificate
$id = Get-Content $here\..\package\identity.json -Raw | ConvertFrom-Json
$c = New-SelfSignedCertificate -Type Custom -Subject $id.publisher -KeyUsage DigitalSignature -CertStoreLocation Cert:\CurrentUser\My -TextExtension '2.5.29.37={text}1.3.6.1.5.5.7.3.3', '2.5.29.19={text}'
Copy-Item $here\..\out\Mivo.msixbundle $T\try.msixbundle -Force
& $kit\signtool.exe sign /fd SHA256 /sha1 $c.Thumbprint $T\try.msixbundle; if ($LASTEXITCODE) { throw 'sign' }
Export-Certificate -Cert $c -FilePath $T\try.cer | Out-Null; Import-Certificate -FilePath $T\try.cer -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null; Import-Certificate -FilePath $T\try.cer -CertStoreLocation Cert:\LocalMachine\Root | Out-Null
Add-AppxPackage $T\try.msixbundle; $p = Get-AppxPackage $id.name; "installed $($p.PackageFullName) $($p.Architecture)"
$app = "$($p.PackageFamilyName)!Mivo"
if ($Part -eq 'kit') {
  # Microsoft's own check of the package, the one the Store runs too
  $a = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\App Certification Kit\appcert.exe"; $ErrorActionPreference = 'Continue'
  Remove-AppxPackage $p.PackageFullName; & $a reset | Out-Null; & $a test -appxpackagepath $T\try.msixbundle -reportoutputpath $Shots\kit.xml | Select-Object -Last 15
  [xml]$r = Get-Content $Shots\kit.xml; $r.REPORT.REQUIREMENTS.REQUIREMENT.TEST | ForEach-Object { "$($_.RESULT.InnerText)  $($_.NAME)  $(if ($_.RESULT.InnerText -ne 'PASS') { ($_.MESSAGES.MESSAGE.TEXT -join ' | ') })" }
  "overall $($r.REPORT.OVERALL_RESULT)"; if ($r.REPORT.OVERALL_RESULT -ne 'FAIL' -and $r.REPORT.OVERALL_RESULT) { 'ALL OK'; exit 0 }; exit 1
}

# mivoo.cloud is this computer
$cnf = "[req]`ndistinguished_name=d`nx509_extensions=e`nprompt=no`n[d]`nCN=mivoo.cloud`n[e]`nsubjectAltName=DNS:mivoo.cloud,DNS:www.mivoo.cloud`nbasicConstraints=critical,CA:TRUE`nextendedKeyUsage=serverAuth"
[IO.File]::WriteAllText("$T\site.cnf", $cnf); cmd /c "`"$ssl`" req -x509 -newkey rsa:2048 -nodes -days 5 -keyout $T\site.key -out $T\site.pem -config $T\site.cnf 2>nul"; if (-not (Test-Path $T\site.pem)) { throw 'site certificate' }
Import-Certificate -FilePath $T\site.pem -CertStoreLocation Cert:\LocalMachine\Root | Out-Null
Stop-Service W3SVC -Force -ErrorAction SilentlyContinue
$web = Start-Process node -ArgumentList "$here\server.mjs", "$T\site.pem", "$T\site.key" -PassThru -NoNewWindow -RedirectStandardOutput $Shots\server.log -RedirectStandardError $Shots\server-errors.log
Start-Sleep 6; Add-Content $env:WINDIR\System32\drivers\etc\hosts "`r`n127.0.0.1 mivoo.cloud www.mivoo.cloud"; ipconfig /flushdns | Out-Null

# pretend printers: papers become files that can be looked at; the drawer's printer writes down the bytes it hears; one is switched off
$pdf = 'Microsoft Print To PDF'
if (-not (Get-PrinterDriver $pdf -ErrorAction SilentlyContinue)) { Enable-WindowsOptionalFeature -Online -FeatureName Printing-PrintToPDFServices-Features -NoRestart -ErrorAction SilentlyContinue | Out-Null; Add-PrinterDriver $pdf -ErrorAction SilentlyContinue }
Get-PrinterDriver | Format-Table Name | Out-String | Write-Host
$ar = [char]0x0648 + [char]0x0635 + [char]0x0644
foreach ($x in @("$T\receipt.pdf", "Xprinter XP-80T"), @("$T\page.pdf", 'HP LaserJet Pro'), @("$T\label.pdf", 'XP-365B')) { Add-PrinterPort -Name $x[0]; Add-Printer -Name $x[1] -DriverName $pdf -PortName $x[0] }
Set-Content $T\drawer.txt ''; Set-Content $T\printer.js "require('net').createServer(c=>{let b=Buffer.alloc(0);c.on('data',d=>b=Buffer.concat([b,d]));c.on('error',()=>{});c.on('close',()=>require('fs').appendFileSync(process.argv[2],b.toString('hex')+'\n'))}).listen(9100,'127.0.0.1')"
$prn = Start-Process node -ArgumentList "$T\printer.js", "$T\drawer.txt" -PassThru -WindowStyle Hidden
Add-PrinterDriver -Name 'Generic / Text Only'
Add-PrinterPort -Name 'MIVO_ON' -PrinterHostAddress '127.0.0.1' -PortNumber 9100; Add-PrinterPort -Name 'MIVO_OFF' -PrinterHostAddress '127.0.0.1' -PortNumber 9109
Add-Printer -Name "DRAWER 80 $ar" -DriverName 'Generic / Text Only' -PortName 'MIVO_ON'; Add-Printer -Name 'OFF 80' -DriverName 'Generic / Text Only' -PortName 'MIVO_OFF'

(Get-CimInstance Win32_Printer -Filter "Name='Xprinter XP-80T'" | Invoke-CimMethod -MethodName SetDefaultPrinter).ReturnValue | Out-Null # a shop's own default

# a door for the test into the app's web view, by Windows policy: the app itself has none
$k = 'HKLM:\Software\Policies\Microsoft\Edge\WebView2\AdditionalBrowserArguments'; New-Item $k -Force | Out-Null; New-ItemProperty $k -Name 'Mivo.exe' -Value '--remote-debugging-port=9333 --remote-allow-origins=*' -Force | Out-Null
Set-DisplayResolution -Width 1920 -Height 1080 -Force -ErrorAction SilentlyContinue
$env:NODE_EXTRA_CA_CERTS = "$T\site.pem"
Push-Location $here; if (-not (Test-Path node_modules)) { npm install --no-save --silent playwright-core@1.56.1 }; Pop-Location
$ErrorActionPreference = 'Continue'; node $here\try.mjs $app $Shots $Part; $bad = $LASTEXITCODE
Copy-Item $T\*.pdf, $T\drawer.txt $Shots -ErrorAction SilentlyContinue
$k = "$env:LOCALAPPDATA\Packages\$($p.PackageFamilyName)\LocalCache\Local\Mivo\app.json"; if (Test-Path $k) { Get-Content $k -Encoding UTF8 }
Get-WinEvent -FilterHashtable @{ LogName = 'Application'; ProviderName = '.NET Runtime', 'Application Error'; StartTime = (Get-Date).AddMinutes(-30) } -ErrorAction SilentlyContinue | Where-Object Message -match 'Mivo' | Select-Object -First 3 | ForEach-Object { $_.Message }
Stop-Process $web.Id, $prn.Id -ErrorAction SilentlyContinue
exit $bad
