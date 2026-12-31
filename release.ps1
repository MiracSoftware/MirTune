# Kullanım: app/build.gradle.kts içindeki appVersion'ı artır, commit'le, sonra: .\release.ps1 "Neler değişti"
param([Parameter(Mandatory)][string]$Notes)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr" }
if (git status --porcelain) { throw "Önce değişiklikleri commit'le." }
$version = [regex]::Match((Get-Content app\build.gradle.kts -Raw), 'val appVersion = "([^"]+)"').Groups[1].Value
.\gradlew.bat testDebugUnitTest assembleRelease -q
if ($LASTEXITCODE) { throw "Derleme veya testler başarısız." }
$apk = "app\build\outputs\apk\release\MirTune-$version.apk"
Copy-Item app\build\outputs\apk\release\app-release.apk $apk -Force
git push
if ($LASTEXITCODE) { throw "git push başarısız." }
gh release create "v$version" $apk --title "MirTune $version" --notes $Notes --target (git rev-parse HEAD)
