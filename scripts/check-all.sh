#!/usr/bin/env bash
# Unified local verification & bug-finder runner for morphe-google-photos.
#
# Usage:
#   ./scripts/check-all.sh           # Fast suites + Gradle tests + Lint + buildAndroid (default)
#   ./scripts/check-all.sh --quick   # Pure-JDK runtime tests & AST bug finder only (~15s)
#   ./scripts/check-all.sh --latest  # Fast + verify-bindings.sh --latest against newest stock APK
#   ./scripts/check-all.sh --full    # Fast + verify-bindings.sh across all stock APKs

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="default"
GRADLE_OFFLINE="${GRADLE_OFFLINE:---offline}"

case "${1:-}" in
    --quick) MODE="quick" ;;
    --latest) MODE="latest" ;;
    --full) MODE="full" ;;
    "") ;;
    *)
        echo "Usage: $0 [--quick|--latest|--full]" >&2
        exit 2
        ;;
esac

cd "$REPO_ROOT"

echo "=== [1/4] Security Regression Suite ==="
sh tests/security/run.sh

echo "=== [2/4] Fix & SQLite Timeline Suite ==="
sh tests/fixes/run.sh

echo "=== [3/4] Toolkit Export/Ledger/Flags Suite ==="
sh tests/toolkit/run.sh

echo "=== [4/4] Static AST & Repository Bug Finder ==="
sh tests/bugfinder/run.sh

if [[ "$MODE" == "quick" ]]; then
    echo
    echo "RESULT: QUICK CHECKS PASSED"
    exit 0
fi

echo "=== [5/6] Gradle Unit Tests, Lint & Build ==="
./gradlew :patches:test :patches:buildAndroid :extensions:shared:library:lintDebug $GRADLE_OFFLINE

if [[ "$MODE" == "latest" ]]; then
    echo "=== [6/6] Stock APK Binding Verification (Latest) ==="
    bash scripts/verify-bindings.sh --latest
elif [[ "$MODE" == "full" ]]; then
    echo "=== [6/6] Stock APK Binding Verification (All APKs) ==="
    bash scripts/verify-bindings.sh
fi

echo
echo "RESULT: ALL VERIFICATION CHECKS PASSED ($MODE)"
