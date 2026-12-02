#!/usr/bin/env bash
set -euo pipefail

PACKAGE_TYPE="${1:-deb}"
APP_VERSION="${2:-${APP_VERSION:-1.0.0}}"
JLINK_MODULES="java.base,java.sql,java.xml,java.desktop,java.logging,java.naming,java.net.http,java.management,java.scripting,jdk.unsupported,jdk.zipfs,jdk.crypto.ec"

if [ "${PACKAGE_TYPE}" != "deb" ] && [ "${PACKAGE_TYPE}" != "rpm" ]; then
  echo "Usage: $0 <deb|rpm> [app-version]" >&2
  exit 1
fi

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
         --install-dir "/opt/OriginSD/HisaboERP" \
         --icon "src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.png" \
         --runtime-image "${CUSTOM_JRE}" \
         --input "target/jpackage-input" \
         --main-jar "${MAIN_JAR}" \
         --main-class "app.vercel.originsd.hisaboerp.Launcher" \
         --java-options "-Dfile.encoding=UTF-8" \
         --java-options "-Dhisaboerp.version=${APP_VERSION}" \
         --java-options "--add-opens=javafx.controls/com.sun.javafx.scene.control=ALL-UNNAMED" \
         --java-options "--add-opens=javafx.graphics/com.sun.javafx.application=ALL-UNNAMED" \
         --linux-package-name "hisaboerp" \
         --linux-shortcut \
         --linux-menu-group "Office;Finance" \
         "${EXTRA_ARGS[@]}" \
         --dest "${INSTALLER_DIR}"

echo "==> Linux ${PACKAGE_TYPE^^} created in ${INSTALLER_DIR}"
