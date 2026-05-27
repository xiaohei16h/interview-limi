#!/usr/bin/env bash
# ============================================================================
# test-scaffold.sh — self-test for scripts/new-provider.sh.
#
# Why this exists: new-provider.sh is the AI-friendliness contract surface
# for this repo. If a refactor silently breaks it (e.g. template token rename,
# strip rule typo, regex drift), every future AI agent that tries to add a
# carrier hits a cryptic failure. This script proves the scaffold tool itself
# still works end-to-end:
#
#   Pattern B path: --dry-run → scaffold → mvn test → rollback → registry clean
#   Pattern C path: --dry-run → scaffold → mvn test → rollback → registry clean
#   Plus: --list, --validate, --code auto-derive, --pattern A scaffold.
#
# Designed to be cheap (~30s) so it can run on every PR. Run it before any
# change to scripts/new-provider.sh or to anything in provider/_template*/.
#
# USAGE
#   scripts/test-scaffold.sh
#
# Non-zero exit on first failure. On success, prints "✓ scaffold self-test
# passed". Always cleans up its scaffolded artifacts even on failure.
# ============================================================================

set -euo pipefail

REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$REPO_ROOT"

# Provider slugs we use as throwaways. Picked to never collide with real
# carriers and to be obvious garbage in `git status` if cleanup fails.
SLUG_A="zztest_a"
SLUG_B="zztest_b"
SLUG_C="zztest_c"
SLUG_JP="zztest_jp"
SLUG_FAIL="zztest_fail"
SLUG_COMPILE="zztest_compile"

