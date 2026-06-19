#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

BASE_PACKAGE="ro.vspac"
TEMPLATE="$PROJECT_ROOT/config/archunit/ConventionArchTest.java.template"
SETTINGS="$PROJECT_ROOT/settings.gradle"

usage() {
  echo "Usage: $0 <service-name>"
  echo ""
  echo "  service-name   Kebab-case name (e.g. order-service, billing)"
  echo ""
  echo "Creates a new microservice module with hexagonal package structure,"
  echo "build.gradle, ArchUnit convention test, and registers it in settings.gradle."
  exit 1
}

[[ $# -ne 1 ]] && usage

SERVICE_NAME="$1"

if [[ ! "$SERVICE_NAME" =~ ^[a-z][a-z0-9-]*$ ]]; then
  echo "Error: service name must be lowercase kebab-case (e.g. order-service)"
  exit 1
fi

SERVICE_DIR="$PROJECT_ROOT/$SERVICE_NAME"

if [[ -d "$SERVICE_DIR" ]]; then
  echo "Error: directory '$SERVICE_NAME' already exists"
  exit 1
fi

# Convert kebab-case to Java package segment: order-service -> orderservice
PACKAGE_SEGMENT="${SERVICE_NAME//-/}"
FULL_PACKAGE="$BASE_PACKAGE.$PACKAGE_SEGMENT"
PACKAGE_PATH="${FULL_PACKAGE//.//}"

echo "Creating service '$SERVICE_NAME'"
echo "  Package: $FULL_PACKAGE"
echo "  Package path: $PACKAGE_PATH"
echo ""

# --- 1. Directory structure ---

MAIN_JAVA="$SERVICE_DIR/src/main/java/$PACKAGE_PATH"
MAIN_RESOURCES="$SERVICE_DIR/src/main/resources"
TEST_JAVA="$SERVICE_DIR/src/test/java/$PACKAGE_PATH"
TEST_RESOURCES="$SERVICE_DIR/src/test/resources"

HEXAGONAL_PACKAGES=(model port persistence messaging config)

for pkg in "${HEXAGONAL_PACKAGES[@]}"; do
  mkdir -p "$MAIN_JAVA/$pkg"
done

mkdir -p "$MAIN_RESOURCES"
mkdir -p "$TEST_JAVA/architecture"
mkdir -p "$TEST_RESOURCES"

# Add .gitkeep to empty dirs so they're tracked
#find "$SERVICE_DIR" -type d -empty -exec touch {}/.gitkeep \;

echo "  Created directory structure"

# --- 2. build.gradle ---

cat > "$SERVICE_DIR/build.gradle" << 'GRADLE'
plugins {
    id 'java-library'
}

group = 'ro.vspac'

dependencies {
    compileOnly libs.lombok
    annotationProcessor libs.lombok

    testCompileOnly libs.lombok
    testAnnotationProcessor libs.lombok

    implementation libs.slf4j.api

    testImplementation libs.bundles.junit.launcher
    testImplementation libs.bundles.mockito
    testImplementation libs.assertj.core
    testImplementation libs.archunit
    testImplementation libs.spring.beans
    testImplementation libs.spring.context
    testImplementation libs.spring.data.commons
}
GRADLE

echo "  Created build.gradle"

# --- 3. Register in settings.gradle ---

if grep -q "include '$SERVICE_NAME'" "$SETTINGS"; then
  echo "  Already registered in settings.gradle"
else
  echo "" >> "$SETTINGS"
  echo "include '$SERVICE_NAME'" >> "$SETTINGS"
  echo "  Registered in settings.gradle"
fi

# --- 4. ArchUnit convention test ---

if [[ ! -f "$TEMPLATE" ]]; then
  echo "Warning: template not found at $TEMPLATE — skipping ArchUnit test"
else
  sed "s/com\.projectseed\.SERVICE_NAME/$FULL_PACKAGE/g; s/com\.projectseed/${BASE_PACKAGE}/g; s/SERVICE_NAME/$PACKAGE_SEGMENT/g" \
    "$TEMPLATE" > "$TEST_JAVA/architecture/ConventionArchTest.java"
  echo "  Created ConventionArchTest.java"
fi

# --- 5. Generate dependency lock file ---

echo "  Generating dependency lock file..."
(cd "$PROJECT_ROOT" && ./gradlew ":$SERVICE_NAME:dependencies" --write-locks > /dev/null 2>&1)
echo "  Created gradle.lockfile"

echo ""
echo "Done! Run './gradlew $SERVICE_NAME:build' to verify."
