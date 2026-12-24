<# : Mivo: makes the upload key for Google Play, once, on this computer only. Open it with a double click.
@echo off
powershell -NoProfile -ExecutionPolicy Bypass -Command "$env:MIVO_ARG='%~1'; Invoke-Expression ((Get-Content -LiteralPath '%~f0' -Raw -Encoding UTF8))"
if "%~1"=="" pause
exit /b
#>
# What it does: makes a signing key in Documents\Mivo Google Play key, and copies its two values so they can be pasted into
# GitHub (repository mivo-apps > Settings > Secrets and variables > Actions). Nothing is sent anywhere by this file.
$ErrorActionPreference = 'Stop'
$dir = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Mivo Google Play key'
$file = Join-Path $dir 'mivo-upload.p12'; $passFile = Join-Path $dir 'password.txt'
if (Test-Path $file) { Write-Host "The key is already here: $dir" }
else {
  New-Item -ItemType Directory -Force $dir | Out-Null
  $b = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
  $pass = [Convert]::ToBase64String($b) -replace '[^A-Za-z0-9]', 'x'
  $c = New-SelfSignedCertificate -Subject 'CN=Mivo, O=Mivo, C=IQ' -KeyAlgorithm RSA -KeyLength 2048 -HashAlgorithm SHA256 -KeyExportPolicy Exportable -KeyUsage DigitalSignature -Type CodeSigningCert -NotAfter (Get-Date).AddYears(30) -CertStoreLocation Cert:\CurrentUser\My
  Export-PfxCertificate -Cert $c -FilePath $file -Password (ConvertTo-SecureString $pass -AsPlainText -Force) | Out-Null
  Remove-Item "Cert:\CurrentUser\My\$($c.Thumbprint)" -DeleteKey
  Set-Content -LiteralPath $passFile -Value $pass -NoNewline -Encoding ASCII
  Write-Host "Made: $dir"
}
if ($env:MIVO_ARG -eq 'quiet') { return }
$page = 'https://github.com/Muntadh/mivo-apps/settings/secrets/actions/new'
Set-Clipboard ([Convert]::ToBase64String([IO.File]::ReadAllBytes($file)))
Start-Process $page
Write-Host ''
Write-Host '1) In the page that opened:  Name = MIVO_UPLOAD_KEY_B64   then paste (Ctrl+V) in Secret, and Add secret.'
Read-Host '   When it is added, press Enter here'
Set-Clipboard (Get-Content -LiteralPath $passFile -Raw)
Start-Process $page
Write-Host '2) In the new page:          Name = MIVO_UPLOAD_KEY_PASS  then paste (Ctrl+V) in Secret, and Add secret.'
Read-Host '   When it is added, press Enter here'
Set-Clipboard ' '
Write-Host "Done. Keep a copy of this folder on a USB stick: $dir"
