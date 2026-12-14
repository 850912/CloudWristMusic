$ErrorActionPreference = "Stop"
if ((Test-Path ".\gradle\wrapper\gradle-wrapper.jar") -and (Test-Path ".\gradlew.bat")) {
    & .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
} else {
    & gradle :app:testDebugUnitTest :app:assembleRelease
}
New-Item -ItemType Directory -Force -Path "release" | Out-Null
Copy-Item "app\build\outputs\apk\release\app-release.apk" "release\app-release.apk" -Force
Write-Host "R8 Release APK built at: release\app-release.apk"
Write-Host "R8 Mapping file at: app\build\outputs\mapping\release\mapping.txt"
