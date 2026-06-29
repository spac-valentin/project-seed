#!/usr/bin/env bash
#
# Runs all static analysis checks: Spotless, Checkstyle, and Gradle version check.
#
# Skips Java/Gradle checks when no Java or build.gradle file has been modified
# (compared to HEAD), so doc-only edits do not trigger expensive Gradle tasks.
#
# Flags:
#   --force   Run all checks even when no Java/Gradle files are dirty.
#

set -euo pipefail

root_dir="$(cd "$(dirname "$0")/.." && pwd)"
force=false

for arg in "$@"; do
    case "$arg" in
        --force) force=true ;;
    esac
done

needs_java_lint() {
    if [ "$force" = true ]; then
        return 0
    fi
    if ! command -v git >/dev/null 2>&1; then
        return 0
    fi
    local dirty
    dirty=$(git -C "$root_dir" status --porcelain 2>/dev/null \
        | awk '{ for (i=2; i<=NF; i++) print $i }' \
        | grep -E '\.java$|(^|/)build\.gradle$' \
        || true)
    [ -n "$dirty" ]
}

if needs_java_lint; then
    echo "=== Spotless (formatting) ==="
    "$root_dir/gradlew" -p "$root_dir" spotlessCheck 2>/dev/null | grep -E "BUILD|FAILED|spotless" || true

    echo ""
    echo "=== Checkstyle (conventions) ==="
    "$root_dir/gradlew" -p "$root_dir" checkstyleMain checkstyleTest 2>/dev/null | grep -E "BUILD|FAILED|checkstyle" || true
else
    echo "=== Spotless / Checkstyle: skipped (no Java or build.gradle changes) ==="
fi

echo ""
echo "=== Gradle version check ==="
bash "$root_dir/scripts/check-gradle-versions.sh"
