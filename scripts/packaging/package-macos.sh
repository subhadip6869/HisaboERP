#!/usr/bin/env bash
set -euo pipefail

APP_VERSION="${1:-${APP_VERSION:-2.0.0}}"
JLINK_MODULES="java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,java.management,java.scripting,jdk.unsupported,jdk.zipfs,jdk.crypto.ec"

echo "==> Building JAR and copying runtime dependencies..."
mvn -B package -DskipTests

CUSTOM_JRE="target/custom-jre"
INSTALLER_DIR="target/installer"

rm -rf "${CUSTOM_JRE}"
mkdir -p "${INSTALLER_DIR}"

echo "==> Creating minimal custom JRE from installed JDK (${JAVA_HOME}/jmods)..."
jlink --module-path "${JAVA_HOME}/jmods" \
      --add-modules "${JLINK_MODULES}" \
      --strip-debug \
      --no-header-files \
      --no-man-pages \
      --compress=zip-6 \
      --output "${CUSTOM_JRE}"

MAIN_JAR="$(basename "$(ls target/HisaboERP-*.jar | grep -v '^target/original-' | head -n 1)")"
cp "target/${MAIN_JAR}" "target/jpackage-input/${MAIN_JAR}"

echo "==> Building macOS .icns icon..."
ICON_PNG="src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.png"
ICONSET_DIR="target/HisaboERP.iconset"
rm -rf "${ICONSET_DIR}"
mkdir -p "${ICONSET_DIR}"
sips -z 16 16     "${ICON_PNG}" --out "${ICONSET_DIR}/icon_16x16.png" >/dev/null
sips -z 32 32     "${ICON_PNG}" --out "${ICONSET_DIR}/icon_16x16@2x.png" >/dev/null
sips -z 32 32     "${ICON_PNG}" --out "${ICONSET_DIR}/icon_32x32.png" >/dev/null
sips -z 64 64     "${ICON_PNG}" --out "${ICONSET_DIR}/icon_32x32@2x.png" >/dev/null
sips -z 128 128   "${ICON_PNG}" --out "${ICONSET_DIR}/icon_128x128.png" >/dev/null
sips -z 256 256   "${ICON_PNG}" --out "${ICONSET_DIR}/icon_128x128@2x.png" >/dev/null
sips -z 256 256   "${ICON_PNG}" --out "${ICONSET_DIR}/icon_256x256.png" >/dev/null
sips -z 512 512   "${ICON_PNG}" --out "${ICONSET_DIR}/icon_256x256@2x.png" >/dev/null
sips -z 512 512   "${ICON_PNG}" --out "${ICONSET_DIR}/icon_512x512.png" >/dev/null
iconutil -c icns "${ICONSET_DIR}" -o "target/hisaboerp.icns"

echo "==> Packaging macOS DMG installer (v${APP_VERSION})..."
jpackage --type dmg \
         --name "HisaboERP" \
         --vendor "OriginSD" \
         --copyright "Copyright OriginSD - Subhadip Dutta" \
         --app-version "${APP_VERSION}" \
         --install-dir "/Applications/OriginSD" \
         --icon "target/hisaboerp.icns" \
         --runtime-image "${CUSTOM_JRE}" \
         --input "target/jpackage-input" \
         --main-jar "${MAIN_JAR}" \
         --main-class "app.vercel.originsd.hisaboerp.Launcher" \
         --java-options "-Dfile.encoding=UTF-8" \
         --java-options "-Dhisaboerp.version=${APP_VERSION}" \
         --java-options "--add-opens=javafx.controls/com.sun.javafx.scene.control=ALL-UNNAMED" \
         --java-options "--add-opens=javafx.graphics/com.sun.javafx.application=ALL-UNNAMED" \
         --mac-package-name "HisaboERP" \
         --mac-package-identifier "app.vercel.originsd.hisaboerp" \
         --dest "${INSTALLER_DIR}"

echo "==> macOS DMG created in ${INSTALLER_DIR}"
