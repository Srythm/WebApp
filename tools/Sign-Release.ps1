# Run on Windows after assembleRelease. Only use -CreateKey for a new signing identity.
[CmdletBinding()]
param(
    [switch]$CreateKey,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$BuildTools = '36.0.0'
)

$ErrorActionPreference = 'Stop'
if (-not $IsWindows) { throw 'Run with PowerShell 7 on Windows.' }
$directory = Join-Path $HOME '.android/WebAppManager'
$key = Join-Path $directory 'release.p12'
$passwordFile = Join-Path $directory 'password.dpapi'
$source = Join-Path $PSScriptRoot '../app/build/outputs/apk/release/app-release-unsigned.apk'
$signer = Join-Path $SdkRoot "build-tools/$BuildTools/apksigner.bat"
$metadata = Get-Content -Raw (Join-Path (Split-Path $source) 'output-metadata.json') | ConvertFrom-Json
if ($metadata.applicationId -ne 'com.webapp.manager' -or $metadata.variantName -ne 'release') {
    throw 'Unexpected APK identity.'
}
$version = $metadata.elements[0].versionName
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Unexpected version.' }
$output = Join-Path (Split-Path $source) "WebApp-Manager-$version.apk"
if (!(Test-Path -LiteralPath $source) -or !(Test-Path -LiteralPath $signer)) { throw 'Missing APK or apksigner.' }
if ($CreateKey) {
    if ((Test-Path -LiteralPath $key) -or (Test-Path -LiteralPath $passwordFile)) {
        throw 'Signing files already exist. Do not replace a signing identity.'
    }
    New-Item -ItemType Directory -Force -Path $directory | Out-Null
    $random = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(36))
    ConvertTo-SecureString $random -AsPlainText -Force | ConvertFrom-SecureString |
        Set-Content -LiteralPath $passwordFile -Encoding ascii
}
try {
    $secret = Get-Content -Raw -LiteralPath $passwordFile
    $secure = ConvertTo-SecureString ($secret.Trim())
    $env:WEBAPP_SIGNING_SECRET = [Net.NetworkCredential]::new('', $secure).Password
    if ($CreateKey) {
        & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -alias webapp -storetype PKCS12 -keystore $key -storepass:env WEBAPP_SIGNING_SECRET -keyalg RSA -keysize 4096 -validity 12000 -dname 'CN=WebApp Manager'
        if ($LASTEXITCODE) { throw 'Key generation failed.' }
    }
    & $signer sign --ks $key --ks-key-alias webapp --ks-pass env:WEBAPP_SIGNING_SECRET --out $output $source
    if ($LASTEXITCODE) { throw 'Signing failed.' }
} finally {
    $env:WEBAPP_SIGNING_SECRET = $null
}
& $signer verify --verbose --print-certs $output
if ($LASTEXITCODE) { throw 'Signature verification failed.' }
$hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $output).Hash.ToLowerInvariant()
"$hash  $(Split-Path -Leaf $output)" | Set-Content -LiteralPath "$output.sha256" -Encoding ascii
Write-Output "Signed $output SHA-256 $hash"
