#!/usr/bin/env bash
# ============================================================================
# verify.sh — single-command project verification.
#
# Runs:
#   1. scripts/new-provider.sh --validate     (channel-id registry drift check)
#   2. rm -rf ./data && mvn clean test        (full reset + tests)
#   3. mvn test                               (idempotency check — every seed
#                                              must be a no-op on second boot)
#
# Exits non-zero on the first failure. This is the canonical
# "is this branch ready to merge?" command.
# ============================================================================

set -euo pipefail

REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$REPO_ROOT"

echo "==> [1/3] Registry consistency"
bash "$REPO_ROOT/scripts/new-provider.sh" --validate

echo
echo "==> [2/3] Clean test (full reset)"
rm -rf ./data
mvn clean test

echo
echo "==> [3/3] Idempotency (re-run mvn test, every seed must be a no-op)"
mvn test

echo
echo "✓ verify.sh — all checks passed."
