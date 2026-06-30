#!/usr/bin/env bash
#
# Runs all static analysis checks: Spotless, Checkstyle, Build Health (dependency analysis),
# and the Gradle version check.
#
# This is the single entry point for Java/Gradle maintenance checks — it's wired in
# .claude/settings.json:
#   - Stop, with --strict: the end-of-turn quality gate. Exits non-zero if any check
#     actually failed, which the Stop hook uses to block completion until it's fixed.
# Don't run checkstyleMain/buildHealth/checkGradleVersions by hand as a substitute for this
# script; if a check is missing here, add it here instead of invoking it ad hoc.
#
# Intentionally NOT run here: `./gradlew test` (ArchUnit included). Tests are slow (Spring
# context startup) and the Stop hook fires after every turn, not just at feature completion —
# running the full suite on every turn would tax routine conversation. Run tests explicitly
# when verifying a change.
#
# Skips Java/Gradle checks when no Java or build.gradle file has been modified
# (compared to HEAD), so doc-only edits do not trigger expensive Gradle tasks.
#
# Flags:
#   --force    Run all checks even when no Java/Gradle files are dirty.
#   --strict   Exit non-zero if any check fails. Without this flag, failures are reported
#              but the script still exits 0.
#

set -uo pipefail

root_dir="$(cd "$(dirname "$0")/.." && pwd)"
force=false
strict=false
failed=false

for arg in "$@"; do
    case "$arg" in
        --force) force=true ;;
        --strict) strict=true ;;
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

run_gradle_check() {
    local label="$1"
    shift
    echo "=== $label ==="
    local out
    out=$(mktemp)
    "$root_dir/gradlew" -p "$root_dir" "$@" >"$out" 2>&1
    local gradle_status=$?
    if [ "$gradle_status" -ne 0 ]; then
        cat "$out"
        echo "--- $label FAILED (exit $gradle_status) ---"
        failed=true
    else
        grep -E "BUILD|FAILED|dependency violations|spotless|checkstyle|violations" "$out" || true
    fi
    rm -f "$out"
}

if needs_java_lint; then
    run_gradle_check "Spotless (formatting)" spotlessApply

    echo ""
    run_gradle_check "Checkstyle (conventions)" checkstyleMain checkstyleTest

    # ASM-based tools (Forbidden-APIs, Modernizer, SpotBugs) cannot parse Java 25
    # class files yet — their bundled ASM lags JDK releases. Plugins stay applied in
    # build.gradle so the configuration surface is captured, but the tasks are skipped
    # here until upstream catches up. Re-enable each line as its plugin gains Java 25
    # support, and verify with: ./gradlew <task>.
     run_gradle_check "Forbidden-APIs (banned signatures)" forbiddenApisMain forbiddenApisTest
     run_gradle_check "Modernizer (legacy idioms)" modernizer
     run_gradle_check "SpotBugs + FindSecBugs (bytecode bug + security scan)" spotbugsMain spotbugsTest

    echo ""
    run_gradle_check "PMD (design smells / complexity)" pmdMain pmdTest

    echo ""
    run_gradle_check "ErrorProne + NullAway (compile-time checks)" compileJava compileTestJava

    echo ""
    run_gradle_check "Build Health (dependency analysis)" buildHealth
    health_report="$root_dir/build/reports/dependency-analysis/build-health-report.txt"
    if [ -s "$health_report" ]; then
        echo "--- build-health-report.txt ---"
        cat "$health_report"
        failed=true
    fi
else
    echo "=== Spotless / Checkstyle / Build Health: skipped (no Java or build.gradle changes) ==="
fi

echo ""
echo "=== Gradle version check ==="
if ! bash "$root_dir/scripts/check-gradle-versions.sh"; then
    failed=true
fi

if [ "$strict" = true ] && [ "$failed" = true ]; then
    echo ""
    echo "lint.sh --strict: one or more checks failed — fix before finishing."
    exit 1
fi

exit 0
