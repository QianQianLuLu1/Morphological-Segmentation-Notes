# Build using signing material supplied by the developer, outside the source tree.
[CmdletBinding()]
param(
    [string]$KeyStorePath = $env:CHAICIJI_KEYSTORE,
    [string]$CredentialPath,
    [string]$Alias = $env:CHAICIJI_KEY_ALIAS,
    [switch]$Offline
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$priorStore = $env:CHAICIJI_KEYSTORE
$priorPassword = $env:CHAICIJI_STORE_PASSWORD
$priorAlias = $env:CHAICIJI_KEY_ALIAS

Push-Location -LiteralPath $root
try {
    if ([string]::IsNullOrWhiteSpace($KeyStorePath)) {
        throw "Provide -KeyStorePath or set CHAICIJI_KEYSTORE."
    }
    $env:CHAICIJI_KEYSTORE = (Resolve-Path -LiteralPath $KeyStorePath).ProviderPath
    if ($Alias) { $env:CHAICIJI_KEY_ALIAS = $Alias }
    if ($CredentialPath) {
        $credential = Import-Clixml -LiteralPath $CredentialPath
        if ($credential -isnot [System.Management.Automation.PSCredential]) {
            throw "Expected an exported PSCredential."
        }
        $env:CHAICIJI_STORE_PASSWORD = $credential.GetNetworkCredential().Password
    }
    if ([string]::IsNullOrEmpty($env:CHAICIJI_STORE_PASSWORD)) {
        $secret = Read-Host -AsSecureString "Key store password"
        $env:CHAICIJI_STORE_PASSWORD = [System.Net.NetworkCredential]::new('build', $secret).Password
    }
    $tasks = @('--console=plain', ':app:assembleRelease', ':app:testDebugUnitTest')
    if ($Offline) { $tasks = @('--offline') + $tasks }
    & .\gradlew.bat @tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE)" }
    $apk = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) {
        throw "Signed APK not found."
    }
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
    if ($sdk) {
        $signer = Join-Path $sdk 'build-tools\35.0.1\apksigner.bat'
        & $signer verify --verbose --print-certs $apk
        if ($LASTEXITCODE -ne 0) { throw 'Signature check failed.' }
    }
    Get-FileHash -LiteralPath $apk -Algorithm SHA256
} finally {
    $env:CHAICIJI_STORE_PASSWORD = $priorPassword
    $env:CHAICIJI_KEYSTORE = $priorStore
    $env:CHAICIJI_KEY_ALIAS = $priorAlias
    Pop-Location
}
