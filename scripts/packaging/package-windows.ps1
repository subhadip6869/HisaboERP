param(
    [string]$AppVersion = $(if ($env:APP_VERSION) { $env:APP_VERSION } else { "1.0.1" }),
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"

$JlinkModules = "java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,java.management,java.scripting,jdk.unsupported,jdk.zipfs,jdk.crypto.ec"

if (-not $SkipBuild) {
    Write-Host "==> Building JAR and copying runtime dependencies..."
    mvn -B package -DskipTests
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

$customJre = "target/custom-jre"
$installerDir = "target/installer"

if (Test-Path $customJre) { Remove-Item -Recurse -Force $customJre }
New-Item -ItemType Directory -Force -Path $installerDir | Out-Null
Remove-Item -Force -ErrorAction SilentlyContinue "$installerDir\HisaboERP-*.exe"

$jdkJmods = Join-Path $env:JAVA_HOME "jmods"
Write-Host "==> Creating minimal custom JRE from installed JDK ($jdkJmods)..."
jlink --module-path "$jdkJmods" `
      --add-modules $JlinkModules `
      --strip-debug `
      --no-header-files `
      --no-man-pages `
      --compress=zip-6 `
      --output $customJre
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$mainJar = (Get-ChildItem -Path "target" -Filter "HisaboERP-*.jar" | Where-Object { $_.Name -notlike "original-*" } | Select-Object -First 1).Name
if (-not $mainJar) {
    throw "Could not find built HisaboERP-*.jar in target/"
}
Copy-Item "target/$mainJar" "target/jpackage-input/$mainJar" -Force

Write-Host "==> Packaging Windows EXE installer with WiX (v$AppVersion)..."
jpackage --type exe `
         --name "HisaboERP" `
         --vendor "OriginSD" `
         --copyright "Copyright OriginSD - Subhadip Dutta" `
         --app-version "$AppVersion" `
         --install-dir "OriginSD\HisaboERP" `
         --icon "src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.ico" `
         --runtime-image $customJre `
         --input "target/jpackage-input" `
         --main-jar "$mainJar" `
         --main-class "app.vercel.originsd.hisaboerp.Launcher" `
         --java-options "-Dfile.encoding=UTF-8" `
         --java-options "-Dhisaboerp.version=$AppVersion" `
         --java-options "--add-opens=javafx.controls/com.sun.javafx.scene.control=ALL-UNNAMED" `
         --java-options "--add-opens=javafx.graphics/com.sun.javafx.application=ALL-UNNAMED" `
         --win-dir-chooser `
         --win-menu `
         --win-shortcut `
         --win-menu-group "OriginSD" `
         --win-upgrade-uuid "49e67c19-792b-30ff-8f98-d21ddecd4a3e" `
         --dest $installerDir
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Windows installer created in $installerDir"
