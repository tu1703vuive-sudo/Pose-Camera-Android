$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
try {
    $jdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path "$jdk\bin\java.exe") { $env:JAVA_HOME = $jdk }
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) { $env:Path = "$env:JAVA_HOME\bin;$env:Path" }
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw 'Install Android Studio or JDK 17 first.' }
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (-not (Test-Path "$sdk\platforms\android-35\android.jar")) { throw 'Open Android Studio > SDK Manager and install Android SDK Platform 35 + Build Tools 35.0.0.' }
    if (-not (Test-Path "$sdk\build-tools\35.0.0\apksigner.bat")) { throw 'Install Android SDK Build Tools 35.0.0.' }
    $env:ANDROID_HOME = $sdk
    $tools = Join-Path $env:LOCALAPPDATA 'PoseCameraBuild'
    New-Item -ItemType Directory -Force $tools | Out-Null
    $gradle = Join-Path $tools 'gradle-8.9\bin\gradle.bat'
    if (-not (Test-Path $gradle)) {
        Write-Host 'Downloading Gradle 8.9 ...'
        $zip = Join-Path $tools 'gradle-8.9-bin.zip'
        Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' -OutFile $zip
        $expected = (Invoke-RestMethod 'https://services.gradle.org/distributions/gradle-8.9-bin.zip.sha256').ToString().Trim().ToUpperInvariant()
        if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $expected) { throw 'Gradle checksum failed.' }
        Expand-Archive $zip $tools -Force
        Remove-Item $zip
    }
    & $gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed. See the Gradle log.' }
    $apk = Join-Path $PSScriptRoot 'app\build\outputs\apk\debug\app-debug.apk'
    & "$sdk\build-tools\35.0.0\apksigner.bat" verify $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    Copy-Item $apk (Join-Path $PSScriptRoot 'Pose-Camera-v2.0-Android.apk') -Force
    Write-Host 'DONE: Pose-Camera-v2.0-Android.apk' -ForegroundColor Green
} catch { Write-Host $_ -ForegroundColor Red; exit 1 }
