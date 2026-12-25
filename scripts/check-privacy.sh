#!/usr/bin/env bash
# Privacy and secret sweep. This repository is public, and the app runs on the devices of real people: nothing that
# identifies them, their families, a device, a line or an account may be committed, test data included.
# Runs in the git hooks (scripts/install-hooks.sh) and in CI.
#
#   scripts/check-privacy.sh                      tracked files in the working tree
#   scripts/check-privacy.sh --staged             lines added in the index (pre-commit)
#   scripts/check-privacy.sh --commits <rev...>   authors, messages and added lines of commits (pre-push, CI),
#                                                 for example origin/main..HEAD
#   scripts/check-privacy.sh --text               text from stdin (titles and descriptions on GitHub)
#
# Two kinds of checks:
# - patterns below: keys, serials, network addresses, home folders, real email addresses;
# - the private denylist, which is never committed: one case-insensitive extended regex per line (names, towns,
#   telephone numbers, serials), read from .git/info/privacy-denylist and from EINFACH_PRIVACY_DENYLIST (in CI the
#   secret PRIVACY_DENYLIST). Its hits print only file and line, never the text, so logs stay clean.
#
# Pictures are checked by path only: look at every screenshot before committing it.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

MODE=tree
case "${1:-}" in
  --staged) MODE=staged ;;
  --text) MODE=text ;;
  --commits) MODE=commits; shift; [[ $# -gt 0 ]] || { echo "usage: $0 --commits <rev...>" >&2; exit 2; } ;;
  "") ;;
  *) echo "usage: $0 [--staged | --commits <rev...> | --text]" >&2; exit 2 ;;
esac

# Files that contain the patterns themselves, and unchanged work of others (word list, noise model, article view, licences).
SKIPPED='^(scripts/check-privacy\.sh|\.githooks/.*|LICENSE|docs/font-license\.txt|app/src/main/assets/words/de\.txt|app/src/main/assets/reader/.*|app/src/main/cpp/rnnoise/.*|gradlew)$'

# A unified diff as "file:line:text" records of its added lines.
added_lines() {
  awk '
    /^\+\+\+ / { file = substr($0, 7); next }
    /^@@/ { split($3, a, ","); line = substr(a[1], 2) + 0; next }
    /^\+/ { if (file != "" && file != "dev/null") print file ":" line ":" substr($0, 2); line++; next }
    /^ / { line++ }
  '
}

scan_input() {
  case "$MODE" in
    text) awk '{ print "text:" NR ":" $0 }' ;;
    tree)
      git ls-files | sed 's/^/path:0:/'
      git grep -I -n -e '' -- . ;;
    staged)
      git -c core.quotePath=false diff --cached --name-only --diff-filter=ACMRT | sed 's/^/path:0:/'
      git diff --cached --no-color -U0 --no-ext-diff | added_lines ;;
    commits)
      local sha
      for sha in $(git rev-list "$@"); do
        git log -1 --format=%B "$sha" | sed "s|^|message ${sha:0:10}:0:|"
        git -c core.quotePath=false diff-tree --root -m -r --no-commit-id --name-only --diff-filter=ACMRT "$sha" | sed "s/^/path ${sha:0:10}:0:/"
        git show -m --no-color -U0 --no-ext-diff --format= "$sha" | added_lines
      done ;;
  esac
}

INPUT=$(mktemp); CHECKED=$(mktemp); DENYLIST=$(mktemp)
trap 'rm -f "$INPUT" "$CHECKED" "$DENYLIST"' EXIT
if [[ "$MODE" == commits ]]; then scan_input "$@" > "$INPUT"; else scan_input > "$INPUT"; fi
awk -F: -v skip="$SKIPPED" '$1 !~ skip' "$INPUT" > "$CHECKED"

FAILED=0
fail() { echo "✗ $1" >&2; FAILED=1; }
places() { cut -d: -f1,2 | sort -u | sed 's/^/    /' >&2; }
found() { # name, extended regex
  local hits
  if hits=$(grep -E -e "$2" "$CHECKED"); then fail "$1"; echo "$hits" | places; fi
}

found "private key" 'BEGIN (OPENSSH |RSA |EC )?PRIVATE KEY'
found "key of a service (OpenRouter, Anthropic, OpenAI, GitHub, Google, Slack)" \
  'sk-or-v1-[0-9a-f]{12,}|sk-ant-[A-Za-z0-9_-]{12,}|sk-(proj-)?[A-Za-z0-9]{24,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{30,}|xox[bp]-[0-9A-Za-z-]{10,}'
