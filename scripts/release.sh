#!/bin/sh
# Publishes what is on origin/main as a new version on GitHub. Devices fetch it without a cable:
# helper settings > "Neue Version" (usually over TeamViewer).
#   scripts/release.sh            build and publish
#   scripts/release.sh --build    build only, to look at it first
# It builds from a fresh copy of origin/main, never from this folder: nothing unfinished or uncommitted gets out.
# Run it on the computer that installed the app on the devices. Android only takes an update that is signed with
# the same key, and that key is ~/.android/debug.keystore of this computer: keep a copy of it somewhere safe.
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
COPY="$ROOT/build/release"
cd "$ROOT"

git fetch --quiet origin main
N=$(git rev-list --count origin/main)
if [ "${1:-}" != "--build" ] && gh release view "v$N" >/dev/null 2>&1; then
  echo "Version $N is published already. Push something new first."; exit 1
fi

git worktree remove --force "$COPY" 2>/dev/null || true
git worktree add --quiet --detach "$COPY" origin/main
trap 'git -C "$ROOT" worktree remove --force "$COPY" 2>/dev/null || true' EXIT
[ ! -f "$ROOT/local.properties" ] || cp "$ROOT/local.properties" "$COPY/"
(cd "$COPY" && ./gradlew --quiet testDebugUnitTest assembleDebug)

APK="$ROOT/build/einfach-start-$N.apk"
cp "$COPY/app/build/outputs/apk/debug/app-debug.apk" "$APK"
echo "Built version $N: $APK ($(($(wc -c <"$APK") / 1000000)) MB)"
SIGNER=$(ls "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/*/apksigner 2>/dev/null | tail -1)
[ -z "$SIGNER" ] || "$SIGNER" verify --print-certs "$APK" | grep "SHA-256" | head -1
[ "${1:-}" != "--build" ] || exit 0

# What changed, in the words of the commits; they are public already, and checked once more.
LAST=$(gh release list --limit 1 --json tagName --jq '.[0].tagName // empty')
BASE=$(git rev-list -n 1 "$LAST" 2>/dev/null || true)
NOTES="$ROOT/build/release-notes.txt"
if [ -n "$BASE" ]; then git log --format='- %s' "$BASE..origin/main" >"$NOTES"; else echo "First published version." >"$NOTES"; fi
scripts/check-privacy.sh --text <"$NOTES"
gh release create "v$N" "$APK" --target "$(git rev-parse origin/main)" --title "Version $N" --notes-file "$NOTES"
rm -f "$NOTES"
echo "Published. On the device: helper settings > \"Neue Version\" > \"Nach neuer Version suchen\"."
