#!/usr/bin/env bash
# Stage changes, generate a grouped summary commit message, and commit.
#
# Usage:
#   scripts/commit.sh                # stage all non-ignored changes + commit
#   scripts/commit.sh --staged       # commit only what is already staged
#   scripts/commit.sh --dry-run      # print the summary message, don't commit
#   scripts/commit.sh --push         # push after committing
#   scripts/commit.sh -m "subject"   # override the generated subject line
#
# Message body is always generated from the staged diff (areas, line counts,
# status mix, largest files).
set -euo pipefail

usage() {
  sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'
}

ADD=1
DRY_RUN=0
PUSH=0
SUBJECT=""

while [ $# -gt 0 ]; do
  case "$1" in
    --staged|--no-add) ADD=0; shift ;;
    -n|--dry-run) DRY_RUN=1; shift ;;
    --push) PUSH=1; shift ;;
    -m|--message)
      [ $# -ge 2 ] || { echo "error: $1 requires an argument" >&2; exit 2; }
      SUBJECT="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "error: unknown option: $1" >&2; usage >&2; exit 2 ;;
  esac
done

ROOT=$(git rev-parse --show-toplevel)
cd "$ROOT"

if [ "$ADD" -eq 1 ]; then
  git add -A
fi

if git diff --cached --quiet; then
  echo "Nothing staged to commit."
  exit 0
fi

MSG_FILE=$(mktemp)
trap 'rm -f "$MSG_FILE"' EXIT

COMMIT_SUBJECT="$SUBJECT" python3 - >"$MSG_FILE" <<'PY'
import collections
import os
import subprocess
import sys

def git(*args):
    return subprocess.check_output(["git", *args])

# --- collect staged changes -------------------------------------------------
raw_status = git("diff", "--cached", "--name-status", "-z").decode("utf-8", "replace")
tokens = raw_status.split("\0")
if tokens and tokens[-1] == "":
    tokens.pop()

changes = []  # (status, path)
i = 0
while i < len(tokens):
    status = tokens[i]
    i += 1
    if status[:1] in ("R", "C"):
        old, new = tokens[i], tokens[i + 1]
        i += 2
        changes.append((status[:1], new))
    else:
        changes.append((status[:1], tokens[i]))
        i += 1

# --- line stats per path (best effort; binary files have no numstat) --------
stats = {}
raw_num = git("diff", "--cached", "--numstat").decode("utf-8", "replace")
for line in raw_num.splitlines():
    parts = line.split("\t", 2)
    if len(parts) != 3:
        continue
    add_s, del_s, path = parts
    if " => " in path:
        # renamed path: "old => new" or "dir/{old => new}"
        if "{" in path and "}" in path:
            prefix, rest = path.split("{", 1)
            middle, suffix = rest.split("}", 1)
            old_part, new_part = middle.split(" => ", 1)
            path = prefix + new_part + suffix
        else:
            path = path.split(" => ", 1)[1]
    try:
        adds, dels = int(add_s), int(del_s)
    except ValueError:
        adds = dels = 0  # binary
    stats[path] = (adds, dels)

def area_for(path):
    if path.startswith("src/main/java/bf/"):
        rest = path[len("src/main/java/bf/"):].split("/")
        return "java/" + rest[0] if len(rest) > 1 else "java"
    if path.startswith("src/main/java/"):
        return "java"
    if path.startswith("src/main/resources/"):
        rest = path[len("src/main/resources/"):].split("/")
        return "resources/" + rest[0] if len(rest) > 1 else "resources"
    if path.startswith("src/"):
        return "src"
    if path.startswith("scripts/"):
        return "scripts"
    if path.startswith("docs/"):
        return "docs"
    if path.startswith("ledger/"):
        return "ledger"
    if path.startswith("lib/"):
        return "lib"
    if path.startswith("download_reports/"):
        return "download_reports"
    if path.startswith("observe_"):
        return "observe"
    return path.split("/")[0] if "/" in path else "root"

areas = collections.defaultdict(lambda: {"files": 0, "adds": 0, "dels": 0})
total_add = total_del = 0
status_counts = collections.Counter()

for status, path in changes:
    a = area_for(path)
    adds, dels = stats.get(path, (0, 0))
    areas[a]["files"] += 1
    areas[a]["adds"] += adds
    areas[a]["dels"] += dels
    total_add += adds
    total_del += dels
    status_counts[status] += 1

# --- build subject ----------------------------------------------------------
status_words = {
    "A": "added", "M": "modified", "D": "deleted", "R": "renamed",
    "C": "copied", "T": "type-changed", "U": "unmerged",
}

override = os.environ.get("COMMIT_SUBJECT", "").strip()
if override:
    subject = override
else:
    if status_counts and status_counts.keys() <= {"A"}:
        verb = "Add"
    elif status_counts and status_counts.keys() <= {"D"}:
        verb = "Remove"
    else:
        verb = "Update"

    if len(changes) <= 3:
        names = ", ".join(p for _, p in changes)
        subject = f"{verb} {names}"
        if len(subject) > 72:
            subject = f"{verb} {len(changes)} files"
    else:
        ranked = sorted(areas.items(), key=lambda kv: (-kv[1]["files"], kv[0]))
        names = [name for name, _ in ranked]
        shown = []
        for idx, name in enumerate(names):
            trial = shown + [name]
            remaining = len(names) - len(trial)
            candidate = f"{verb} {len(changes)} files across " + ", ".join(trial)
            if remaining > 0:
                candidate += f" and {remaining} more area" + ("s" if remaining > 1 else "")
            if len(candidate) <= 72:
                shown = trial
            else:
                break
        if shown:
            subject = f"{verb} {len(changes)} files across " + ", ".join(shown)
            remaining = len(names) - len(shown)
            if remaining > 0:
                subject += f" and {remaining} more area" + ("s" if remaining > 1 else "")
        else:
            subject = f"{verb} {len(changes)} files across {len(names)} areas"
    if len(subject) > 72:
        subject = subject[:69].rstrip() + "..."

# --- build body -------------------------------------------------------------
lines = [subject, ""]
lines.append("Summary:")
lines.append(f"- {len(changes)} files changed, +{total_add} / -{total_del}")
mix = ", ".join(
    f"{status_counts[s]} {status_words.get(s, s)}"
    for s in sorted(status_counts)
    if status_counts[s]
)
lines.append(f"- {mix}")

lines.append("")
lines.append("Areas:")
for name, info in sorted(areas.items(), key=lambda kv: (-kv[1]["files"], kv[0])):
    lines.append(
        f"- {name}: {info['files']} file" + ("s" if info["files"] != 1 else "")
        + f" (+{info['adds']} / -{info['dels']})"
    )

if len(changes) <= 25:
    lines.append("")
    lines.append("Files:")
    for status, path in sorted(changes, key=lambda c: c[1]):
        lines.append(f"- {status} {path}")
else:
    churn = sorted(
        ((stats.get(path, (0, 0))[0] + stats.get(path, (0, 0))[1], path) for _, path in changes),
        reverse=True,
    )
    top_churn = [(c, p) for c, p in churn if c > 0][:10]
    if top_churn:
        lines.append("")
        lines.append("Largest changes:")
        for _, path in top_churn:
            adds, dels = stats.get(path, (0, 0))
            lines.append(f"- {path} (+{adds} / -{dels})")

sys.stdout.write("\n".join(lines) + "\n")
PY

echo "----- commit message -----"
cat "$MSG_FILE"
echo "--------------------------"

if [ "$DRY_RUN" -eq 1 ]; then
  echo "(dry run: not committing)"
  exit 0
fi

git commit -F "$MSG_FILE"

if [ "$PUSH" -eq 1 ]; then
  git push
fi
