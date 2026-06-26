#!/usr/bin/env bash
#
# Scaffolds a new Spring Boot microservice module that follows the
# vertical-slice layout defined in docs/adr/0002-pragmatic-vertical-slice-architecture.md.
#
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
  echo "Creates a new Spring Boot microservice module with the vertical-slice"
  echo "package layout, build.gradle, Application class, application.yml,"
  echo "ArchUnit convention test, and registers it in settings.gradle."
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

# PascalCase class prefix for Application: order-service -> OrderService
CLASS_PREFIX=""
IFS='-' read -ra PARTS <<< "$SERVICE_NAME"
for part in "${PARTS[@]}"; do
  CLASS_PREFIX+="$(tr '[:lower:]' '[:upper:]' <<< "${part:0:1}")${part:1}"
done

echo "Creating service '$SERVICE_NAME'"
echo "  Package:      $FULL_PACKAGE"
echo "  Package path: $PACKAGE_PATH"
echo "  Application:  ${CLASS_PREFIX}Application"
echo ""

# --- 1. Directory structure (vertical-slice, see ADR-0002) ---

MAIN_JAVA="$SERVICE_DIR/src/main/java/$PACKAGE_PATH"
MAIN_RESOURCES="$SERVICE_DIR/src/main/resources"
TEST_JAVA="$SERVICE_DIR/src/test/java/$PACKAGE_PATH"
TEST_RESOURCES="$SERVICE_DIR/src/test/resources"

VERTICAL_SLICE_PACKAGES=(model port persistence messaging exception config)

for pkg in "${VERTICAL_SLICE_PACKAGES[@]}"; do
  mkdir -p "$MAIN_JAVA/$pkg"
  touch "$MAIN_JAVA/$pkg/.gitkeep"
done

# Placeholder for the first feature package — agents replace it with the real one.
mkdir -p "$MAIN_JAVA/_feature_placeholder"
cat > "$MAIN_JAVA/_feature_placeholder/.gitkeep" << 'PLACEHOLDER'
# Rename this directory to your first feature (e.g. "createorder") and add:
#   <Feature>Controller.java
#   <Feature>Service.java
#   <Feature>Request.java
#   <Feature>Response.java
#   <Feature>Mapper.java
# See AGENTS.md § Architecture Showcase for a worked example.
PLACEHOLDER

mkdir -p "$MAIN_RESOURCES"
mkdir -p "$TEST_JAVA/architecture"
mkdir -p "$TEST_RESOURCES"

echo "  Created directory structure"

# --- 2. build.gradle ---

cat > "$SERVICE_DIR/build.gradle" << 'GRADLE'
plugins {
    id 'java'
    id 'org.springframework.boot'
    id 'io.spring.dependency-management'
}

group = 'ro.vspac'

dependencies {
    implementation libs.spring.boot.starter.web
    implementation libs.spring.boot.starter.actuator
    implementation libs.springdoc.openapi.starter.webmvc.ui

    testImplementation libs.spring.boot.starter.test
    testImplementation libs.junit.jupiter
    testRuntimeOnly libs.junit.platform.launcher
    testImplementation libs.archunit
    testImplementation libs.spring.data.commons
}
GRADLE

echo "  Created build.gradle"

# --- 3. Application.java ---

cat > "$MAIN_JAVA/${CLASS_PREFIX}Application.java" << JAVA
package $FULL_PACKAGE;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ${CLASS_PREFIX}Application {

  public static void main(String[] args) {
    SpringApplication.run(${CLASS_PREFIX}Application.class, args);
  }
}
JAVA

echo "  Created ${CLASS_PREFIX}Application.java"

# --- 4. application.yml ---

cat > "$MAIN_RESOURCES/application.yml" << YAML
spring:
  application:
    name: ${SERVICE_NAME}
  profiles:
    active: \${SPRING_PROFILES_ACTIVE:local}

server:
  port: 8080
  shutdown: graceful

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
  endpoint:
    health:
      probes:
        enabled: true
  health:
    livenessstate:
      enabled: true
    readinessstate:
      enabled: true

springdoc:
  api-docs:
    path: /v3/api-docs
  swagger-ui:
    path: /swagger-ui.html

logging:
  level:
    root: INFO
    ${FULL_PACKAGE}: INFO
YAML

echo "  Created application.yml"

# --- 5. Register in settings.gradle ---

if grep -q "include '$SERVICE_NAME'" "$SETTINGS"; then
  echo "  Already registered in settings.gradle"
else
  echo "" >> "$SETTINGS"
  echo "include '$SERVICE_NAME'" >> "$SETTINGS"
  echo "  Registered in settings.gradle"
fi

# --- 6. ArchUnit convention test ---

if [[ ! -f "$TEMPLATE" ]]; then
  echo "Warning: template not found at $TEMPLATE — skipping ArchUnit test"
else
  sed -e "s|PACKAGE_PLACEHOLDER|$FULL_PACKAGE|g" \
      -e "s|ro\.vspac\.SERVICE_NAME|$FULL_PACKAGE|g" \
      -e "s|SERVICE_NAME|$PACKAGE_SEGMENT|g" \
    "$TEMPLATE" > "$TEST_JAVA/architecture/ConventionArchTest.java"
  echo "  Created ConventionArchTest.java"
fi

# --- 7. Generate dependency lock file ---

echo "  Generating dependency lock file..."
LOCK_LOG="$(mktemp -t new-service-lock.XXXXXX.log)"
if (cd "$PROJECT_ROOT" && ./gradlew ":$SERVICE_NAME:dependencies" --write-locks) > "$LOCK_LOG" 2>&1; then
  echo "  Created gradle.lockfile"
  rm -f "$LOCK_LOG"
else
  echo "Error: gradle :$SERVICE_NAME:dependencies --write-locks failed"
  echo "  Captured output: $LOCK_LOG"
  echo "  ---- last 40 lines ----"
  tail -n 40 "$LOCK_LOG"
  exit 1
fi

echo ""
echo "Done. Next steps:"
echo "  1. Replace src/main/java/$PACKAGE_PATH/_feature_placeholder/ with your first feature package."
echo "  2. Commit the generated gradle.lockfile alongside the rest of the scaffold."
echo "  3. Verify: ./gradlew $SERVICE_NAME:build"
echo "  4. The generated build.gradle is intentionally minimal — add Lombok, MapStruct,"
echo "     spring-boot-starter-validation, Mockito, or AssertJ (via gradle/libs.versions.toml,"
echo "     never raw coordinates) only when your first feature actually needs them. Pre-declaring"
echo "     unused deps makes './gradlew buildHealth' flag them as dead weight from day one."