cleanup() {
    # Best-effort rollback — every step idempotent. Runs on EXIT so we leave
    # the repo clean even if a mid-test assertion fails.
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_A"
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_B"
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_C"
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_JP"
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_FAIL"
    rm -rf "src/main/java/com/example/logistics/provider/$SLUG_COMPILE"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_A")ProviderIntegrationTest.java"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_B")ProviderIntegrationTest.java"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_C")ProviderIntegrationTest.java"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_JP")ProviderIntegrationTest.java"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_FAIL")ProviderIntegrationTest.java"
    rm -f  "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_COMPILE")ProviderIntegrationTest.java"

    # Strip auto-inserted LogisticsChannelIds constants. Use ERE (-E) so
    # `[0-9]+` works on both BSD and GNU sed — basic regex's `\+` is a GNU
    # extension that silently fails to match on macOS. Pattern class now [ABC]
    # since Pattern A also scaffolds via scripts/new-provider.sh.
    local ids_file="src/main/java/com/example/logistics/provider/LogisticsChannelIds.java"
    local code_a code_b code_c code_jp code_fail code_compile
    code_a=$(slug_to_code "$SLUG_A")
    code_b=$(slug_to_code "$SLUG_B")
    code_c=$(slug_to_code "$SLUG_C")
    code_jp=$(slug_to_code "$SLUG_JP")
    code_fail=$(slug_to_code "$SLUG_FAIL")
    code_compile=$(slug_to_code "$SLUG_COMPILE")
    if [[ -f "$ids_file" ]]; then
        sed -i.bak -E \
            -e "/\/\\*\\* ${code_a} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_a} = [0-9]+L;/d" \
            -e "/\/\\*\\* ${code_b} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_b} = [0-9]+L;/d" \
            -e "/\/\\*\\* ${code_c} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_c} = [0-9]+L;/d" \
            -e "/\/\\*\\* ${code_jp} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_jp} = [0-9]+L;/d" \
            -e "/\/\\*\\* ${code_fail} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_fail} = [0-9]+L;/d" \
            -e "/\/\\*\\* ${code_compile} — pattern [ABC], scaffolded by scripts\/new-provider\\.sh\\. \\*\//d" \
            -e "/public static final long ${code_compile} = [0-9]+L;/d" \
            "$ids_file"
        # Collapse any double-blank-line the deletion left.
        awk 'BEGIN{prev=""} { if ($0=="" && prev=="") next; print; prev=$0 }' \
            "$ids_file" > "$ids_file.tmp" && mv "$ids_file.tmp" "$ids_file"
        rm -f "$ids_file.bak"
    fi

    # Strip auto-inserted AGENTS.md rows.
    local agents_file="src/main/java/com/example/logistics/provider/AGENTS.md"
    if [[ -f "$agents_file" ]]; then
        sed -i.bak -E \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_a}\` \|/d" \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_b}\` \|/d" \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_c}\` \|/d" \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_jp}\` \|/d" \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_fail}\` \|/d" \
            -e "/^\| [0-9]+ \| \`LogisticsChannelIds\.${code_compile}\` \|/d" \
            "$agents_file"
        rm -f "$agents_file.bak"
    fi

    # Strip auto-inserted yml blocks (Pattern C only).
    for yml in src/main/resources/application.yml src/test/resources/application-test.yml; do
        [[ -f "$yml" ]] || continue
        for s in "$SLUG_C" "$SLUG_JP" "$SLUG_FAIL" "$SLUG_COMPILE"; do
            awk -v slug="$s" '
                $0 == "  " slug ":" { skip=1; next }
                skip && /^    / { next }
                skip { skip=0 }
                { print }
            ' "$yml" > "$yml.tmp" && mv "$yml.tmp" "$yml"
        done
    done
}
trap cleanup EXIT

# Helpers — keep them tiny, no awk gymnastics required at call site.
slug_to_camel() {
    awk -v s="$1" 'BEGIN{
        n=split(s,p,"_"); out="";
        for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) substr(p[i],2);
        print out
    }'
}
slug_to_code() { echo "$1" | tr '[:lower:]' '[:upper:]'; }

fail() { echo "✗ $*" >&2; exit 1; }
pass() { echo "  ✓ $*"; }

# ---- Test 1: --list works and exits 0 -------------------------------------
echo "==> [1/16] --list"
bash scripts/new-provider.sh --list >/dev/null || fail "--list failed"
pass "--list returns 0"

# ---- Test 1b: --list --json emits parseable JSON --------------------------
echo "==> [2/16] --list --json"
LIST_JSON=$(bash scripts/new-provider.sh --list --json)
echo "$LIST_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert "carriers" in d, "missing carriers key"
assert "nextFreeChannelId" in d, "missing nextFreeChannelId key"
assert len(d["carriers"]) >= 1, "no carriers in list"
# Survey enrichment: every carrier must carry trackingPrefix (nullable) +
# countryCount (int), so an agent can read the registry table without
# looping --info per carrier.
required = {"channelId", "constant", "pattern", "providerClass", "package", "packagePresent", "trackingPrefix", "countryCount"}
for i, c in enumerate(d["carriers"]):
    missing = required - set(c.keys())
    assert not missing, "carrier #" + str(i) + " (" + str(c.get("constant")) + ") missing keys: " + str(missing)
    assert c["trackingPrefix"] is None or isinstance(c["trackingPrefix"], str), \
        "trackingPrefix must be null or string for " + c["constant"]
    assert isinstance(c["countryCount"], int) and c["countryCount"] >= 0, \
        "countryCount must be non-negative int for " + c["constant"]
# FEDEX (always registered, well-known shape) — pin its enrichment shape.
fedex = next(c for c in d["carriers"] if c["constant"] == "FEDEX")
assert fedex["trackingPrefix"] == "FX", "FEDEX trackingPrefix must be FX; got " + str(fedex["trackingPrefix"])
assert fedex["countryCount"] >= 5, "FEDEX countryCount must be >=5; got " + str(fedex["countryCount"])
' || fail "--list --json invalid or missing enriched keys"
pass "--list --json is valid JSON with required keys (incl. trackingPrefix + countryCount)"

# ---- Test 1c: --info <slug> + --info --json -------------------------------
echo "==> [3/16] --info FEDEX (text + JSON)"
# Capture first so `grep -q` cannot SIGPIPE the upstream pipeline and trip pipefail.
INFO_TEXT=$(bash scripts/new-provider.sh --info FEDEX)
echo "$INFO_TEXT" | grep -q "channelId 4" \
    || fail "--info FEDEX text output missing 'channelId 4'"
INFO_JSON=$(bash scripts/new-provider.sh --info fedex --json)
echo "$INFO_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
cid = d["channelId"]; pat = d["pattern"]; pc = d["providerCode"]
assert cid == 4, "expected channelId=4, got " + str(cid)
assert pat == "C", "expected pattern=C, got " + str(pat)
assert pc == "FEDEX", "expected providerCode=FEDEX, got " + str(pc)
assert "US" in d["supportedCountries"], "FedEx must list US"
assert d["hasFakeClient"] is True, "FedEx fake client must be present"
' || fail "--info fedex --json failed schema check"
# Reject unknown slugs with non-zero exit.
if bash scripts/new-provider.sh --info zzz_nonexistent 2>/dev/null; then
    fail "--info should reject unknown slug with non-zero exit"
fi
pass "--info text+JSON pin Fedex; unknown slug rejected"

# ---- Test 2: --validate works on a clean repo -----------------------------
# Three concerns pinned at once:
#   (a) registry drift between LogisticsChannelIds.java and AGENTS.md must
#       fail (exit 1). Clean baseline passes by definition.
#   (b) Baseline must emit NO tracking-prefix warnings (the YT/YT collision
#       between YTO and Yamato was resolved in a98faba — Round 9 — and the
#       baseline has stayed clean since).
#   (c) Synthetic collision: scaffold a temporary Pattern B carrier whose
#       --tracking-prefix matches an existing carrier (we use "CN" which
#       collides with ChinaPost). --validate must emit a ⚠ stderr warning
#       and STILL exit 0 (collisions are advisory, not blocking).
echo "==> [4/16] --validate (initial state + synthetic collision)"
VALIDATE_STDERR=$(bash scripts/new-provider.sh --validate 2>&1 >/dev/null) || fail "--validate failed on clean repo"
echo "$VALIDATE_STDERR" | grep -qE 'tracking-prefix.*shared by' \
    && fail "baseline must not emit prefix-collision warnings; stderr was: $VALIDATE_STDERR"
# Synthetic collision: scaffold a Pattern B with --tracking-prefix CN
# (ChinaPost owns CN). cleanup() trap already covers this slug.
SLUG_COLLIDE="$SLUG_JP"  # reuse the existing throwaway slug; cleanup handles it
bash scripts/new-provider.sh --name "$SLUG_COLLIDE" --pattern B --country US \
    --tracking-prefix CN >/dev/null \
    || fail "synthetic-collision scaffold (Pattern B, prefix=CN) failed"
COLLIDE_STDERR=$(bash scripts/new-provider.sh --validate 2>&1 >/dev/null)
COLLIDE_EXIT=$?
[[ "$COLLIDE_EXIT" == "0" ]] \
    || fail "--validate must exit 0 even with a prefix collision (advisory, not blocking); exit=$COLLIDE_EXIT"
echo "$COLLIDE_STDERR" | grep -qE 'tracking-prefix "CN" is shared by .*(CHINA_POST|'"$(slug_to_code "$SLUG_COLLIDE")"')' \
    || fail "--validate must warn on the synthetic CN collision (ChinaPost + $SLUG_COLLIDE); stderr was: $COLLIDE_STDERR"
bash scripts/new-provider.sh --remove "$SLUG_COLLIDE" >/dev/null \
    || fail "synthetic-collision rollback failed"
# After rollback, baseline must be clean again.
POST_STDERR=$(bash scripts/new-provider.sh --validate 2>&1 >/dev/null) || fail "post-rollback --validate failed"
echo "$POST_STDERR" | grep -qE 'tracking-prefix.*shared by' \
    && fail "post-rollback baseline must be clean of prefix warnings; stderr was: $POST_STDERR"
pass "--validate clean baseline + synthetic CN collision warns + rollback restores clean state"

# ---- Test 2b: --ready --all on clean baseline -----------------------------
# Pins the "repo is shippable" contract: every carrier todosOk, validateOk,
# testAllOk, and allReady=true on the baseline. Regression in any carrier's
# customization (e.g. someone leaves a TODO in ARAMEX/YTO/JT again) fails
# this test before the more expensive Pattern B/C scaffold paths run.
echo "==> [5/16] --ready --all --json (baseline must be shippable)"
RA_JSON=$(bash scripts/new-provider.sh --ready --all --json) \
    || fail "--ready --all exited non-zero on clean baseline"
echo "$RA_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["action"] == "ready-all"
assert d["validateOk"] is True, "baseline validate must pass"
assert d["testAllOk"] is True, "baseline full mvn test must pass"
assert d["allReady"] is True, "baseline allReady must be True (no carrier may carry TODOs)"
assert len(d["carriers"]) >= 7, "expected ≥7 registered carriers"
for c in d["carriers"]:
    assert c["todosOk"] is True, c["carrier"] + " has remaining TODOs"
' || fail "--ready --all --json baseline schema/values check failed"
pass "--ready --all reports allReady=true on baseline"

# ---- Test 3: --pattern A scaffold + verify + 0 TODOs ----------------------
# Pattern A is now first-class — scaffold via _template_pool/ produces a
# working pool-based carrier (appKey+appSecret auth, @EventListener seed) in
# one command. Pin: scaffolds, verifyPassed=true, lands at 0 TODOs.
echo "==> [6/16] --pattern A scaffold (auto --code, --verify, --json)"
bash scripts/new-provider.sh --name "$SLUG_A" --pattern A --country US,GB --tracking-prefix ZA \
    --verify --json > /tmp/test-scaffold-a.json 2> /tmp/test-scaffold-a.log \
    || { tail -30 /tmp/test-scaffold-a.log; fail "Pattern A scaffold+verify+json failed"; }
python3 -c '
import json
d = json.load(open("/tmp/test-scaffold-a.json"))
assert d["action"] == "scaffolded", "expected action=scaffolded"
assert d["pattern"] == "A"
assert d["verifyPassed"] is True, "verifyPassed must be true"
assert d["verifyExit"] == 0
assert len(d["files"]) == 2, "Pattern A must scaffold exactly 2 files (provider + test)"
assert d["ymlBlocks"] == [], "Pattern A must not emit yml blocks"
' || fail "Pattern A --json scaffold output failed schema check"
TODOS_A=$(bash scripts/new-provider.sh --todos "$SLUG_A" --json) || true
echo "$TODOS_A" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["count"] == 0, "Pattern A scaffold must leave 0 TODOs; got " + str(d["count"]) + ": " + str([t["text"] for t in d["todos"]])
' || fail "Pattern A TODO-count contract broken (expected 0)"
# Pin Pattern A introspection: --info must report the seeded country in
# supportedCountries (extracted from DEMO_COUNTRY/seedFeeRule rather than the
# Pattern-B/C-only SUPPORTED_COUNTRIES constant).
INFO_A=$(bash scripts/new-provider.sh --info "$SLUG_A" --json) || fail "--info on fresh Pattern A failed"
echo "$INFO_A" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["pattern"] == "A"
assert d["authShape"] == "appKey+appSecret", "Pattern A auth shape must be appKey+appSecret; got " + str(d["authShape"])
# Multi-country honest contract: scaffold seeded with --country US,GB must
# report BOTH in supportedCountries (declaration order from SUPPORTED_COUNTRIES).
assert d["supportedCountries"] == ["US", "GB"], "Pattern A --info must surface every --country value; got " + str(d["supportedCountries"])
assert d.get("trackingPrefix") == "ZA", "Pattern A --info must surface TRACKING_PREFIX constant; got " + str(d.get("trackingPrefix"))
assert d.get("apiKeyHeader") is None, "Pattern A has no HttpClient → apiKeyHeader must be null; got " + str(d.get("apiKeyHeader"))
' || fail "--info Pattern A contract broken (auth shape / supportedCountries / trackingPrefix / apiKeyHeader)"
# --ready on a fresh Pattern A scaffold must succeed: pool seed runs at boot,
# appKey+appSecret check matches the seed, weight-banded calcShipFee fires.
RDY_A=$(bash scripts/new-provider.sh --ready "$SLUG_A" --json 2>/dev/null) || true
echo "$RDY_A" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["ready"] is True, "Pattern A fresh scaffold has 0 TODOs + passing tests + validate ok — ready must be True; got " + str(d)
assert d["todosCount"] == 0
' || fail "--ready --json for fresh Pattern A scaffold did not return ready:true"
# Roll back so the next test starts from a clean state. cleanup() handles
# everything but call --remove explicitly so we exercise that path too.
bash scripts/new-provider.sh --remove "$SLUG_A" >/dev/null \
    || fail "--remove for Pattern A scaffold failed"
pass "Pattern A scaffolds + verify green + 0 TODOs + --ready true (was: refused)"

# ---- Test 4: --dry-run does not mutate ------------------------------------
echo "==> [7/16] --dry-run idempotency"
BEFORE_HASH=$(git status --porcelain | sort | shasum)
bash scripts/new-provider.sh --name "$SLUG_B" --pattern B --country US --dry-run >/dev/null \
    || fail "--dry-run for Pattern B failed"
bash scripts/new-provider.sh --name "$SLUG_C" --pattern C --country US --dry-run >/dev/null \
    || fail "--dry-run for Pattern C failed"
AFTER_HASH=$(git status --porcelain | sort | shasum)
[[ "$BEFORE_HASH" == "$AFTER_HASH" ]] \
    || fail "--dry-run mutated repo state — should be read-only"
pass "--dry-run is read-only"

# ---- Test 5: Pattern B scaffold + build -----------------------------------
echo "==> [8/16] Pattern B scaffold (auto --code, --verify)"
bash scripts/new-provider.sh --name "$SLUG_B" --pattern B --country US --tracking-prefix ZB --verify \
    > /tmp/test-scaffold-b.log 2>&1 \
    || { tail -30 /tmp/test-scaffold-b.log; fail "Pattern B scaffold+verify failed"; }
# Confirm --code was auto-derived: LogisticsChannelIds.java now has a constant
# named after the upper-cased slug (--code defaulted from --name).
grep -qE "public static final long $(slug_to_code "$SLUG_B") = [0-9]+L;" \
    src/main/java/com/example/logistics/provider/LogisticsChannelIds.java \
    || fail "auto-derived --code did not land in LogisticsChannelIds.java"

# While the Pattern B scaffold is live, exercise --todos against it. The
# scaffold strips substituted placeholders (CHANNEL_ID, TRACKING_PREFIX,
# auth-json literal, country) so the surviving TODOs must all be real
# placeholders an agent has to fill in (rate logic, tracking format, real
# carrier call). Pin the count so a strip-rule regression that resurrects
# stale TODOs (e.g. "must satisfy ZzEvbProvider#checkAuth against the
# channel seed" — already done by substitution) fails this test.
TODOS_JSON=$(bash scripts/new-provider.sh --todos "$SLUG_B" --json) || true
echo "$TODOS_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["count"] == 3, "Pattern B happy path must leave exactly 3 TODOs (tracking format, real carrier call, real rate lookup); got " + str(d["count"]) + ": " + str([t["text"] for t in d["todos"]])
assert len(d["todos"]) == d["count"], "todos[] length must match count"
for t in d["todos"]:
    for k in ("kind", "file", "line", "text"):
        assert k in t, "missing key " + k
# None of the surviving TODOs should be the auto-substituted-away "stale"
# kind — those mislead an agent into thinking work remains.
forbidden = ["must satisfy", "pick a country in", "match the prefix", "match " + "ZzEvb" + "Provider.CHANNEL_ID"]
for t in d["todos"]:
    for needle in forbidden:
        assert needle not in t["text"], "stale TODO survived strip: " + t["text"]
' || fail "--todos --json schema/count check failed for fresh Pattern B scaffold"
# Pattern B introspection: trackingPrefix comes from the inline
# `String tn = "ZB" + ThreadLocalRandom...` form (no TRACKING_PREFIX
# constant in the Pattern B template), apiKeyHeader stays null (no HttpClient).
INFO_B=$(bash scripts/new-provider.sh --info "$SLUG_B" --json) || fail "--info on Pattern B failed"
echo "$INFO_B" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d.get("trackingPrefix") == "ZB", "Pattern B --info must surface the inline tracking prefix; got " + str(d.get("trackingPrefix"))
assert d.get("apiKeyHeader") is None, "Pattern B has no HttpClient → apiKeyHeader must be null; got " + str(d.get("apiKeyHeader"))
' || fail "--info Pattern B contract broken (trackingPrefix / apiKeyHeader)"
# Regression pin for the Round-15 bug fixed in Round 20: when an agent edits
# Pattern B's tracking generator to insert String.format / digit-padding /
# any transform between the prefix literal and ThreadLocalRandom, tier-3 must
# still extract the prefix. The original regex required `+ ThreadLocalRandom`
# adjacent and silently dropped AMZL after Round 15 — pinning the
# format-agnostic shape here so a regex over-tightening regresses fast.
PROV_B="src/main/java/com/example/logistics/provider/$SLUG_B/$(slug_to_camel "$SLUG_B")Provider.java"
python3 - "$PROV_B" <<'PY' || fail "could not mutate Pattern B provider for regression"
import re, sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
new, n = re.subn(
    r'String tn = "ZB" \+ ThreadLocalRandom\.current\(\)\.nextLong\(10_000_000L, 100_000_000L\);',
    'String tn = "ZB" + String.format("%010d", ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));',
    s, count=1)
if n != 1:
    raise SystemExit("Pattern B template inline form changed; update this regression mutation")
p.write_text(new)
PY
INFO_B_REGRESSION=$(bash scripts/new-provider.sh --info "$SLUG_B" --json)
echo "$INFO_B_REGRESSION" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d.get("trackingPrefix") == "ZB", \
    "tier-3 prefix extraction must be format-agnostic (Round 15/20 regression); got " + str(d.get("trackingPrefix"))
' || fail "tier-3 extractor lost format-agnostic shape (AMZL-style String.format insertion)"
# Restore the original inline form so the rest of the suite sees a clean carrier.
python3 - "$PROV_B" <<'PY' || fail "could not restore Pattern B provider after regression"
import re, sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
p.write_text(re.sub(
    r'String tn = "ZB" \+ String\.format\("%010d", ThreadLocalRandom\.current\(\)\.nextLong\(1_000_000_000L, 10_000_000_000L\)\);',
    'String tn = "ZB" + ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L);',
    s, count=1))
PY
pass "Pattern B scaffold + verify green; --todos reports exactly 3 real placeholders; tier-3 stays format-agnostic"

# Roll back BEFORE Pattern C so id space doesn't drift mid-test.
cleanup
trap cleanup EXIT  # re-arm

# ---- Pattern C dry-run --json: schema check (no mutation) -----------------
DRY_JSON=$(bash scripts/new-provider.sh --name "$SLUG_C" --pattern C --country US,GB \
    --tracking-prefix ZC --dry-run --json) || fail "dry-run --json exited non-zero"
echo "$DRY_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["action"] == "plan", "expected action=plan, got " + d["action"]
assert d["applied"] is False, "dry-run must report applied=false"
assert d["pattern"] == "C"
assert len(d["files"]) == 6, "Pattern C must plan 6 files, got " + str(len(d["files"]))
assert len(d["ymlBlocks"]) == 2, "Pattern C must plan 2 yml blocks"
assert d["countries"] == ["US", "GB"]
' || fail "--dry-run --json schema check failed"

# ---- Test 6: Pattern C scaffold + build -----------------------------------
echo "==> [9/16] Pattern C scaffold (auto --code, --verify, --json)"
# Run scaffold with --json + --verify in one shot. JSON goes to stdout, verify
# log goes to stderr → /tmp/test-scaffold-c.log. The agent flow we're pinning:
# one command, one JSON document, verifyPassed=true on success.
bash scripts/new-provider.sh --name "$SLUG_C" --pattern C --country US,GB --tracking-prefix ZC \
    --verify --json > /tmp/test-scaffold-c.json 2> /tmp/test-scaffold-c.log \
    || { tail -30 /tmp/test-scaffold-c.log; fail "Pattern C scaffold+verify+json failed"; }
python3 -c '
import json
d = json.load(open("/tmp/test-scaffold-c.json"))
assert d["action"] == "scaffolded", "expected action=scaffolded"
assert d["pattern"] == "C"
assert d["verifyPassed"] is True, "verifyPassed must be true"
assert d["verifyExit"] == 0
assert len(d["files"]) == 6
assert len(d["ymlBlocks"]) == 2
assert d["nextCommand"].endswith("--todos '"$SLUG_C"'")
' || fail "Pattern C --json scaffold output failed schema check"
# Confirm yml blocks landed.
grep -q "^  $SLUG_C:$" src/main/resources/application.yml \
    || fail "Pattern C yml block missing from application.yml"
grep -q "^  $SLUG_C:$" src/test/resources/application-test.yml \
    || fail "Pattern C yml block missing from application-test.yml"
# Pattern C happy-path TODO contract: post de-template (commit adds
# auto-derived API_KEY_HEADER + base-url), a fresh Pattern C scaffold must
# leave 0 TODOs. Pattern B still leaves 3 (real placeholders); the
# "--ready blocks when TODOs > 0" contract is exercised below by injecting
# a TODO into the just-scaffolded provider class.
TODOS_C=$(bash scripts/new-provider.sh --todos "$SLUG_C" --json) || true
echo "$TODOS_C" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["count"] == 0, "Pattern C happy path must leave 0 TODOs (auto-derived header + base-url); got " + str(d["count"]) + ": " + str([t["text"] for t in d["todos"]])
assert d["todos"] == [], "todos[] must be empty when count == 0"
' || fail "Pattern C TODO-count contract broken (expected 0)"

# Scaffold JSON must surface apiKeyHeader so agents can introspect what was
# substituted in. Default is X-<Camel>-Api-Key.
SCAFFOLD_JSON=$(cat /tmp/test-scaffold-c.json)
echo "$SCAFFOLD_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert "apiKeyHeader" in d, "scaffold JSON must include apiKeyHeader for Pattern C"
assert d["apiKeyHeader"].startswith("X-"), "default apiKeyHeader must be X-<Camel>-Api-Key, got " + d["apiKeyHeader"]
assert d["apiKeyHeader"].endswith("-Api-Key")
' || fail "Pattern C scaffold JSON missing/malformed apiKeyHeader"
# Pattern C --info introspection: apiKeyHeader extracted from HttpClient,
# trackingPrefix from FakeClient. Both must round-trip the values the scaffold
# JSON reported, so an agent reading --info after-the-fact gets the same data
# the scaffold step printed.
INFO_C=$(bash scripts/new-provider.sh --info "$SLUG_C" --json) || fail "--info on Pattern C failed"
echo "$INFO_C" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d.get("trackingPrefix") == "ZC", "Pattern C --info trackingPrefix must round-trip from scaffold; got " + str(d.get("trackingPrefix"))
assert isinstance(d.get("apiKeyHeader"), str) and d["apiKeyHeader"].startswith("X-") and d["apiKeyHeader"].endswith("-Api-Key"), \
    "Pattern C --info apiKeyHeader must round-trip; got " + str(d.get("apiKeyHeader"))
' || fail "--info Pattern C contract broken (trackingPrefix / apiKeyHeader)"
pass "Pattern C scaffold + verify + --json green (yml blocks wired, 0 TODOs, apiKeyHeader derived)"

# ---- Test 8b: --quick-test + --ready against the just-scaffolded carrier --
# Pattern C now lands at 0 TODOs — fresh scaffold must report ready=true.
# Then we inject a fake TODO and re-run --ready to pin the inverse contract
# (ready=false when TODOs > 0). Both directions exercised in one block so a
# regression on either side is caught.
echo "==> [10/16] --quick-test + --ready on fresh scaffold"
QT_JSON=$(bash scripts/new-provider.sh --quick-test "$SLUG_C" --json 2>/dev/null) \
    || fail "--quick-test exited non-zero on green template"
echo "$QT_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["action"] == "quick-test"
assert d["passed"] is True, "fresh-template tests must pass"
assert d["exit"] == 0
' || fail "--quick-test --json schema check failed"

RDY_JSON=$(bash scripts/new-provider.sh --ready "$SLUG_C" --json 2>/dev/null) || true
echo "$RDY_JSON" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["action"] == "ready"
assert d["ready"] is True, "Pattern C fresh scaffold has 0 TODOs + passing tests + validate ok — ready must be True"
assert d["todosCount"] == 0, "Pattern C fresh scaffold lands at 0 TODOs"
assert d["testOk"] is True, "template test still passes"
assert d["validateOk"] is True
' || fail "--ready --json schema check on fresh scaffold failed (expected ready=true)"

# Inject a TODO to pin the inverse contract: --ready must report ready=false
# when TODOs > 0, even if tests + validate still pass.
CAMEL_C=$(slug_to_camel "$SLUG_C")
PROV_PATH="src/main/java/com/example/logistics/provider/$SLUG_C/${CAMEL_C}Provider.java"
[[ -f "$PROV_PATH" ]] || fail "expected scaffolded provider at $PROV_PATH for TODO injection"
# Append a synthetic TODO comment after the package line — safe location.
python3 -c "
import pathlib
p = pathlib.Path('$PROV_PATH')
s = p.read_text()
p.write_text(s.replace('package com.example.logistics.provider.$SLUG_C;',
                       'package com.example.logistics.provider.$SLUG_C;\n// TODO: synthetic marker for --ready=false contract test', 1))
"
RDY_INJECTED=$(bash scripts/new-provider.sh --ready "$SLUG_C" --json 2>/dev/null) || true
echo "$RDY_INJECTED" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["ready"] is False, "injected TODO must flip ready to False"
assert d["todosCount"] >= 1, "injected TODO must show up in todosCount"
' || fail "--ready did not flip to False after TODO injection"
# Remove the injected TODO so subsequent tests see a clean scaffold.
python3 -c "
import pathlib
p = pathlib.Path('$PROV_PATH')
p.write_text(p.read_text().replace('// TODO: synthetic marker for --ready=false contract test\n', '', 1))
"

# Did-you-mean: typo'd slug must exit non-zero AND emit a suggestion on stderr.
SUGGEST_ERR=$(bash scripts/new-provider.sh --info fdx 2>&1 1>/dev/null || true)
echo "$SUGGEST_ERR" | grep -q "did you mean" \
    || fail "--info fdx should suggest a closest match (got: $SUGGEST_ERR)"
echo "$SUGGEST_ERR" | grep -q "FEDEX" \
    || fail "--info fdx suggestion should include FEDEX"

# Audit fix: collapsed-package slug (chinapost) must derive Camel from the
# CONSTANT (CHINA_POST → ChinaPostProvider), not naive package title-casing
# (which would yield Chinapost → broken testClass).
CP_QT=$(bash scripts/new-provider.sh --quick-test chinapost --json 2>/dev/null || true)
echo "$CP_QT" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
# Pin: collapsed-package slug (chinapost) must derive Camel from the
# CONSTANT (CHINA_POST → ChinaPost), not naive package title-casing
# (which would yield Chinapost → broken testClass). Independent of
# whether the test file exists or not — testPresent moved to the
# Round 22 synthetic fixture below.
assert d["testClass"] == "ChinaPostProviderIntegrationTest", \
    "expected ChinaPostProviderIntegrationTest (constant-derived Camel), got " + d["testClass"]
' || fail "--quick-test chinapost: Camel derivation failed"

# Round 22 (a255526) closed the last carrier-without-integration-test gap.
# The original missing-test pre-check contract (exit=2 + testFilePresent=false)
# still needs to be pinned somewhere — synthesize the case by scaffolding a
# carrier, deleting its test file, then re-running --quick-test.
MISSING_TEST_SLUG="$SLUG_FAIL"  # reuse throwaway slug; cleanup() trap covers it
bash scripts/new-provider.sh --name "$MISSING_TEST_SLUG" --pattern C --country US \
    --tracking-prefix ZX >/dev/null \
    || fail "missing-test-precheck scaffold (Pattern C, prefix=ZX) failed"
rm -f "src/test/java/com/example/logistics/$(slug_to_camel "$MISSING_TEST_SLUG")ProviderIntegrationTest.java"
MISSING_QT=$(bash scripts/new-provider.sh --quick-test "$MISSING_TEST_SLUG" --json 2>/dev/null || true)
echo "$MISSING_QT" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["testFilePresent"] is False, "carrier-with-deleted-test must report testFilePresent=false"
assert d["exit"] == 2, "exit code 2 reserved for missing-test-file pre-check; got " + str(d["exit"])
' || fail "--quick-test missing-test pre-check contract broken"
bash scripts/new-provider.sh --remove "$MISSING_TEST_SLUG" >/dev/null \
    || fail "missing-test-precheck rollback failed"
pass "--quick-test passes; --ready blocks on TODOs; did-you-mean active; Camel derives from constant; missing-test pre-check synthesized"

# ---- Test 7: --remove tears down exactly what scaffold created ------------
echo "==> [11/16] --remove (inverse of scaffold)"
# Scaffold is still present from Test 6. --remove should erase everything.
bash scripts/new-provider.sh --remove "$SLUG_C" >/dev/null \
    || fail "--remove failed"
# Provider dir / test file / constant / AGENTS.md row / yml blocks must all be gone.
[[ ! -d "src/main/java/com/example/logistics/provider/$SLUG_C" ]] \
    || fail "--remove left provider dir"
[[ ! -f "src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_C")ProviderIntegrationTest.java" ]] \
    || fail "--remove left test file"
! grep -qE "public static final long $(slug_to_code "$SLUG_C") = " \
    src/main/java/com/example/logistics/provider/LogisticsChannelIds.java \
    || fail "--remove left LogisticsChannelIds constant"
! grep -q "^  $SLUG_C:$" src/main/resources/application.yml \
    || fail "--remove left yml block in application.yml"
! grep -q "^  $SLUG_C:$" src/test/resources/application-test.yml \
    || fail "--remove left yml block in application-test.yml"
bash scripts/new-provider.sh --validate >/dev/null \
    || fail "registry inconsistent after --remove"
pass "--remove erased everything cleanly + registry consistent"

# ---- Test 8: post-rollback registry is clean ------------------------------
echo "==> [12/16] post-rollback --validate"
cleanup
trap cleanup EXIT
bash scripts/new-provider.sh --validate >/dev/null \
    || fail "registry inconsistent after rollback"
pass "registry consistent after rollback"

# ---- Test 9: regression — --country containing JP must not poison the test
# The Pattern C test template hardcodes "JP" as the unsupported-country
# example. Two distinct collision modes both must hold:
#   (a) JP appears in --country (any position) — picker swaps "JP" for a
#       guaranteed-not-in-list code (sample pool, falls back to "ZZ").
#   (b) JP is --country's FIRST entry — FIRST_COUNTRY==JP plus the
#       served/unsupported sed pair would cascade ("US" → "JP" → unsupported)
#       without a sentinel pass. Pin both by using --country JP,US,DE
#       so FIRST_COUNTRY=JP AND the unsupported literal must not stay JP.
echo "==> [13/16] --country JP,US,DE regression (JP-first cascade + unsupported picker)"
bash scripts/new-provider.sh --name "$SLUG_JP" --pattern C --country JP,US,DE \
    --tracking-prefix ZJ --verify --json > /tmp/test-scaffold-jp.json \
    2> /tmp/test-scaffold-jp.log \
    || { tail -30 /tmp/test-scaffold-jp.log; fail "JP-first scaffold+verify failed"; }
python3 -c '
import json
d = json.load(open("/tmp/test-scaffold-jp.json"))
assert d["verifyPassed"] is True, "verify must pass when FIRST_COUNTRY==JP"
assert d["countries"][0] == "JP", "test premise: FIRST country must be JP"
' || fail "JP-first scaffold JSON schema failed"
test_file="src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_JP")ProviderIntegrationTest.java"
# Served-country CalcContext must point at FIRST_COUNTRY=JP, not at the
# unsupported placeholder. Pin both directions:
served_country=$(grep -E 'servedCountry_returnsFakeRate' "$test_file" -A 3 \
    | grep -oE '"[A-Z]{2}"' | head -1 | tr -d '"')
unsupported_country=$(grep -E 'unsupportedCountry_returnsCode104' "$test_file" -A 3 \
    | grep -oE '"[A-Z]{2}"' | head -1 | tr -d '"')
[[ "$served_country" == "JP" ]] \
    || fail "served-country test must point at FIRST_COUNTRY=JP; got '$served_country'"
[[ "$unsupported_country" != "JP" ]] \
    || fail "unsupported-country test must NOT point at JP (it is served); got '$unsupported_country'"
[[ "$unsupported_country" != "$served_country" ]] \
    || fail "served and unsupported tests must use different countries (cascade bug); both got '$served_country'"
echo "$unsupported_country" | grep -vxE 'US|JP|DE' >/dev/null \
    || fail "unsupported-country must be out of --country list; got '$unsupported_country'"
# Clean up before the next run / final validate.
bash scripts/new-provider.sh --remove "$SLUG_JP" >/dev/null \
    || fail "--remove failed on JP-first carrier"
bash scripts/new-provider.sh --validate >/dev/null \
    || fail "registry inconsistent after JP-first rollback"
pass "--country JP,US,DE: served='$served_country', unsupported='$unsupported_country' (no cascade); verify green"

# ---- Test 10: forced-failure path — JSON must surface failedTests ---------
# Contract pinned here: when a test broke on an agent's last edit, both
# --quick-test --json and --ready --json must include the failing method
# name(s) in a `failedTests` array. Without this, an agent reading the JSON
# sees passed:false / testOk:false with no detail and is forced to re-run
# mvn outside --json mode just to learn which test broke.
echo "==> [14/16] forced-failure: --quick-test/--ready JSON expose failedTests"
bash scripts/new-provider.sh --name "$SLUG_FAIL" --pattern C --country US \
    --tracking-prefix ZF --verify --json > /tmp/test-scaffold-fail-scaffold.json \
    2> /tmp/test-scaffold-fail-scaffold.log \
    || { tail -30 /tmp/test-scaffold-fail-scaffold.log; fail "forced-failure scaffold setup failed"; }
# Break exactly one assertion. Mutating `success()==isTrue` → `isFalse` is
# narrow enough to fail one method (calcShipFee_servedCountry_returnsFakeRate)
# without breaking compile or unrelated tests.
test_file_fail="src/test/java/com/example/logistics/$(slug_to_camel "$SLUG_FAIL")ProviderIntegrationTest.java"
[[ -f "$test_file_fail" ]] || fail "forced-failure setup: scaffolded test file missing"
python3 - "$test_file_fail" <<'PY' || fail "forced-failure mutation failed"
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
new = s.replace("assertThat(body.success()).isTrue();",
                "assertThat(body.success()).isFalse();", 1)
if s == new:
    raise SystemExit("did not find the assertion to mutate")
p.write_text(new)
PY
# --quick-test --json: failedTests must list the broken method.
QT_FAIL=$(bash scripts/new-provider.sh --quick-test "$SLUG_FAIL" --json 2>/dev/null || true)
echo "$QT_FAIL" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["passed"] is False, "quick-test must report passed=false on a broken assertion"
assert isinstance(d.get("failedTests"), list), "failedTests must be a JSON array"
assert "calcShipFee_servedCountry_returnsFakeRate" in d["failedTests"], \
    "failedTests must name the broken method; got " + str(d["failedTests"])
' || fail "--quick-test --json failedTests contract broken"
# --ready --json: failedTests must surface the same name even when blocked
# by TODOs (every gate is reported in one shot).
RDY_FAIL=$(bash scripts/new-provider.sh --ready "$SLUG_FAIL" --json 2>/dev/null || true)
echo "$RDY_FAIL" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["testOk"] is False
assert d["ready"] is False
assert "calcShipFee_servedCountry_returnsFakeRate" in d.get("failedTests", []), \
    "ready must surface failedTests; got " + str(d.get("failedTests"))
' || fail "--ready --json failedTests contract broken"
bash scripts/new-provider.sh --remove "$SLUG_FAIL" >/dev/null \
    || fail "--remove failed on forced-failure carrier"
bash scripts/new-provider.sh --validate >/dev/null \
    || fail "registry inconsistent after forced-failure rollback"
pass "broken assertion → failedTests propagates through --quick-test + --ready JSON"

# ---- Test 11: forced-compile-failure path ---------------------------------
# Pins the contract that JSON disambiguates "compile failed" (no surefire
# report appeared) from "test failed" (report appeared with failures). Both
# previously presented as `passed:false / failedTests:[]`, forcing the agent
# to abandon JSON and re-run mvn just to learn whether the edit was wrong
# syntax or wrong logic.
echo "==> [15/16] forced-compile-failure: --quick-test JSON sets failureReason=compile"
bash scripts/new-provider.sh --name "$SLUG_COMPILE" --pattern C --country US \
    --tracking-prefix ZX --verify --json > /tmp/test-scaffold-compile-scaffold.json \
    2> /tmp/test-scaffold-compile-scaffold.log \
    || { tail -30 /tmp/test-scaffold-compile-scaffold.log; fail "compile-failure scaffold setup failed"; }
# Replace a valid string literal with an undefined identifier so javac
# refuses the file before any test runs.
client_file="src/main/java/com/example/logistics/provider/$SLUG_COMPILE/$(slug_to_camel "$SLUG_COMPILE")HttpClient.java"
[[ -f "$client_file" ]] || fail "compile-failure setup: scaffolded HttpClient missing"
# The scaffold now auto-substitutes API_KEY_HEADER from "X-Carrier-Api-Key"
# to "X-<Camel>-Api-Key", so we mutate via regex against the field name —
# value-agnostic, robust to future per-brand header overrides.
CAMEL_COMPILE=$(slug_to_camel "$SLUG_COMPILE") python3 - "$client_file" <<'PY' || fail "compile-failure mutation failed"
import os, re, sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
new, n = re.subn(
    r'private static final String API_KEY_HEADER = "[^"]+";',
    'private static final String API_KEY_HEADER = NOT_A_REAL_IDENTIFIER;',
    s, count=1)
if n != 1:
    raise SystemExit("did not find API_KEY_HEADER assignment to mutate")
p.write_text(new)
PY
QT_COMPILE=$(bash scripts/new-provider.sh --quick-test "$SLUG_COMPILE" --json 2>/dev/null || true)
echo "$QT_COMPILE" | python3 -c '
import json, sys
d = json.loads(sys.stdin.read())
assert d["passed"] is False, "compile-failed run must report passed=false"
assert d["failureReason"] == "compile", \
    "must classify as compile (not test); got " + str(d["failureReason"])
assert d["failedTests"] == [], "no surefire methods should be in failedTests for compile failure"
assert "HttpClient.java" in d["summary"], \
    "summary must point at the broken source file; got " + d["summary"]
assert d["logPath"].startswith("/tmp/"), "logPath must be a deterministic /tmp file"
' || fail "--quick-test --json compile-failure contract broken"
bash scripts/new-provider.sh --remove "$SLUG_COMPILE" >/dev/null \
    || fail "--remove failed on compile-failure carrier"
bash scripts/new-provider.sh --validate >/dev/null \
    || fail "registry inconsistent after compile-failure rollback"
pass "compile error → failureReason='compile', failedTests=[], summary names the file"

# ---- Test 16: registry-wide introspection audit (codified Round 20-22 method)
# Round 20 surfaced AMZL silently losing its prefix (tier-3 regex too tight).
# Round 21 surfaced USPS reporting countryCount:0 (legacy DOMESTIC_COUNTRY).
# Round 22 surfaced ChinaPost testPresent:false (legacy missing integration test).
# All three found by manually running `--list --json | for each, --info --json`
# AFTER the carrier change merged. CI didn't catch them at the time. This test
# codifies the audit so the same shape of silent regression fails fast next
# time anyone edits a carrier or the extractor.
#
# Contracts pinned (each must hold for every registered carrier unless noted):
#   1. trackingPrefix is non-null and ≤14 chars (covers Pattern A constants,
#      B/C templates, B inline forms, A-legacy seedPoolRow inline literals).
#   2. countryCount >= 1 (carrier serves at least one declared country).
#   3. testPresent is true (BaseProviderRpcTest extension or equivalent exists).
#   4. Per-pattern shape:
#        Pattern A → no FakeClient, no HttpClient, no yml blocks.
#        Pattern B → no FakeClient, no HttpClient, no yml blocks.
#        Pattern C → has FakeClient + HttpClient + both yml blocks.
#   5. authShape is "appKey+appSecret" (Pattern A convention) OR "apiKey"
#      (Pattern B/C convention); never "unknown".
#   6. Cross-carrier: no two carriers share a tracking prefix (Round 24
#      hard-enforced what was a Round 7 stderr-advisory warning from
#      --validate; baseline has been clean since Round 9 (Yamato YT → YM)).
echo "==> [16/16] registry-wide introspection audit (Round 20-22 method codified)"
LIST_AUDIT_JSON=$(bash scripts/new-provider.sh --list --json)
echo "$LIST_AUDIT_JSON" | python3 -c '
import json, subprocess, sys
d = json.loads(sys.stdin.read())
anomalies = []
for c in d["carriers"]:
    info = json.loads(subprocess.check_output(
        ["bash", "scripts/new-provider.sh", "--info", c["package"], "--json"]))
    pat = info["pattern"]
    flags = []
    if info.get("trackingPrefix") is None:
        flags.append("trackingPrefix=null")
    elif len(info["trackingPrefix"]) > 14:
        flags.append("trackingPrefix=too-long(" + str(len(info["trackingPrefix"])) + ")")
    if len(info.get("supportedCountries", [])) == 0:
        flags.append("supportedCountries=[]")
    if not info.get("testPresent"):
        flags.append("testPresent=false")
    if pat == "C":
        if not info.get("hasFakeClient"): flags.append("hasFakeClient=false")
        if not info.get("hasHttpClient"): flags.append("hasHttpClient=false")
        if not info.get("ymlMainBlock"): flags.append("ymlMainBlock=false")
        if not info.get("ymlTestBlock"): flags.append("ymlTestBlock=false")
        if info.get("apiKeyHeader") is None: flags.append("apiKeyHeader=null")
    else:
        if info.get("hasFakeClient"): flags.append("hasFakeClient=true (Pattern " + pat + " has no HTTP)")
        if info.get("hasHttpClient"): flags.append("hasHttpClient=true (Pattern " + pat + " has no HTTP)")
        if info.get("ymlMainBlock"): flags.append("ymlMainBlock=true (Pattern " + pat + " has no yml)")
        if info.get("ymlTestBlock"): flags.append("ymlTestBlock=true (Pattern " + pat + " has no yml)")
    expect_auth = "appKey+appSecret" if pat == "A" else "apiKey"
    if info.get("authShape") != expect_auth:
        flags.append("authShape=" + str(info.get("authShape")) + " (expect " + expect_auth + ")")
    if flags:
        anomalies.append((c["constant"], pat, flags))
if anomalies:
    print("AUDIT FAILURES:")
    for const, pat, flags in anomalies:
        print(" ", const, "pat=" + pat, flags)
    sys.exit(1)
# Cross-carrier invariant: no two carriers share a tracking prefix. Round 7
# emits a ⚠ advisory warning from --validate for this; baseline is clean
# since Round 9 (Yamato YT → YM). Hard-enforce in CI so any future scaffold
# that introduces a collision fails fast — matches the "fail fast in CI"
# philosophy Round 23 established for the per-carrier introspection contract.
prefixes = {}
for c in d["carriers"]:
    pf = c["trackingPrefix"]
    if pf is None: continue
    prefixes.setdefault(pf, []).append(c["constant"])
collisions = {pf: carriers for pf, carriers in prefixes.items() if len(carriers) > 1}
if collisions:
    print("PREFIX COLLISIONS:")
    for pf, carriers in collisions.items():
        print(" ", repr(pf), "→", ", ".join(carriers))
    sys.exit(1)
print("audit clean across", len(d["carriers"]), "carriers; no prefix collisions")
' || fail "registry-wide --info audit found anomalies (see above)"
pass "registry-wide --info audit clean (per-carrier + cross-carrier prefix uniqueness)"

echo
echo "✓ scaffold self-test passed (16/16)"
