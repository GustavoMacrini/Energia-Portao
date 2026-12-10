# Cria a chave de assinatura do APK, uma unica vez, fora do projeto. A senha nao e exibida.
$dir = Join-Path $env:USERPROFILE '.kateluo-control'
if (Test-Path "$dir\release.jks") { Write-Output "A chave ja existe em $dir. Nada foi alterado."; exit 0 }
New-Item -ItemType Directory -Force $dir | Out-Null
$bytes = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:KATELUO_STORE_PASS = -join ($bytes | ForEach-Object { $_.ToString('x2') })
$keytool = if ($env:JAVA_HOME) { "$env:JAVA_HOME\bin\keytool.exe" } else { 'keytool' }
& $keytool -genkeypair -keystore "$dir\release.jks" -storetype PKCS12 -alias kateluo -keyalg RSA -keysize 3072 `
    -validity 10950 -dname 'CN=Kateluo Control' '-storepass:env' KATELUO_STORE_PASS
if ($LASTEXITCODE -ne 0) { exit 1 }
[IO.File]::WriteAllText("$dir\keystore.properties",
    "storeFile=release.jks`nkeyAlias=kateluo`nstorePassword=$env:KATELUO_STORE_PASS`n")
Remove-Item Env:KATELUO_STORE_PASS
Write-Output "Chave criada em $dir. Faca uma copia de seguranca dessa pasta."
