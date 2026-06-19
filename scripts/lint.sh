#!/usr/bin/env bash
#
# Runs all static analysis checks: Spotless, Checkstyle, and Gradle version check.
#

set -euo pipefail

root_dir="$(cd "$(dirname "$0")/.." && pwd)"

echo "=== Spotless (formatting) ==="
"$root_dir/gradlew" -p "$root_dir" spotlessCheck 2>/dev/null | grep -E "BUILD|FAILED|spotless" || true

echo ""
echo "=== Checkstyle (conventions) ==="
"$root_dir/gradlew" -p "$root_dir" checkstyleMain checkstyleTest 2>/dev/null | grep -E "BUILD|FAILED|checkstyle" || true

echo ""
echo "=== Gradle version check ==="
bash "$root_dir/scripts/check-gradle-versions.sh"
