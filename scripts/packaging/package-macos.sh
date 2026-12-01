#!/usr/bin/env bash
set -euo pipefail

APP_VERSION="${1:-${APP_VERSION:-1.0.0}}"
JAVAFX_VERSION="${JAVAFX_VERSION:-21.0.6}"
JLINK_MODULES="java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,javafx.controls,javafx.fxml,javafx.graphics,javafx.base"

echo "==> Building JAR and copying runtime dependencies..."
mvn -B package -DskipTests

ARCH="$(uname -m)"
if [ "${ARCH}" = "arm64" ]; then
  FX_PLATFORM="osx-aarch64"
else
  FX_PLATFORM="osx-x64"
fi

JMODS_ZIP="target/javafx-jmods.zip"
JMODS_DIR="target/javafx-jmods-dir"
CUSTOM_JRE="target/custom-jre"
INSTALLER_DIR="target/installer"

rm -rf "${CUSTOM_JRE}" "${JMODS_DIR}"
mkdir -p "${INSTALLER_DIR}"

JMODS_URL="https://download2.gluonhq.com/openjfx/${JAVAFX_VERSION}/openjfx-${JAVAFX_VERSION}_${FX_PLATFORM}_bin-jmods.zip"
echo "==> Downloading OpenJFX jmods from ${JMODS_URL}"
curl -sSL "${JMODS_URL}" -o "${JMODS_ZIP}"
unzip -q "${JMODS_ZIP}" -d "${JMODS_DIR}"

FX_JMODS="$(find "${JMODS_DIR}" -maxdepth 1 -type d -name "javafx-jmods*" | head -n 1)"

echo "==> Creating minimal custom JRE via jlink..."
jlink --module-path "${JAVA_HOME}/jmods:${FX_JMODS}" \
      --add-modules "${JLINK_MODULES}" \
      --strip-debug \
      --no-header-files \
      --no-man-pages \
      --compress=zip-6 \
      --output "${CUSTOM_JRE}"

MAIN_JAR="$(basename "$(ls target/HisaboERP-*.jar | grep -v '^target/original-' | head -n 1)")"
cp "target/${MAIN_JAR}" "target/jpackage-input/${MAIN_JAR}"

echo "==> Packaging macOS DMG installer (v${APP_VERSION})..."
jpackage --type dmg \
         --name "HisaboERP" \
         --vendor "OriginSD" \
         --copyright "Copyright OriginSD - Subhadip Dutta" \
         --app-version "${APP_VERSION}" \
         --runtime-image "${CUSTOM_JRE}" \
         --input "target/jpackage-input" \
         --main-jar "${MAIN_JAR}" \
         --main-class "app.vercel.originsd.hisaboerp.Launcher" \
         --mac-package-name "HisaboERP" \
         --mac-package-identifier "app.vercel.originsd.hisaboerp" \
         --dest "${INSTALLER_DIR}"

echo "==> macOS DMG created in ${INSTALLER_DIR}"