found "likely token (three long parts joined by dots)" '[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}'
found "home folder of a person" '/Users/[A-Za-z]|/home/[a-z][a-z0-9_-]*/'
found "address in a home network" '(^|[^0-9.])192\.168\.[0-9]{1,3}\.[0-9]{1,3}'
found "hardware address (Bluetooth, Wi-Fi)" '(^|[^0-9A-Fa-f])([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}([^0-9A-Fa-f:]|$)'
found "TeamViewer ID" '[Tt]eam[Vv]iewer[^0-9]{0,24}[0-9]{3} ?[0-9]{3} ?[0-9]{3,4}'

# Serial of a Samsung device: 11 capitals and digits beginning with R, such as "adb devices" prints.
if hits=$(grep -E '(^|[^A-Za-z0-9_])R[0-9A-Z]{10}([^A-Za-z0-9_]|$)' "$CHECKED" | while IFS= read -r record; do
    text=${record#*:}; text=${text#*:}
    if grep -o -E '(^|[^A-Za-z0-9_])R[0-9A-Z]{10}([^A-Za-z0-9_]|$)' <<<"$text" | grep -q '[0-9]'; then echo "$record"; fi
  done) && [[ -n "$hits" ]]; then
  fail "serial of a device (write <serial>)"; echo "$hits" | places
fi

# Email addresses: only reserved example domains, GitHub's noreply addresses, and the few public ones this project needs
# (Telekom's sign-in for everybody, the co-author line of commits). Kotlin's this@Name is no address.
ADDRESS='(^|[^/:A-Za-z0-9._%+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}'
ALLOWED='@([A-Za-z0-9-]+\.)*(example\.(com|org|net)|example|invalid|test|localhost)$|@users\.noreply\.github\.com$|^(noreply|support)@github\.com$|^noreply@anthropic\.com$|^anonymous@t-online\.de$|^(this|super|return|break|continue)@|@tel\.t-online\.de$|\.(png|jpe?g|webp|svg|pdf)$'
hits=$(grep -E "$ADDRESS" "$CHECKED" | while IFS= read -r record; do
  text=${record#*:}; text=${text#*:}
  if grep -o -E "$ADDRESS" <<<"$text" | sed -E 's/^[^A-Za-z0-9._%+-]//' | grep -q -v -i -E "$ALLOWED"; then echo "$record"; fi
done || true)
if [[ -n "$hits" ]]; then fail "real email address (use name@example.org)"; echo "$hits" | places; fi

# The private denylist, and the name of this computer's account.
{
  file="$(git rev-parse --git-common-dir)/info/privacy-denylist"
  if [[ -f "$file" ]]; then cat "$file"; fi
  printf '%s\n' "${EINFACH_PRIVACY_DENYLIST:-}"
  if [[ -z "${CI:-}" ]]; then whoami; fi
} | sed -e 's/[[:space:]]*$//' | { grep -v -E '^(#|$)' || true; } > "$DENYLIST"
if [[ -s "$DENYLIST" ]]; then
  if hits=$(grep -i -E -f "$DENYLIST" "$CHECKED" 2>/dev/null); then
    fail "private denylist (text withheld)"
    echo "$hits" | cut -d: -f1,2 | sort -u | while IFS= read -r place; do
      if grep -q -i -E -f "$DENYLIST" <<<"$place"; then echo "    [place withheld]" >&2; else echo "    $place" >&2; fi
    done
  elif [[ $? -ne 1 ]]; then
    fail "the private denylist could not be applied (is every line a valid expression?)"
  fi
elif [[ -n "${CI:-}" ]]; then
  echo "! no private denylist (secret PRIVACY_DENYLIST): patterns only" >&2
fi

# Who made the commits: only GitHub's noreply addresses, so that no private address is published with them.
if [[ "$MODE" == commits ]]; then
  for sha in $(git rev-list "$@"); do
    for email in $(git log -1 --format='%ae %ce' "$sha"); do
      case "$email" in
        *@users.noreply.github.com|noreply@github.com) ;;
        *) fail "${sha:0:10}: author or committer is not a GitHub noreply address (git config user.email)" ;;
      esac
    done
  done
fi

# What must stay out of the repository altogether.
if [[ "$MODE" == tree ]]; then
  for local in CLAUDE.local.md AGENTS.local.md local.properties; do
    if git ls-files --error-unmatch "$local" >/dev/null 2>&1; then fail "$local is tracked; it must stay ignored"; fi
  done
  if hits=$(git ls-files | grep -E '(^|/)\.avd/|\.local\.json$|\.(apk|aab|jks|keystore|p12|pem)$|(^|/)(config-active|landline|openrouter-key)'); then
    fail "file that belongs to one installation"; echo "$hits" | sed 's/^/    /' >&2
  fi
fi

if [[ "$FAILED" -eq 0 ]]; then echo "✓ privacy checks passed ($MODE)"; fi
exit "$FAILED"
