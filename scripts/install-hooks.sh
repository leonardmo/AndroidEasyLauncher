#!/usr/bin/env bash
# Installs the git hooks that keep private data out of this public repository. Run it once after cloning, and again
# when .githooks/ or scripts/check-privacy.sh changed. The hooks live in the shared git folder, so they also guard
# other worktrees and older branches.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
common="$(cd "$(git rev-parse --git-common-dir)" && pwd)"
to="$common/einfach-hooks"

mkdir -p "$to" "$common/info"
cp "$root"/.githooks/* "$root/scripts/check-privacy.sh" "$to/"
chmod +x "$to"/*
git config core.hooksPath "$to"

denylist="$common/info/privacy-denylist"
if [[ ! -f "$denylist" ]]; then
  cat > "$denylist" <<'TEMPLATE'
# Private denylist for scripts/check-privacy.sh. Never committed.
# One case-insensitive extended regex per line: names of the people the devices belong to and of their family,
# towns, telephone numbers, serials, your own name and addresses. Example: (^|[^a-z])musterstadt([^a-z]|$)
TEMPLATE
  echo "Created $denylist: write the private names, towns and numbers into it."
fi
case "$(git config user.email || true)" in
  *@users.noreply.github.com) ;;
  *) echo "Commits need your GitHub noreply address (github.com > Settings > Emails), for this repository only:"
     echo "  git config user.name <login>; git config user.email <id>+<login>@users.noreply.github.com" ;;
esac
echo "Hooks installed in $to"
