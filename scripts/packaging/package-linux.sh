#!/usr/bin/env bash
set -euo pipefail

PACKAGE_TYPE="${1:-deb}"
APP_VERSION="${2:-${APP_VERSION:-1.0.0}}"
JAVAFX_VERSION="${JAVAFX_VERSION:-21.0.6}"
JLINK_MODULES="java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,javafx.controls,javafx.fxml,javafx.graphics,javafx.base"

if [ "${PACKAGE_TYPE}" != "deb" ] && [ "${PACKAGE_TYPE}" != "rpm" ]; then
  echo "Usage: $0 <deb|rpm> [app-version]" >&2
  exit 1
fi

echo "==> Building JAR and copying runtime dependencies..."
mvn -B package -DskipTests

ARCH="$(uname -m)"
if [ "${ARCH}" = "aarch64" ]; then
  FX_PLATFORM="linux-aarch64"
else
  FX_PLATFORM="linux-x64"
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

echo "==> Packaging Linux ${PACKAGE_TYPE^^} installer (v${APP_VERSION})..."
EXTRA_ARGS=()
if [ "${PACKAGE_TYPE}" = "deb" ]; then
  EXTRA_ARGS+=(--linux-deb-maintainer "Subhadip Dutta <subhadip6869@users.noreply.github.com>")
fi

jpackage --type "${PACKAGE_TYPE}" \
         --name "HisaboERP" \
         --vendor "OriginSD" \
         --copyright "Copyright OriginSD - Subhadip Dutta" \
         --app-version "${APP_VERSION}" \
         --icon "src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.png" \
         --runtime-image "${CUSTOM_JRE}" \
         --input "target/jpackage-input" \
         --main-jar "${MAIN_JAR}" \
         --main-class "app.vercel.originsd.hisaboerp.Launcher" \
         --linux-shortcut \
         --linux-menu-group "Office;Finance" \
         "${EXTRA_ARGS[@]}" \
         --dest "${INSTALLER_DIR}"

echo "==> Linux ${PACKAGE_TYPE^^} created in ${INSTALLER_DIR}"
