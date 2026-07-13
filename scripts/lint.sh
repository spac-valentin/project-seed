#!/usr/bin/env bash
#
# End-of-turn quality gate. Runs every static analysis check through ONE Gradle
# invocation of the root `lintAll` task (Spotless check, Checkstyle, PMD,
# Forbidden-APIs, Modernizer, SpotBugs+FindSecBugs, ErrorProne+NullAway compile,
# ArchUnit convention tests, Build Health), plus the bash-side Gradle version check.
#
# Wired in .claude/settings.json:
#   - Stop, with --strict: exits non-zero if any check failed, which the Stop hook
#     uses to block turn completion until it's fixed.
# Don't run the individual Gradle tasks by hand as a substitute for this script; if a
# check is missing, add it to the `lintAll` task in the root build.gradle instead.
#
# Formatting: this script runs `spotlessCheck` and NEVER `spotlessApply`. A Stop hook
# must not mutate the working tree behind the agent's back (its file snapshots go
# stale and subsequent edits mis-anchor). On a formatting failure, run
#   ./gradlew spotlessApply
# yourself, review the diff, and finish the turn.
#
# Intentionally NOT run here: `./gradlew test` (Spring-context suites are too slow for
# a per-turn hook). ArchUnit IS run — it lives in its own `archTest` source set with no
# Spring context and finishes in seconds. Run the full test suite explicitly when
# verifying a change.
#
# Skips Gradle checks when no Java or build.gradle file has been modified (compared to
# HEAD), so doc-only edits do not trigger expensive Gradle tasks.
#
# Flags:
#   --force    Run all checks even when no Java/Gradle files are dirty.
#   --strict   Exit non-zero if any check fails. Without this flag, failures are
#              reported but the script still exits 0.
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
    # git diff --name-only HEAD: tracked changes (staged + unstaged) vs HEAD — handles
    # renames cleanly (outputs new name only, one path per line, no awk parsing needed).
    # git ls-files --others: untracked new files not yet staged.
    dirty=$(
        { git -C "$root_dir" diff --name-only HEAD 2>/dev/null; \
          git -C "$root_dir" ls-files --others --exclude-standard 2>/dev/null; } \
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
        grep -E "error:|FAILED|> Task|Exception|warning:" "$out" | head -80
        echo "--- $label FAILED (exit $gradle_status) ---"
        failed=true
    else
        grep -E "BUILD|FAILED|dependency violations|spotless|checkstyle|violations" "$out" || true
    fi
    rm -f "$out"
}

if needs_java_lint; then
    # --continue so a single run reports ALL failing checks, not just the first.
    run_gradle_check "lintAll (Spotless check / Checkstyle / PMD / Forbidden-APIs / Modernizer / SpotBugs / ErrorProne+NullAway / ArchUnit / Build Health)" \
        lintAll --continue

    health_report="$root_dir/build/reports/dependency-analysis/build-health-report.txt"
    if [ -s "$health_report" ]; then
        echo "--- build-health-report.txt ---"
        cat "$health_report"
        failed=true
    fi
else
    echo "=== lintAll: skipped (no Java or build.gradle changes) ==="
fi

echo ""
echo "=== Gradle version check ==="
if ! bash "$root_dir/scripts/check-gradle-versions.sh"; then
    failed=true
fi

if [ "$strict" = true ] && [ "$failed" = true ]; then
    echo ""
    echo "lint.sh --strict: one or more checks failed — fix before finishing."
    echo "(Formatting failures: run './gradlew spotlessApply' yourself — the hook only checks.)"
    exit 1
fi

exit 0
