#!/usr/bin/env python3
"""PostToolUse hook: inject matching .claude/rules/*.md after Write/Edit.

Claude Code loads a glob-scoped rule file when the agent READS a file matching its
`paths:` frontmatter. A brand-new file is usually Written without any prior read, so
the rules arrive late or never. This hook closes that gap: after every Write/Edit it
matches the target path against each rule file's globs and returns any not-yet-seen
rule content as `additionalContext`, so the agent can immediately verify (and fix)
what it just wrote and apply the rules to subsequent edits.

Dedupe: each rule file is injected at most once per session (marker files under the
system temp dir keyed by session_id), so repeated edits don't bloat the context.

Fails open: any error exits 0 with no output — a broken injector must never block
edits (the Stop-hook lint gate still catches rule violations).
"""

import json
import os
import re
import sys
import tempfile
from pathlib import Path


def parse_rule(text: str):
    """Return (paths, body) from a rule file with YAML-ish frontmatter."""
    lines = text.splitlines()
    if not lines or lines[0].strip() != "---":
        return [], text.strip()
    paths: list[str] = []
    body_start = len(lines)
    in_paths = False
    for i in range(1, len(lines)):
        stripped = lines[i].strip()
        if stripped == "---":
            body_start = i + 1
            break
        if stripped.startswith("paths:"):
            in_paths = True
            continue
        if in_paths:
            if stripped.startswith("- "):
                paths.append(stripped[2:].strip().strip("\"'"))
            elif stripped and not lines[i].startswith((" ", "\t")):
                in_paths = False
    return paths, "\n".join(lines[body_start:]).strip()


def glob_to_regex(pattern: str) -> str:
    """Gitignore-style glob → regex. '**/' spans zero or more directories (fnmatch
    cannot express that — '**/model/**/*.java' must match 'model/Account.java' too);
    '*' and '?' stay within one path segment."""
    out = []
    i = 0
    special = ".^$+{}[]()|\\"
    while i < len(pattern):
        char = pattern[i]
        if char == "*":
            if pattern[i : i + 3] == "**/":
                out.append("(?:[^/]+/)*")
                i += 3
            elif pattern[i : i + 2] == "**":
                out.append(".*")
                i += 2
            else:
                out.append("[^/]*")
                i += 1
        elif char == "?":
            out.append("[^/]")
            i += 1
        else:
            out.append("\\" + char if char in special else char)
            i += 1
    return "^" + "".join(out) + "$"


def glob_match(rel_path: str, pattern: str) -> bool:
    return re.match(glob_to_regex(pattern), rel_path) is not None


def main() -> None:
    data = json.load(sys.stdin)
    tool_input = data.get("tool_input") or {}
    file_path = tool_input.get("file_path")
    if not file_path:
        return

    project_dir = os.environ.get("CLAUDE_PROJECT_DIR") or os.getcwd()
    rules_dir = Path(project_dir) / ".claude" / "rules"
    if not rules_dir.is_dir():
        return

    rel_path = os.path.relpath(os.path.abspath(file_path), project_dir)
    if rel_path.startswith(".."):  # outside the project — no rules apply
        return

    session_id = str(data.get("session_id") or "global")
    state_dir = Path(tempfile.gettempdir()) / f"claude-rules-injector-{session_id}"
    state_dir.mkdir(parents=True, exist_ok=True)

    blocks: list[str] = []
    for rule_file in sorted(rules_dir.glob("*.md")):
        if rule_file.name == "README.md":
            continue
        paths, body = parse_rule(rule_file.read_text(encoding="utf-8"))
        if not any(glob_match(rel_path, p) for p in paths):
            continue
        marker = state_dir / rule_file.name
        if marker.exists():
            continue  # already injected this session
        marker.touch()
        blocks.append(
            f"## Project rules: .claude/rules/{rule_file.name} "
            f"(matched {rel_path})\n\n{body}"
        )

    if blocks:
        context = (
            "The file just written matches glob-scoped project rules that were not "
            "yet loaded in this session. Verify the file you just wrote against them "
            "and fix any violation now; apply them to all further edits.\n\n"
            + "\n\n---\n\n".join(blocks)
        )
        print(
            json.dumps(
                {
                    "hookSpecificOutput": {
                        "hookEventName": "PostToolUse",
                        "additionalContext": context,
                    }
                }
            )
        )


if __name__ == "__main__":
    try:
        main()
    except Exception:  # noqa: BLE001 — fail open, never block the edit
        sys.exit(0)
