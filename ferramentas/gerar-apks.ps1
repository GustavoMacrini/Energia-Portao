# Testa o projeto e gera os APKs de debug e de release em apk\.
$root = Split-Path $PSScriptRoot
$out = "$env:LOCALAPPDATA\KateluoControl-build\app\outputs\apk"
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
Push-Location $root
try {
    if (-not (Test-Path "$env:USERPROFILE\.kateluo-control\keystore.properties")) { throw 'Rode antes ferramentas\criar-chave.ps1.' }
    if (-not (Test-Path local.properties)) {
        "sdk.dir=$("$env:LOCALAPPDATA\Android\Sdk".Replace('\','/'))" | Out-File local.properties -Encoding ascii
    }
    & .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'A compilacao falhou.' }
    New-Item -ItemType Directory -Force apk | Out-Null
    Copy-Item "$out\debug\app-debug.apk" apk\energia-portao-debug.apk -Force
    Copy-Item "$out\release\app-release.apk" apk\energia-portao.apk -Force
    Get-ChildItem apk\*.apk | Select-Object Name, Length
} finally { Pop-Location }
