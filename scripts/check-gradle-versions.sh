#!/usr/bin/env bash
#
# Detects hardcoded versions in build.gradle files.
# All versions must be declared in gradle/libs.versions.toml — tool versions
# (checkstyle/pmd/spotbugs/jacoco) via libs.versions.<name>.get().
# The single exemption: Gradle PLUGIN versions in settings.gradle pluginManagement
# (this script only scans build.gradle files, so that exemption falls out naturally).
#

set -euo pipefail

root_dir="$(cd "$(dirname "$0")/.." && pwd)"
exit_code=0

while IFS= read -r -d '' file; do
    # Look for common version patterns:
    #   - 'group:artifact:1.2.3' dependency coordinates
    #   - toolVersion = '1.2.3'  (checkstyle/pmd/spotbugs/jacoco blocks)
    # Exclude version catalog references (libs.*) and comments
    while IFS= read -r match; do
        if [ -n "$match" ]; then
            echo "ERROR: Hardcoded version in $file"
            echo "  $match"
            echo "  Use gradle/libs.versions.toml instead."
            echo ""
            exit_code=1
        fi
    done < <(grep -nE \
        "(['\"])[a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[0-9]+[^'\"]*\1|toolVersion[[:space:]]*=?[[:space:]]*['\"]" \
        "$file" \
        | grep -v '^\s*//' \
        | grep -v 'libs\.' \
        || true)

done < <(find "$root_dir" -name 'build.gradle' -not -path '*/build/*' -not -path '*/.gradle/*' -print0)

if [ $exit_code -eq 0 ]; then
    echo "OK: No hardcoded versions found in build.gradle files."
fi

exit $exit_code
