param(
    [string]$AppVersion = $(if ($env:APP_VERSION) { $env:APP_VERSION } else { "1.0.0" }),
    [string]$JavaFxVersion = $(if ($env:JAVAFX_VERSION) { $env:JAVAFX_VERSION } else { "21.0.6" }),
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"

$JlinkModules = "java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,javafx.controls,javafx.fxml,javafx.graphics,javafx.base"

if (-not $SkipBuild) {
    Write-Host "==> Building JAR and copying runtime dependencies..."
    mvn -B package -DskipTests
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

$jmodsZip = "target/javafx-jmods.zip"
$jmodsDir = "target/javafx-jmods-dir"
$customJre = "target/custom-jre"
$installerDir = "target/installer"

if (Test-Path $customJre) { Remove-Item -Recurse -Force $customJre }
if (Test-Path $jmodsDir) { Remove-Item -Recurse -Force $jmodsDir }
New-Item -ItemType Directory -Force -Path $installerDir | Out-Null

$jmodsUrl = "https://download2.gluonhq.com/openjfx/$JavaFxVersion/openjfx-$JavaFxVersion`_windows-x64_bin-jmods.zip"
Write-Host "==> Downloading OpenJFX jmods from $jmodsUrl"
Invoke-WebRequest -Uri $jmodsUrl -OutFile $jmodsZip
Expand-Archive -Path $jmodsZip -DestinationPath $jmodsDir -Force

$fxJmods = (Get-ChildItem -Path $jmodsDir -Directory | Select-Object -First 1).FullName
$jdkJmods = Join-Path $env:JAVA_HOME "jmods"

Write-Host "==> Creating minimal custom JRE via jlink..."
jlink --module-path "$jdkJmods;$fxJmods" `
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

Write-Host "==> Packaging Windows EXE installer (v$AppVersion)..."
jpackage --type exe `
         --name "HisaboERP" `
         --vendor "OriginSD" `
         --copyright "Copyright OriginSD - Subhadip Dutta" `
         --app-version "$AppVersion" `
         --icon "src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.ico" `
         --runtime-image $customJre `
         --input "target/jpackage-input" `
         --main-jar "$mainJar" `
         --main-class "app.vercel.originsd.hisaboerp.Launcher" `
         --win-dir-chooser `
         --win-menu `
         --win-shortcut `
         --win-menu-group "OriginSD" `
         --dest $installerDir
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Windows installer created in $installerDir"
