#!/usr/bin/env bash
# ============================================================================
# new-provider.sh — one-shot scaffold for a new logistics carrier.
#
# Goal: collapse the ~15-step "copy template, rename tokens, register id, edit
# AGENTS.md, edit application.yml" ritual into a single deterministic command.
# Designed so an AI agent (or a human) can add a carrier without missing a
# cross-file edit.
#
# USAGE
#   scripts/new-provider.sh --name <slug> --pattern <B|C> \
#                           [--code <CODE>] [--country US,GB] [--tracking-prefix XY] \
#                           [--dry-run] [--verify] [--force]
#   scripts/new-provider.sh --list
#
#   --code defaults to the upper-cased --name (yto → YTO, china_post → CHINA_POST).
#   Pass it explicitly only if the providerCode differs from the package slug.
#
#   --api-key-header (Pattern C only) defaults to "X-<Camel>-Api-Key" (the same
#   shape Aramex/JT/UPS converged on). Pass it explicitly to match a brand's
#   real casing — e.g. --api-key-header X-FedEx-Api-Key for "X-FedEx" rather
#   than "X-Fedex". With the default in place, a Pattern C scaffold lands at
#   0 TODOs — `--ready --json` returns ready:true without any post-scaffold edit.
#
#   --dry-run  prints the plan (files, channel id, yml edits) and exits without
#              touching anything. Good first step for agents.
#   --list     prints all registered carriers, including prefix + #ctry columns
#              (text) / trackingPrefix + countryCount fields (--json), plus the
#              next free channelId. Stateless discovery for agents — one call
#              gives the full survey table without looping --info per carrier.
#   --info <slug>  prints everything known about one carrier (channelId,
#              pattern, providerCode, supported countries, auth shape,
#              fake/http client wiring, test-file presence). Pair with --json
#              for machine-readable output. Stateless — no scaffolding.
#   --todos <slug>  lists remaining `TODO:` markers and any `-1L` sentinels
#              in the carrier's source + test files. After scaffolding, this
#              tells an agent exactly which lines still need carrier-specific
#              edits (rate logic, auth shape, HTTP header, etc.). Exit code
#              is the count of TODOs (0 = ready). Pair with --json for an
#              array of {file, line, kind, text} objects.
#   --quick-test <slug>  runs only the carrier's integration test (~3-7s vs
#              verify.sh's ~15s). Fast inner-loop iteration after editing.
#              Pair with --json for {testClass, exit, passed}. Exit code
#              propagates mvn's exit.
#   --ready <slug>  composite gate: --todos count must be 0, --validate
#              must pass, AND the carrier's integration test must pass.
#              Exit 0 = production-ready. Pair with --json for a structured
#              {todos, validate, test, ready} report — single command to
#              declare "this carrier is done".
#   --ready --all   repo-wide variant. Scans every registered carrier's TODOs,
#              runs --validate once, runs the full mvn test once, and reports
#              an aggregate. Exit 0 = every carrier ready, repo shippable.
#              The natural CI / pre-commit gate.
#   --json     applies to every introspection / status command: --list, --info,
#              --todos, --quick-test, --ready, --ready --all, --dry-run, and
#              the scaffold output when --name is passed (e.g. --verify --json
#              folds the mvn exit into the scaffold document). Emits a single
#              JSON document on stdout (no header text) for `jq`-piping.
#   --validate checks LogisticsChannelIds.java + provider/AGENTS.md registry
#              table are in sync. Exits 0 on consistent, 1 on drift. Also
#              emits ⚠ stderr warnings (advisory — exit code unchanged) when
#              two carriers share a tracking prefix, which would risk
#              track_number unique-constraint collisions under concurrent
#              allocation.
#   --verify   after a successful scaffold, automatically run scripts/verify.sh
#              (registry consistency + clean test + idempotency). One-shot
#              "scaffold and prove green" for agents that want a green build
#              before reporting done.
#   --remove <slug>  inverse of scaffold. Tears down the provider/<slug>/ dir,
#                    the integration test file, the LogisticsChannelIds constant
#                    (+ its comment), the provider/AGENTS.md registry row, and
#                    any logistics.<slug> yml blocks. Combine with --dry-run to
#                    preview. Use when an experimental scaffold no longer fits.
#
# EXAMPLES
#   # HTTP-backed carrier (DHL-shaped) — --code defaults to ARAMEX from --name
#   scripts/new-provider.sh --name aramex --pattern C \
#       --country US,GB,AE --tracking-prefix ARX --verify
#
#   # Locally-generated registry carrier (USPS-shaped) — --code defaults to CANADA_POST
#   scripts/new-provider.sh --name canada_post --pattern B \
#       --country CA --tracking-prefix CP --verify
#
#   # Override --code only when providerCode differs from the package slug:
#   scripts/new-provider.sh --name j_and_t --code JNT --pattern C --verify
#
# WHAT IT DOES (in order, atomic — bails on first failure):
#   1. Validate args + uniqueness (provider dir, providerCode, name slug).
#   2. Pick the next free channel id by reading LogisticsChannelIds.java.
#   3. Copy the matching template (_template/ or _template_http/) into
#      provider/<name>/ and rename files.
#   4. Substitute every token (CamelCase / SCREAMING_SNAKE / snake_case /
#      kebab-case) consistently across all files.
#   5. Insert `public static final long <CODE> = <id>L;` into
#      LogisticsChannelIds.java (alphabetically by id).
#   6. Append a row to provider/AGENTS.md's channelId registry table.
#   7. Pattern C only: append a `logistics.<name>` block to
#      src/main/resources/application.yml and
#      src/test/resources/application-test.yml.
#   8. Print next-step TODOs the agent still has to write (rate logic etc.).
#
# AFTER RUNNING
#   rm -rf ./data && mvn clean test     # must pass
#   mvn test                            # second run must also pass (idempotent)
# ============================================================================

set -euo pipefail

# ---- argument parsing ------------------------------------------------------

NAME=""
CODE=""
PATTERN=""
COUNTRIES=""
TRACKING_PREFIX=""
FORCE="false"
DRY_RUN="false"
LIST_ONLY="false"
VALIDATE_ONLY="false"
RUN_VERIFY="false"
REMOVE_TARGET=""
INFO_TARGET=""
TODOS_TARGET=""
QUICKTEST_TARGET=""
READY_TARGET=""
JSON_OUT="false"
API_KEY_HEADER=""

usage() {
    # Print the entire top-of-file header block, bounded by the two `# ====`
    # rails. Hardcoding a line range here means every time someone adds a flag
    # to the USAGE comment, `--help` silently truncates — happened once already
    # (the --remove flag fell off the bottom after Round 4). Bounding by the
    # rails makes the helper resilient to future header growth.
    awk 'NR > 1 {
        if (/^# ={20,}$/) {
            rails++; print
            if (rails == 2) exit
        } else if (rails == 1) {
            print
        }
    }' "$0"
    exit "${1:-1}"
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --name)            NAME="$2"; shift 2 ;;
        --code)            CODE="$2"; shift 2 ;;
        --pattern)         PATTERN="$2"; shift 2 ;;
        --country)         COUNTRIES="$2"; shift 2 ;;
        --tracking-prefix) TRACKING_PREFIX="$2"; shift 2 ;;
        --force)           FORCE="true"; shift ;;
        --dry-run)         DRY_RUN="true"; shift ;;
        --list)            LIST_ONLY="true"; shift ;;
        --validate)        VALIDATE_ONLY="true"; shift ;;
        --verify)          RUN_VERIFY="true"; shift ;;
        --remove)          REMOVE_TARGET="$2"; shift 2 ;;
        --info)            INFO_TARGET="$2"; shift 2 ;;
        --todos)           TODOS_TARGET="$2"; shift 2 ;;
        --quick-test)      QUICKTEST_TARGET="$2"; shift 2 ;;
        --ready)           READY_TARGET="$2"; shift 2 ;;
        --api-key-header)  API_KEY_HEADER="$2"; shift 2 ;;
        --json)            JSON_OUT="true"; shift ;;
        -h|--help)         usage 0 ;;
        *) echo "unknown flag: $1" >&2; usage 1 ;;
    esac
done

# ---- shared helpers: slug → CamelCase + did-you-mean suggestion -----------
#
# Slug resolution rules across --info / --todos / --quick-test / --ready:
#   1. accept SCREAMING_SNAKE (FEDEX), underscored slug (china_post), or
#      collapsed slug (chinapost).
#   2. probe provider/ dir using both the lower-snake form and the collapsed
#      form (china_post/ then chinapost/).
#   3. on miss, suggest the closest registered constant by substring match —
#      saves the agent a round-trip to --list.
suggest_carriers() {
    local input="$1" ids_file="$2"
    local input_norm
    input_norm=$(echo "$input" | tr '[:upper:]' '[:lower:]' | tr -d '_')
    [[ -f "$ids_file" ]] || return 0
    # Match in this order so substring hits surface before fuzzier subseq hits:
    #   1. candidate contains input (substring)
    #   2. input contains candidate (reverse substring — agent typed verbose)
    #   3. input is a subsequence of candidate (handles dropped chars: fdx → fedex)
    grep -oE 'public static final long [A-Z_]+ ' "$ids_file" \
        | awk '{print $5}' \
        | awk -v in_norm="$input_norm" '
            function is_subseq(needle, hay,    n,h,i,j) {
                n = length(needle); h = length(hay); j = 1
                for (i = 1; i <= h && j <= n; i++) {
                    if (substr(hay, i, 1) == substr(needle, j, 1)) j++
                }
                return (j > n)
            }
            {
                norm = tolower($0); gsub(/_/, "", norm)
                if (index(norm, in_norm) > 0 || index(in_norm, norm) > 0) {
                    print $0; next
                }
                if (length(in_norm) >= 2 && is_subseq(in_norm, norm)) {
                    print $0
                }
            }
        ' | head -3
}

resolve_carrier_pkg() {
    # Echoes "<pkg>\t<Camel>" on success, exit nonzero on miss.
    #
    # When IDS_FILE is supplied, Camel is derived from the registered constant
    # (CHINA_POST → ChinaPost), so collapsed packages (chinapost/) still map to
    # the correct Java class name (ChinaPostProvider). Without IDS_FILE we fall
    # back to splitting the package on `_`, which is only correct when the
    # package retains underscores.
    local raw="$1" provider_dir="$2" ids_file="${3:-}"
    local lo collapsed pkg camel const
    lo=$(echo "$raw" | tr '[:upper:]' '[:lower:]')
    collapsed="${lo//_/}"
    if [[ -d "$provider_dir/$lo" ]]; then
        pkg="$lo"
    elif [[ -d "$provider_dir/$collapsed" ]]; then
        pkg="$collapsed"
    else
        return 1
    fi
    camel=""
    if [[ -n "$ids_file" && -f "$ids_file" ]]; then
        const=$(awk -v pkg="$pkg" '
            /^[[:space:]]*public static final long [A-Z_]+ = [0-9]+L;/ {
                match($0, /[A-Z_]+ = [0-9]+L/)
                decl = substr($0, RSTART, RLENGTH)
                split(decl, p, " = ")
                cname = p[1]
                cnorm = tolower(cname); gsub(/_/, "", cnorm)
                if (cnorm == pkg || tolower(cname) == pkg) {
                    print cname; exit
                }
            }
        ' "$ids_file")
        if [[ -n "$const" ]]; then
            camel=$(awk -v s="$const" 'BEGIN{
                n=split(s,p,"_"); out="";
                for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) tolower(substr(p[i],2));
                print out
            }')
        fi
    fi
    if [[ -z "$camel" ]]; then
        camel=$(awk -v s="$pkg" 'BEGIN{
            n=split(s,p,"_"); out="";
            for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) substr(p[i],2);
            print out
        }')
    fi
    printf '%s\t%s\n' "$pkg" "$camel"
}

# Tracking-prefix extraction — single source of truth for the 4-tier fallback
# used by --info, --validate (collision walker), and --list. Three duplicate
# copies of this logic accumulated before the refactor; consolidating here so
# any future tier change lands in one place. Echoes the prefix or empty.
#
#   tier 1: TRACKING_PREFIX constant in the provider class (Pattern A + USPS)
#   tier 2: same constant in <Camel>FakeClient.java (Pattern C template)
#   tier 3: inline `String tn = "…" + ThreadLocalRandom…` (Pattern B template)
#   tier 4: inline `seedPoolRow(…, "PREFIX0001")` legacy form (ChinaPost)
#
# `{ … ; } || true` wrappers absorb grep-no-match exits under set -e + pipefail.
extract_tracking_prefix() {
    local provider_file="$1" camel="$2"
    [[ -f "$provider_file" ]] || { echo ""; return 0; }
    local prefix=""
    prefix=$( { grep -E 'private static final String TRACKING_PREFIX = "' "$provider_file" \
        | head -1 | sed -E 's/.*"([^"]+)".*/\1/'; } || true)
    if [[ -z "$prefix" ]]; then
        local fake_file="$(dirname "$provider_file")/${camel}FakeClient.java"
        if [[ -f "$fake_file" ]]; then
            prefix=$( { grep -E 'private static final String TRACKING_PREFIX = "' "$fake_file" \
                | head -1 | sed -E 's/.*"([^"]+)".*/\1/'; } || true)
        fi
    fi
    if [[ -z "$prefix" ]]; then
        # tier 3: Pattern B inline `String tn = "<prefix>" + …`. The literal
        # right after `String tn =` is the carrier prefix regardless of what
        # follows the `+` — the original regex required `+ ThreadLocalRandom`
        # adjacent, which broke silently in Round 15 when AMZL inserted
        # `String.format("%012d", ThreadLocalRandom…)` between the literal and
        # the random source. Anchoring on `String tn = "X" +` alone keeps the
        # match format-agnostic while still being specific enough (the `tn`
        # variable name is conventional only inside allocateTrackNumber).
        prefix=$( { grep -E 'String tn = "[^"]+" \+' "$provider_file" \
            | head -1 | sed -E 's/.*"([^"]+)" \+.*/\1/'; } || true)
    fi
    if [[ -z "$prefix" ]]; then
        prefix=$( { grep -oE 'seedPoolRow\([0-9]+L?, "[A-Z]+' "$provider_file" \
            | head -1 | sed -E 's/.*"([A-Z]+)$/\1/'; } || true)
    fi
    echo "$prefix"
}

# Supported-countries extraction — primary path is SUPPORTED_COUNTRIES Set.of
# (Pattern B/C templates + Pattern A multi-country shape from 0e92b46). Falls
# back to the Pattern A legacy fingerprint (DEMO_COUNTRY constant + seedFeeRule
# inline literals — ChinaPost only). Echoes comma-separated codes or empty.
extract_supported_countries() {
    local provider_file="$1"
    [[ -f "$provider_file" ]] || { echo ""; return 0; }
    local countries=""
    countries=$( { grep -E 'SUPPORTED_COUNTRIES = Set\.of\(' "$provider_file" \
        | head -1 \
        | sed -E 's/.*Set\.of\(([^)]*)\).*/\1/' \
        | tr -d ' "'; } || true)
    if [[ -z "$countries" ]]; then
        local demo inline
        demo=$( { grep -E 'private static final String DEMO_COUNTRY = "' "$provider_file" \
            | head -1 | sed -E 's/.*"([A-Z]{2})".*/\1/'; } || true)
        inline=$( { grep -E 'seedFeeRule\(' "$provider_file" \
            | grep -oE '"[A-Z]{2}"' | tr -d '"' | sort -u | tr '\n' ',' \
            | sed 's/,$//'; } || true)
        if [[ -n "$demo" || -n "$inline" ]]; then
            countries=$(printf '%s\n%s\n' "$demo" "$inline" \
                | tr ',' '\n' | grep -E '^[A-Z]{2}$' | sort -u \
                | tr '\n' ',' | sed 's/,$//')
        fi
    fi
    echo "$countries"
}

# Surefire report helpers. Used by --quick-test / --ready / --ready --all to
# turn a `mvn test` non-zero exit into a JSON `failedTests: [...]` array.
# Without this, an agent reading the JSON sees `passed:false` with no clue
# which test broke — they would have to re-run mvn without --json just to
# see the failure name. The reports live at:
#   target/surefire-reports/TEST-<FQN>.xml
# one file per test class. Each <testcase> with a <failure> or <error>
# child is a failing method. Python is already a dependency (test-scaffold.sh
# uses it) and the XML parsing is far safer than awk-on-XML.
_failed_tests_report_path() {
    # $1 = simple test class name (e.g. ZzEvalProviderIntegrationTest)
    echo "$REPO_ROOT/target/surefire-reports/TEST-com.example.logistics.${1}.xml"
}

extract_failed_tests_for_class() {
    # Echoes a JSON array of failing test-method names. Empty "[]" if no
    # report (compile failure, never ran) or the suite was green.
    local cls="$1"
    local report
    report=$(_failed_tests_report_path "$cls")
    if [[ ! -f "$report" ]]; then
        echo "[]"
        return
    fi
    python3 - "$report" <<'PY' 2>/dev/null || echo "[]"
import sys, json, xml.etree.ElementTree as ET
try:
    tree = ET.parse(sys.argv[1])
    names = [tc.get("name") for tc in tree.findall("testcase")
             if tc.find("failure") is not None or tc.find("error") is not None]
    print(json.dumps(names))
except Exception:
    print("[]")
PY
}

classify_mvn_failure() {
    # $1 = mvn exit code, $2 = simple test class name, $3 = JSON array of
    # failing test methods (the same one we'll embed in failedTests).
    # Echoes a JSON value: "compile" | "test" | null. The classification is:
    #   exit==0                                          → null  (green run)
    #   no surefire report for this class                → "compile" (mvn
    #                                                       failed before
    #                                                       running tests)
    #   surefire report present + failures > 0           → "test"
    #   surefire report present + no failures (rare)     → "test" (treat as
    #                                                       runner / setup
    #                                                       failure rather
    #                                                       than compile)
    local exit_code="$1" cls="$2" failed_json="$3"
    if [[ "$exit_code" == "0" ]]; then
        echo "null"
        return
    fi
    local report
    report=$(_failed_tests_report_path "$cls")
    if [[ ! -f "$report" ]]; then
        echo '"compile"'
        return
    fi
    echo '"test"'
}

extract_mvn_error_summary() {
    # $1 = path to captured mvn log. Echoes a JSON string — either the first
    # `[ERROR] <path>:[line,col] …` line (compile errors) or the first
    # `[ERROR] Tests run:` / `[ERROR] Failures:` line (test failures), so
    # an agent gets the single most-actionable signal without re-reading
    # the whole log. Empty JSON string "" when the log is missing/clean.
    local log="$1"
    if [[ ! -f "$log" ]]; then
        echo '""'
        return
    fi
    python3 - "$log" <<'PY' 2>/dev/null || echo '""'
import sys, json, re
try:
    txt = open(sys.argv[1], errors="replace").read().splitlines()
except Exception:
    print('""'); raise SystemExit
# Prefer the first compile-error line (has a source path).
pat_compile = re.compile(r"^\[ERROR\].*\.java:\[\d+,\d+\]")
for line in txt:
    if pat_compile.match(line):
        print(json.dumps(line.strip()))
        raise SystemExit
# Else first generic [ERROR] line.
for line in txt:
    if line.startswith("[ERROR]"):
        print(json.dumps(line.strip()))
        raise SystemExit
print('""')
PY
}

extract_failed_tests_all() {
    # Aggregate across every surefire report in this repo. Emits
    # "ClassName.method" strings so an agent can grep straight to the file.
    # Skip reports whose source .java is gone — surefire-reports/ accumulates
    # across runs and never gets cleaned unless `mvn clean` is invoked, so a
    # carrier that was scaffolded, broke a test, then was --remove'd would
    # otherwise haunt every subsequent --ready --all with a stale failure.
    python3 - "$REPO_ROOT" <<'PY' 2>/dev/null || echo "[]"
import sys, os, json, glob, xml.etree.ElementTree as ET
root = sys.argv[1]
out = []
for f in glob.glob(root + "/target/surefire-reports/TEST-*.xml"):
    try:
        tree = ET.parse(f)
        suite = tree.getroot()
        fqn = suite.get("name") or ""
        cls = fqn.split(".")[-1] if fqn else ""
        src = root + "/src/test/java/" + fqn.replace(".", "/") + ".java"
        if fqn and not os.path.exists(src):
            continue
        for tc in tree.findall("testcase"):
            if tc.find("failure") is not None or tc.find("error") is not None:
                out.append((cls + "." + tc.get("name")) if cls else tc.get("name"))
    except Exception:
        pass
print(json.dumps(out))
PY
}

# ---- --list: print registered carriers and exit ---------------------------

if [[ "$LIST_ONLY" == "true" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    IDS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/LogisticsChannelIds.java"
    PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    [[ -f "$IDS_FILE" ]] || { echo "not in repo? missing $IDS_FILE" >&2; exit 1; }
    if [[ "$JSON_OUT" != "true" ]]; then
        echo "Registered carriers (from LogisticsChannelIds.java):"
        printf "  %-4s %-14s %-8s %-22s %-16s %-15s %s\n" \
            "id" "constant" "pattern" "provider class" "package" "prefix" "#ctry"
    fi
    # Parse each constant alongside the comment immediately above it. The unified
    # comment form is `/** <CODE> — pattern [ABC], <free text>. */` — both the
    # hand-written constants and the scaffolded ones follow it, so a single awk
    # pass picks pattern from the comment + id/code from the declaration.
    awk '
        /^[[:space:]]*\/\*\* .* pattern [ABC],/ {
            match($0, /pattern [ABC]/)
            pattern = substr($0, RSTART+8, 1)
        }
        /^[[:space:]]*public static final long [A-Z_]+ = [0-9]+L;/ {
            match($0, /[A-Z_]+ = [0-9]+L/)
            decl = substr($0, RSTART, RLENGTH)
            split(decl, p, " = ")
            const_name = p[1]
            id = p[2]
            sub(/L$/, "", id)
            # Constant → CamelCase class name. CHINA_POST → ChinaPostProvider.
            n = split(const_name, segs, "_")
            class_name = ""
            for (i = 1; i <= n; i++) {
                class_name = class_name toupper(substr(segs[i], 1, 1)) tolower(substr(segs[i], 2))
            }
            class_name = class_name "Provider"
            # Package name is the lower-cased constant, conventionally.
            pkg = tolower(const_name)
            printf "%d\t%s\t%s\t%s\t%s\n", id, const_name, pattern, class_name, pkg
            pattern = "?"
        }
    ' "$IDS_FILE" | sort -n > /tmp/.new-provider-list.$$

    NEXT_FREE=$(grep -oE 'public static final long [A-Z_]+ = [0-9]+L;' "$IDS_FILE" \
        | grep -oE '[0-9]+L;' | tr -d 'L;' | sort -n | tail -1 | awk '{ print $1 + 1 }')
    [[ -n "$NEXT_FREE" ]] || NEXT_FREE=1

    # Resolve the on-disk package directory per carrier. Two naming conventions
    # exist: scaffolded carriers keep underscores from --name (china_post/),
    # hand-written ones may collapse them (chinapost/). Probe both and surface
    # a marker only if neither lands.
    resolve_pkg() {
        local pkg="$1"
        local pkg_collapsed="${pkg//_/}"
        if [[ -d "$PROVIDER_DIR/$pkg" ]]; then
            echo "$pkg"
        elif [[ -d "$PROVIDER_DIR/$pkg_collapsed" ]]; then
            echo "$pkg_collapsed"
        else
            echo "$pkg|missing"
        fi
    }

    if [[ "$JSON_OUT" == "true" ]]; then
        # Emit a single JSON document. No `jq` dependency — we assemble strings
        # because every field is a controlled value from the registry (no user
        # text needing escaping). trackingPrefix + countryCount are best-effort
        # per-carrier introspection (one grep run per carrier) so agents
        # surveying the registry don't need to loop --info N times.
        first=1
        printf '{\n  "carriers": [\n'
        while IFS=$'\t' read -r id const pat cls pkg; do
            resolved=$(resolve_pkg "$pkg")
            pkg_present=true
            if [[ "$resolved" == *"|missing" ]]; then
                resolved="${resolved%|missing}"
                pkg_present=false
            fi
            # Best-effort prefix + country-count enrichment. CamelCase already
            # lives in $cls (e.g. "ChinaPostProvider") — strip the suffix to get
            # the bare CamelCase the helpers want.
            prefix_value=""
            country_count=0
            if [[ "$pkg_present" == "true" ]]; then
                bare_camel="${cls%Provider}"
                provider_path="$PROVIDER_DIR/$resolved/${bare_camel}Provider.java"
                prefix_value=$(extract_tracking_prefix "$provider_path" "$bare_camel")
                countries_csv=$(extract_supported_countries "$provider_path")
                if [[ -n "$countries_csv" ]]; then
                    country_count=$(echo "$countries_csv" | tr ',' '\n' | grep -c .)
                fi
            fi
            prefix_json="null"
            [[ -n "$prefix_value" ]] && prefix_json="\"$prefix_value\""
            [[ "$first" -eq 1 ]] || printf ',\n'
            first=0
            # providerCode intentionally omitted here — it lives in each provider
            # class and may diverge from the constant (e.g. j_and_t → JNT). Use
            # `--info <slug> --json` for the precise providerCode of one carrier.
            printf '    {"channelId": %s, "constant": "%s", "pattern": "%s", "providerClass": "%s", "package": "%s", "packagePresent": %s, "trackingPrefix": %s, "countryCount": %s}' \
                "$id" "$const" "$pat" "$cls" "$resolved" "$pkg_present" "$prefix_json" "$country_count"
        done < /tmp/.new-provider-list.$$
        printf '\n  ],\n  "nextFreeChannelId": %s\n}\n' "$NEXT_FREE"
    else
        while IFS=$'\t' read -r id const pat cls pkg; do
            resolved=$(resolve_pkg "$pkg")
            pkg_present_t=true
            if [[ "$resolved" == *"|missing" ]]; then
                resolved="${resolved%|missing}"
                pkg_present_t=false
            fi
            # Same enrichment as the --json branch so text mode is not a
            # second-class citizen — humans surveying `--list` get the same
            # at-a-glance data agents see in `--list --json`.
            prefix_t="-"
            count_t="-"
            if [[ "$pkg_present_t" == "true" ]]; then
                bare_camel_t="${cls%Provider}"
                provider_path_t="$PROVIDER_DIR/$resolved/${bare_camel_t}Provider.java"
                prefix_value_t=$(extract_tracking_prefix "$provider_path_t" "$bare_camel_t")
                [[ -n "$prefix_value_t" ]] && prefix_t="$prefix_value_t"
                countries_csv_t=$(extract_supported_countries "$provider_path_t")
                if [[ -n "$countries_csv_t" ]]; then
                    count_t=$(echo "$countries_csv_t" | tr ',' '\n' | grep -c .)
                fi
            fi
            marker=""
            [[ "$pkg_present_t" == "false" ]] && marker=" (pkg missing)"
            printf "  %-4s %-14s %-8s %-22s %-16s %-15s %s%s\n" \
                "$id" "$const" "$pat" "$cls" "$resolved/" "$prefix_t" "$count_t" "$marker"
        done < /tmp/.new-provider-list.$$
        echo
        echo "Next free channelId: $NEXT_FREE"
    fi
    rm -f /tmp/.new-provider-list.$$
    exit 0
fi

# ---- --info <slug>: dump everything known about a single carrier ----------

if [[ -n "$INFO_TARGET" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    IDS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/LogisticsChannelIds.java"
    PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    APP_YML="$REPO_ROOT/src/main/resources/application.yml"
    APP_TEST_YML="$REPO_ROOT/src/test/resources/application-test.yml"
    [[ -f "$IDS_FILE" ]] || { echo "not in repo? missing $IDS_FILE" >&2; exit 1; }

    # Accept either the slug (chinapost / china_post) or the SCREAMING constant
    # (CHINA_POST). Normalise both: upper for grep against constants, lower for
    # package-dir probing.
    RAW="$INFO_TARGET"
    CODE_UP=$(echo "$RAW" | tr '[:lower:]' '[:upper:]')
    SLUG_LO=$(echo "$RAW" | tr '[:upper:]' '[:lower:]')

    # Find the matching LogisticsChannelIds constant and its pattern letter.
    # Accept three input shapes:
    #   1. exact constant       (CHINA_POST)
    #   2. underscored slug     (china_post → CHINA_POST)
    #   3. collapsed slug       (chinapost  → CHINA_POST), via stripping _ from constant
    LINE=$(awk -v code="$CODE_UP" -v slug="$SLUG_LO" '
        /^[[:space:]]*\/\*\* .* pattern [ABC],/ {
            match($0, /pattern [ABC]/)
            pattern = substr($0, RSTART+8, 1)
        }
        /^[[:space:]]*public static final long [A-Z_]+ = [0-9]+L;/ {
            match($0, /[A-Z_]+ = [0-9]+L/)
            decl = substr($0, RSTART, RLENGTH)
            split(decl, p, " = ")
            const_name = p[1]; id = p[2]; sub(/L$/, "", id)
            const_lower = tolower(const_name)
            const_collapsed = const_lower; gsub(/_/, "", const_collapsed)
            if (const_name == code || const_lower == slug || const_collapsed == slug) {
                print id "\t" const_name "\t" pattern
                exit
            }
            pattern = "?"
        }
    ' "$IDS_FILE")

    if [[ -z "$LINE" ]]; then
        echo "no carrier registered as '$RAW' (looked for constant $CODE_UP in LogisticsChannelIds.java)" >&2
        SUGGEST=$(suggest_carriers "$RAW" "$IDS_FILE" 2>/dev/null | tr '\n' ' ' | sed 's/ $//' || true)
        [[ -n "$SUGGEST" ]] && echo "  did you mean: $SUGGEST" >&2
        exit 1
    fi
    IFS=$'\t' read -r ID CONST PATTERN <<< "$LINE"

    # CONST → CamelCase class name. CHINA_POST → ChinaPostProvider.
    CAMEL_INFO=$(awk -v s="$CONST" 'BEGIN{
        n=split(s,p,"_"); out="";
        for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) tolower(substr(p[i],2));
        print out
    }')
    CLASS_NAME="${CAMEL_INFO}Provider"

    # Resolve package dir (underscored vs collapsed).
    PKG_LO=$(echo "$CONST" | tr '[:upper:]' '[:lower:]')
    PKG_COLLAPSED="${PKG_LO//_/}"
    if [[ -d "$PROVIDER_DIR/$PKG_LO" ]]; then
        PKG="$PKG_LO"; PKG_PRESENT=true
    elif [[ -d "$PROVIDER_DIR/$PKG_COLLAPSED" ]]; then
        PKG="$PKG_COLLAPSED"; PKG_PRESENT=true
    else
        PKG="$PKG_LO"; PKG_PRESENT=false
    fi

    PROVIDER_FILE="$PROVIDER_DIR/$PKG/${CLASS_NAME}.java"
    TEST_FILE_PATH="$REPO_ROOT/src/test/java/com/example/logistics/${CLASS_NAME}IntegrationTest.java"

    # Extract provider-side details (best-effort, all optional).
    PROVIDER_CODE=""
    COUNTRIES=""
    AUTH_SHAPE="unknown"
    if [[ -f "$PROVIDER_FILE" ]]; then
        # Every grep here is best-effort — some carriers omit a field. `|| true`
        # keeps `set -euo pipefail` from killing the run when grep finds zero
        # matches (e.g. ChinaPost has no SUPPORTED_COUNTRIES; it uses ship_fee_rule).
        PROVIDER_CODE=$( { grep -E 'public static final String CODE = ' "$PROVIDER_FILE" \
            | head -1 | sed -E 's/.*"([^"]+)".*/\1/'; } || true)
        # SUPPORTED_COUNTRIES — see extract_supported_countries() for the full
        # primary-path + Pattern A legacy fingerprint logic.
        COUNTRIES=$(extract_supported_countries "$PROVIDER_FILE")
        # Auth shape: peek at requireApiKey + checkAuth content. Strip `// …`
        # line comments first — the template ships a tutorial TODO block that
        # mentions both shapes, and an unfiltered grep would mis-classify a
        # plain apiKey carrier as `appKey+appSecret`.
        PROVIDER_CODE_ONLY=$(sed -E 's://.*$::' "$PROVIDER_FILE")
        if echo "$PROVIDER_CODE_ONLY" | grep -q '"appSecret"'; then
            AUTH_SHAPE="appKey+appSecret"
        elif echo "$PROVIDER_CODE_ONLY" | grep -q '"apiKey"'; then
            AUTH_SHAPE="apiKey"
        fi
    fi
    [[ -z "$PROVIDER_CODE" ]] && PROVIDER_CODE="$CONST"

    # Pattern C wiring presence: logistics.<pkg> block in either yml.
    YML_MAIN=false; YML_TEST=false
    grep -q "^  ${PKG}:" "$APP_YML"      2>/dev/null && YML_MAIN=true
    grep -q "^  ${PKG}:" "$APP_TEST_YML" 2>/dev/null && YML_TEST=true

    HAS_FAKE=false; HAS_HTTP=false
    API_KEY_HEADER_INFO=""; TRACKING_PREFIX_INFO=""
    if [[ "$PKG_PRESENT" == "true" ]]; then
        [[ -f "$PROVIDER_DIR/$PKG/${CAMEL_INFO}FakeClient.java" ]] && HAS_FAKE=true
        [[ -f "$PROVIDER_DIR/$PKG/${CAMEL_INFO}HttpClient.java" ]] && HAS_HTTP=true
        # apiKeyHeader: scaffold-time choice baked into HttpClient as
        # `private static final String API_KEY_HEADER = "X-…-Api-Key";`. Pattern
        # A/B has no HttpClient so this stays empty (correct).
        if [[ "$HAS_HTTP" == "true" ]]; then
            API_KEY_HEADER_INFO=$( { grep -E 'private static final String API_KEY_HEADER = "' \
                "$PROVIDER_DIR/$PKG/${CAMEL_INFO}HttpClient.java" \
                | head -1 | sed -E 's/.*"([^"]+)".*/\1/'; } || true)
        fi
        # trackingPrefix — see extract_tracking_prefix() for the 4-tier logic.
        TRACKING_PREFIX_INFO=$(extract_tracking_prefix "$PROVIDER_FILE" "$CAMEL_INFO")
    fi

    TEST_PRESENT=false
    [[ -f "$TEST_FILE_PATH" ]] && TEST_PRESENT=true

    if [[ "$JSON_OUT" == "true" ]]; then
        # Convert "US,DE,GB" → ["US","DE","GB"] (empty → []).
        if [[ -z "$COUNTRIES" ]]; then
            COUNTRIES_JSON="[]"
        else
            COUNTRIES_JSON=$(echo "$COUNTRIES" | awk -F',' '{
                out="[";
                for(i=1;i<=NF;i++) out=out (i>1?",":"") "\"" $i "\"";
                print out "]"
            }')
        fi
        cat <<JSON
{
  "channelId": $ID,
  "constant": "$CONST",
  "providerCode": "$PROVIDER_CODE",
  "pattern": "$PATTERN",
  "providerClass": "$CLASS_NAME",
  "package": "$PKG",
  "packagePresent": $PKG_PRESENT,
  "providerFile": "src/main/java/com/example/logistics/provider/$PKG/${CLASS_NAME}.java",
  "testFile": "src/test/java/com/example/logistics/${CLASS_NAME}IntegrationTest.java",
  "testPresent": $TEST_PRESENT,
  "supportedCountries": $COUNTRIES_JSON,
  "authShape": "$AUTH_SHAPE",
  "trackingPrefix": $([ -n "$TRACKING_PREFIX_INFO" ] && printf '"%s"' "$TRACKING_PREFIX_INFO" || echo null),
  "apiKeyHeader": $([ -n "$API_KEY_HEADER_INFO" ] && printf '"%s"' "$API_KEY_HEADER_INFO" || echo null),
  "hasFakeClient": $HAS_FAKE,
  "hasHttpClient": $HAS_HTTP,
  "ymlMainBlock": $YML_MAIN,
  "ymlTestBlock": $YML_TEST
}
JSON
    else
        echo "Carrier: $CONST (channelId $ID, pattern $PATTERN)"
        echo "  providerCode   : $PROVIDER_CODE"
        echo "  class          : $CLASS_NAME"
        echo "  package        : provider/$PKG/  (present: $PKG_PRESENT)"
        echo "  provider file  : src/main/java/com/example/logistics/provider/$PKG/${CLASS_NAME}.java"
        echo "  test file      : src/test/java/com/example/logistics/${CLASS_NAME}IntegrationTest.java  (present: $TEST_PRESENT)"
        echo "  countries      : ${COUNTRIES:-<none parsed>}"
        echo "  auth shape     : $AUTH_SHAPE"
        echo "  tracking prefix: ${TRACKING_PREFIX_INFO:-<none>}"
        echo "  api key header : ${API_KEY_HEADER_INFO:-<n/a — Pattern A/B>}"
        echo "  fake client    : $HAS_FAKE"
        echo "  http client    : $HAS_HTTP"
        echo "  yml main block : $YML_MAIN"
        echo "  yml test block : $YML_TEST"
    fi
    exit 0
fi

# ---- --todos <slug>: list remaining customization TODOs in one carrier ----

if [[ -n "$TODOS_TARGET" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    TEST_DIR="$REPO_ROOT/src/test/java/com/example/logistics"

    # Same slug normalisation as --info: accept SCREAMING / underscored / collapsed.
    RAW="$TODOS_TARGET"
    SLUG_LO=$(echo "$RAW" | tr '[:upper:]' '[:lower:]')
    SLUG_UNDER=$(echo "$RAW" | tr '[:upper:]' '[:lower:]')  # default: lower form
    # If input looks SCREAMING_SNAKE, lowercase keeps underscores → slug_under.
    # Probe package dirs in this order: input-as-is, lower, lower-collapsed.
    SLUG_COLLAPSED="${SLUG_UNDER//_/}"
    if [[ -d "$PROVIDER_DIR/$SLUG_UNDER" ]]; then
        PKG="$SLUG_UNDER"
    elif [[ -d "$PROVIDER_DIR/$SLUG_COLLAPSED" ]]; then
        PKG="$SLUG_COLLAPSED"
    else
        echo "no provider/ package found for '$RAW' (tried $SLUG_UNDER, $SLUG_COLLAPSED)" >&2
        SUGGEST=$(suggest_carriers "$RAW" "$PROVIDER_DIR/LogisticsChannelIds.java" 2>/dev/null | tr '\n' ' ' | sed 's/ $//' || true)
        [[ -n "$SUGGEST" ]] && echo "  did you mean: $SUGGEST" >&2
        exit 1
    fi

    # CamelCase the package: china_post → ChinaPost; chinapost → Chinapost (good
    # enough for test-file probing — the integration test is named after the
    # provider class, which follows the same convention).
    CAMEL_TD=$(awk -v s="$PKG" 'BEGIN{
        n=split(s,p,"_"); out="";
        for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) substr(p[i],2);
        print out
    }')
    TEST_FILE_TD="$TEST_DIR/${CAMEL_TD}ProviderIntegrationTest.java"

    # Collect every TODO and any surviving -1L sentinel. -1L on the channel-id
    # line is a fatal scaffold bug (initializer rejects non-positive ids); on
    # a test file it's a missed substitution.
    SCAN_FILES=("$PROVIDER_DIR/$PKG"/*.java)
    [[ -f "$TEST_FILE_TD" ]] && SCAN_FILES+=("$TEST_FILE_TD")

    # Emit one record per finding: kind \t file \t line \t text. Use awk (not
    # sed) to construct the tab-separated record so BSD sed's lack of literal
    # \t support doesn't bite.
    FINDINGS=$( {
        for f in "${SCAN_FILES[@]}"; do
            [[ -f "$f" ]] || continue
            REL="${f#$REPO_ROOT/}"
            grep -nE 'TODO[: ]' "$f" 2>/dev/null \
                | awk -v kind="TODO" -v file="$REL" -F: '{
                    line=$1; sub(/^[0-9]+:[[:space:]]*/, ""); text=$0;
                    printf "%s\t%s\t%s\t%s\n", kind, file, line, text
                }' || true
            grep -nE '(^|[^0-9])-1L([^0-9]|$)' "$f" 2>/dev/null \
                | awk -v kind="SENTINEL_-1L" -v file="$REL" -F: '{
                    line=$1; sub(/^[0-9]+:[[:space:]]*/, ""); text=$0;
                    printf "%s\t%s\t%s\t%s\n", kind, file, line, text
                }' || true
        done
    } )

    COUNT=$(printf '%s\n' "$FINDINGS" | grep -c . || true)
    # `grep -c` returns 1 with 0 matches under set -e — normalise.
    [[ -z "$COUNT" ]] && COUNT=0

    if [[ "$JSON_OUT" == "true" ]]; then
        printf '{\n  "carrier": "%s",\n  "package": "%s",\n  "count": %s,\n  "todos": [' "$RAW" "$PKG" "$COUNT"
        if [[ "$COUNT" -gt 0 ]]; then
            first=1
            while IFS=$'\t' read -r kind file line text; do
                [[ -z "$file" ]] && continue
                [[ "$first" -eq 1 ]] || printf ','
                first=0
                # Escape the text for JSON: backslashes, double-quotes, control chars.
                esc=$(printf '%s' "$text" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()), end="")' 2>/dev/null \
                    || printf '"%s"' "$(printf '%s' "$text" | sed 's/\\/\\\\/g; s/"/\\"/g')")
                printf '\n    {"kind": "%s", "file": "%s", "line": %s, "text": %s}' \
                    "$kind" "$file" "$line" "$esc"
            done <<< "$FINDINGS"
            printf '\n  '
        fi
        printf ']\n}\n'
    else
        if [[ "$COUNT" -eq 0 ]]; then
            echo "✓ no TODOs / sentinels remain in provider/$PKG/ — carrier is ready to verify."
        else
            echo "$COUNT remaining marker(s) in provider/$PKG/:"
            while IFS=$'\t' read -r kind file line text; do
                [[ -z "$file" ]] && continue
                printf "  [%s] %s:%s\n    %s\n" "$kind" "$file" "$line" "$text"
            done <<< "$FINDINGS"
        fi
    fi
    exit "$COUNT"
fi

# ---- --quick-test <slug>: fast carrier-specific test runner ---------------

if [[ -n "$QUICKTEST_TARGET" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    IDS_FILE="$PROVIDER_DIR/LogisticsChannelIds.java"

    RESOLVED=$(resolve_carrier_pkg "$QUICKTEST_TARGET" "$PROVIDER_DIR" "$IDS_FILE") || {
        echo "no provider/ package found for '$QUICKTEST_TARGET'" >&2
        SUGGEST=$(suggest_carriers "$QUICKTEST_TARGET" "$IDS_FILE" | tr '\n' ' ' | sed 's/ $//')
        [[ -n "$SUGGEST" ]] && echo "  did you mean: $SUGGEST" >&2
        exit 1
    }
    IFS=$'\t' read -r PKG CAMEL <<< "$RESOLVED"
    TEST_CLASS="${CAMEL}ProviderIntegrationTest"
    TEST_FILE_QT="$REPO_ROOT/src/test/java/com/example/logistics/${TEST_CLASS}.java"

    # Pre-check: surefire's "No tests matching pattern" failure is opaque.
    # Detect the missing-test-file case ourselves and emit a structured signal
    # so an agent knows to add the test (or accept the limitation — e.g.
    # ChinaPost is exercised via LogisticsRpcIntegrationTest, not its own).
    if [[ ! -f "$TEST_FILE_QT" ]]; then
        if [[ "$JSON_OUT" == "true" ]]; then
            cat <<JSON
{
  "action": "quick-test",
  "carrier": "$QUICKTEST_TARGET",
  "package": "$PKG",
  "testClass": "$TEST_CLASS",
  "testFilePresent": false,
  "exit": 2,
  "passed": false,
  "reason": "no dedicated test class at src/test/java/com/example/logistics/${TEST_CLASS}.java"
}
JSON
        else
            echo "✗ no dedicated test class: src/test/java/com/example/logistics/${TEST_CLASS}.java" >&2
            echo "  this carrier may be covered via LogisticsRpcIntegrationTest (e.g. CHINA_POST)." >&2
            echo "  add a ${TEST_CLASS} extending BaseProviderRpcTest to enable --quick-test." >&2
        fi
        exit 2
    fi

    # mvn output is verbose; agents read JSON or just the exit. Tee to a
    # deterministic /tmp file so an agent can Read the full log without
    # re-running mvn when JSON mode hid the failure detail.
    QT_LOG="/tmp/new-provider-quick-test-${PKG}.log"
    # Pre-delete the target class's surefire report so the absence-of-report
    # check is honest: if mvn compile-fails this run, no new report appears,
    # and classify_mvn_failure can confidently say "compile" (instead of
    # being fooled by a stale report from an earlier run).
    rm -f "$(_failed_tests_report_path "$TEST_CLASS")"
    if [[ "$JSON_OUT" == "true" ]]; then
        if (cd "$REPO_ROOT" && mvn test -Dtest="$TEST_CLASS" -q 2>&1 | tee "$QT_LOG" >&2); then
            MVN_EXIT=0; PASSED="true"
        else
            MVN_EXIT="${PIPESTATUS[0]}"; PASSED="false"
        fi
        # failedTests: parsed from this run's surefire XML. Empty when mvn
        # exited before tests ran (compile error / setup failure).
        FAILED_TESTS=$(extract_failed_tests_for_class "$TEST_CLASS")
        # failureReason disambiguates the "passed:false, failedTests:[]" case:
        #   compile  → mvn never produced a surefire report for $TEST_CLASS
        #   test     → tests ran and at least one method failed
        #   null     → mvn succeeded
        FAILURE_REASON=$(classify_mvn_failure "$MVN_EXIT" "$TEST_CLASS" "$FAILED_TESTS")
        # summary: first actionable [ERROR] line from the captured mvn log
        # (compile errors include the source path + line/col). Single line so
        # the JSON document stays compact; full detail is in $logPath.
        SUMMARY=$(extract_mvn_error_summary "$QT_LOG")
        cat <<JSON
{
  "action": "quick-test",
  "carrier": "$QUICKTEST_TARGET",
  "package": "$PKG",
  "testClass": "$TEST_CLASS",
  "testFilePresent": true,
  "exit": $MVN_EXIT,
  "passed": $PASSED,
  "failureReason": $FAILURE_REASON,
  "failedTests": $FAILED_TESTS,
  "logPath": "$QT_LOG",
  "summary": $SUMMARY
}
JSON
        exit "$MVN_EXIT"
    else
        echo "==> mvn test -Dtest=$TEST_CLASS -q"
        (cd "$REPO_ROOT" && mvn test -Dtest="$TEST_CLASS" -q)
        exit $?
    fi
fi

# ---- --ready <slug>: composite "is this carrier done?" gate ---------------
# `--ready --all` is a sentinel for repo-wide mode: scan every registered
# carrier's TODO count, run --validate once, run the full mvn test once, and
# aggregate. Single command, single exit code — the CI/pre-commit gate.

if [[ -n "$READY_TARGET" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    IDS_FILE="$PROVIDER_DIR/LogisticsChannelIds.java"

    # ---- --ready --all: repo-wide readiness ------------------------------
    if [[ "$READY_TARGET" == "--all" || "$READY_TARGET" == "all" ]]; then
        [[ -f "$IDS_FILE" ]] || { echo "not in repo? missing $IDS_FILE" >&2; exit 1; }

        # Extract every registered constant + derive package dir (snake then
        # collapsed). Use the same awk shape as --list for consistency.
        CARRIER_ROWS=$(awk '
            /^[[:space:]]*public static final long [A-Z_]+ = [0-9]+L;/ {
                match($0, /[A-Z_]+ = [0-9]+L/)
                decl = substr($0, RSTART, RLENGTH)
                split(decl, p, " = ")
                const_name = p[1]
                print const_name
            }
        ' "$IDS_FILE")

        # Validate once for the whole repo.
        if bash "$0" --validate >/dev/null 2>&1; then
            VALIDATE_OK="true"
        else
            VALIDATE_OK="false"
        fi

        # One mvn test for the full suite — same coverage as verify.sh's first
        # phase, but without the idempotency re-run since this is a "shippable
        # now?" snapshot, not an idempotency assertion.
        RA_LOG="/tmp/new-provider-ready-all.log"
        if (cd "$REPO_ROOT" && mvn test -q 2>&1 | tee "$RA_LOG" >/dev/null); then
            TEST_ALL_OK="true"
            RA_MVN_EXIT="0"
        else
            TEST_ALL_OK="false"
            RA_MVN_EXIT="${PIPESTATUS[0]}"
        fi

        # Per-carrier TODO scan. Order by channelId for stable output (sort by
        # the IDs file order, which is already id-sorted by construction).
        ALL_TODOS_OK="true"
        CARRIERS_BLOCK=""
        FIRST_ROW=1
        while read -r CONST; do
            [[ -z "$CONST" ]] && continue
            # Probe package dir (snake then collapsed).
            PKG_LO=$(echo "$CONST" | tr '[:upper:]' '[:lower:]')
            PKG_COLLAPSED="${PKG_LO//_/}"
            if [[ -d "$PROVIDER_DIR/$PKG_LO" ]]; then
                PKG_R="$PKG_LO"
            elif [[ -d "$PROVIDER_DIR/$PKG_COLLAPSED" ]]; then
                PKG_R="$PKG_COLLAPSED"
            else
                # Constant registered but package missing — treat as 0 TODOs
                # but flag in package field. --validate would have caught a
                # registry drift, so this is typically harmless legacy state.
                PKG_R=""
            fi
            COUNT_R=0
            if [[ -n "$PKG_R" ]]; then
                if bash "$0" --todos "$PKG_R" >/dev/null 2>&1; then
                    COUNT_R=0
                else
                    COUNT_R=$?
                fi
            fi
            TODOS_OK_R="false"; [[ "$COUNT_R" -eq 0 ]] && TODOS_OK_R="true"
            [[ "$TODOS_OK_R" == "false" ]] && ALL_TODOS_OK="false"

            if [[ "$JSON_OUT" == "true" ]]; then
                [[ "$FIRST_ROW" -eq 1 ]] || CARRIERS_BLOCK+=","
                FIRST_ROW=0
                CARRIERS_BLOCK+=$'\n    '
                CARRIERS_BLOCK+='{"carrier": "'"$CONST"'", "package": "'"$PKG_R"'", "todosCount": '"$COUNT_R"', "todosOk": '"$TODOS_OK_R"'}'
            else
                printf "  %-12s pkg=%-12s todos=%s (count=%s)\n" \
                    "$CONST" "${PKG_R:-<missing>}" "$TODOS_OK_R" "$COUNT_R"
            fi
        done <<< "$CARRIER_ROWS"

        ALL_READY="false"
        if [[ "$ALL_TODOS_OK" == "true" && "$VALIDATE_OK" == "true" && "$TEST_ALL_OK" == "true" ]]; then
            ALL_READY="true"
        fi

        if [[ "$JSON_OUT" == "true" ]]; then
            FAILED_TESTS_ALL=$(extract_failed_tests_all)
            # For --ready --all the "failure reason" answers "did the suite
            # even compile?" — useful when an agent's edit broke a file
            # outside the carrier they're working on.
            if [[ "$RA_MVN_EXIT" == "0" ]]; then
                RA_FAILURE_REASON="null"
            elif [[ "$FAILED_TESTS_ALL" == "[]" ]]; then
                RA_FAILURE_REASON='"compile"'
            else
                RA_FAILURE_REASON='"test"'
            fi
            RA_SUMMARY=$(extract_mvn_error_summary "$RA_LOG")
            cat <<JSON
{
  "action": "ready-all",
  "validateOk": $VALIDATE_OK,
  "testAllOk": $TEST_ALL_OK,
  "failureReason": $RA_FAILURE_REASON,
  "failedTests": $FAILED_TESTS_ALL,
  "logPath": "$RA_LOG",
  "summary": $RA_SUMMARY,
  "carriers": [$CARRIERS_BLOCK
  ],
  "allReady": $ALL_READY
}
JSON
        else
            echo
            echo "Aggregate:"
            printf "  validate     : %s\n" "$VALIDATE_OK"
            printf "  mvn test (all): %s\n" "$TEST_ALL_OK"
            echo
            if [[ "$ALL_READY" == "true" ]]; then
                echo "✓ all carriers ready"
            else
                echo "✗ repo not ready — at least one gate above is failing"
            fi
        fi
        [[ "$ALL_READY" == "true" ]] && exit 0 || exit 1
    fi

    RESOLVED=$(resolve_carrier_pkg "$READY_TARGET" "$PROVIDER_DIR" "$IDS_FILE") || {
        echo "no provider/ package found for '$READY_TARGET'" >&2
        SUGGEST=$(suggest_carriers "$READY_TARGET" "$IDS_FILE" | tr '\n' ' ' | sed 's/ $//')
        [[ -n "$SUGGEST" ]] && echo "  did you mean: $SUGGEST" >&2
        exit 1
    }
    IFS=$'\t' read -r PKG CAMEL <<< "$RESOLVED"
    TEST_CLASS="${CAMEL}ProviderIntegrationTest"

    # Step 1: --todos must return 0. Capture count via re-invoking ourselves
    # so the source of truth (the --todos scanner) stays single. `$?` inside
    # `if ! cmd; then` returns the if-test status (0), not the original — use
    # the if/else form so the else-branch sees the real non-zero exit.
    if bash "$0" --todos "$PKG" >/dev/null 2>&1; then
        TODOS_COUNT=0
    else
        TODOS_COUNT=$?
    fi
    TODOS_OK="false"; [[ "$TODOS_COUNT" -eq 0 ]] && TODOS_OK="true"

    # Step 2: registry consistency.
    if bash "$0" --validate >/dev/null 2>&1; then
        VALIDATE_OK="true"
    else
        VALIDATE_OK="false"
    fi

    # Step 3: carrier-specific test. Always run so the JSON reports its outcome
    # even when earlier gates failed — agents see the full picture in one shot.
    # Pre-check the test class file: if absent (ChinaPost-style coverage via
    # the broader LogisticsRpcIntegrationTest), surface that explicitly rather
    # than running mvn and getting a "no tests matching pattern" surefire error.
    TEST_FILE_R="$REPO_ROOT/src/test/java/com/example/logistics/${TEST_CLASS}.java"
    READY_LOG="/tmp/new-provider-ready-${PKG}.log"
    if [[ ! -f "$TEST_FILE_R" ]]; then
        TEST_OK="false"
        TEST_FILE_PRESENT="false"
        : > "$READY_LOG"
        READY_MVN_EXIT="2"
    else
        TEST_FILE_PRESENT="true"
        # Pre-delete the stale surefire report — see --quick-test rationale.
        rm -f "$(_failed_tests_report_path "$TEST_CLASS")"
        if (cd "$REPO_ROOT" && mvn test -Dtest="$TEST_CLASS" -q 2>&1 | tee "$READY_LOG" >/dev/null); then
            TEST_OK="true"
            READY_MVN_EXIT="0"
        else
            TEST_OK="false"
            READY_MVN_EXIT="${PIPESTATUS[0]}"
        fi
    fi

    READY="false"
    if [[ "$TODOS_OK" == "true" && "$VALIDATE_OK" == "true" && "$TEST_OK" == "true" ]]; then
        READY="true"
    fi

    if [[ "$JSON_OUT" == "true" ]]; then
        FAILED_TESTS=$(extract_failed_tests_for_class "$TEST_CLASS")
        FAILURE_REASON=$(classify_mvn_failure "$READY_MVN_EXIT" "$TEST_CLASS" "$FAILED_TESTS")
        SUMMARY=$(extract_mvn_error_summary "$READY_LOG")
        cat <<JSON
{
  "action": "ready",
  "carrier": "$READY_TARGET",
  "package": "$PKG",
  "todosCount": $TODOS_COUNT,
  "todosOk": $TODOS_OK,
  "validateOk": $VALIDATE_OK,
  "testClass": "$TEST_CLASS",
  "testFilePresent": $TEST_FILE_PRESENT,
  "testOk": $TEST_OK,
  "failureReason": $FAILURE_REASON,
  "failedTests": $FAILED_TESTS,
  "logPath": "$READY_LOG",
  "summary": $SUMMARY,
  "ready": $READY
}
JSON
    else
        echo "Readiness check for '$READY_TARGET' (package: $PKG)"
        printf "  todos        : %s (count=%s)\n" "$TODOS_OK" "$TODOS_COUNT"
        printf "  validate     : %s\n" "$VALIDATE_OK"
        if [[ "$TEST_FILE_PRESENT" == "false" ]]; then
            printf "  test (%s) : false (no dedicated test class — add %s)\n" \
                "$TEST_CLASS" "src/test/java/com/example/logistics/${TEST_CLASS}.java"
        else
            printf "  test (%s) : %s\n" "$TEST_CLASS" "$TEST_OK"
        fi
        echo
        if [[ "$READY" == "true" ]]; then
            echo "✓ ready"
        else
            echo "✗ not ready — fix the failing step(s) above"
        fi
    fi
    [[ "$READY" == "true" ]] && exit 0 || exit 1
fi

# ---- --validate: drift-check LogisticsChannelIds.java vs AGENTS.md table --

if [[ "$VALIDATE_ONLY" == "true" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    IDS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/LogisticsChannelIds.java"
    AGENTS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/AGENTS.md"
    [[ -f "$IDS_FILE" && -f "$AGENTS_FILE" ]] || {
        echo "missing $IDS_FILE or $AGENTS_FILE" >&2; exit 1
    }

    ERRORS=0

    # Build set of (id, const) from code.
    CODE_PAIRS=$(grep -E '^\s*public static final long [A-Z_]+ = [0-9]+L;' "$IDS_FILE" \
        | sed -E 's/^[[:space:]]*public static final long ([A-Z_]+) = ([0-9]+)L;.*/\2 \1/' \
        | sort -n)

    # Build set of (id, const) from doc table rows like:
    #   | 1 | `LogisticsChannelIds.CHINA_POST` | `CHINA_POST` | `ChinaPostProvider` |
    DOC_PAIRS=$(grep -E '^\| [0-9]+ \| `LogisticsChannelIds\.[A-Z_]+`' "$AGENTS_FILE" \
        | sed -E 's/^\| ([0-9]+) \| `LogisticsChannelIds\.([A-Z_]+)`.*/\1 \2/' \
        | sort -n)

    if [[ "$CODE_PAIRS" != "$DOC_PAIRS" ]]; then
        echo "✗ DRIFT: LogisticsChannelIds.java and provider/AGENTS.md disagree" >&2
        echo "--- only in code ---" >&2
        comm -23 <(echo "$CODE_PAIRS") <(echo "$DOC_PAIRS") >&2 || true
        echo "--- only in AGENTS.md ---" >&2
        comm -13 <(echo "$CODE_PAIRS") <(echo "$DOC_PAIRS") >&2 || true
        ERRORS=$((ERRORS + 1))
    fi

    # Detect duplicate ids in code.
    DUP_IDS=$(printf '%s\n' "$CODE_PAIRS" | awk '{print $1}' | sort | uniq -d)
    if [[ -n "$DUP_IDS" ]]; then
        echo "✗ DUPLICATE channelId in LogisticsChannelIds.java: $DUP_IDS" >&2
        ERRORS=$((ERRORS + 1))
    fi

    # Detect non-positive ids.
    BAD_IDS=$(printf '%s\n' "$CODE_PAIRS" | awk '$1 <= 0 {print}')
    if [[ -n "$BAD_IDS" ]]; then
        echo "✗ non-positive channelId(s): $BAD_IDS" >&2
        ERRORS=$((ERRORS + 1))
    fi

    # Tracking-prefix collision: informational warning (does not affect exit
    # code). Two carriers issuing tracking numbers with the same prefix risk
    # track_number unique-constraint violations under concurrent allocation —
    # not silent (the provider's findByTrackNumber guard throws), but a
    # registration-time heads-up beats a 1-in-10^7 production exception.
    PROVIDER_DIR_V="$REPO_ROOT/src/main/java/com/example/logistics/provider"
    PREFIX_PAIRS=""
    while IFS= read -r line; do
        [[ -z "$line" ]] && continue
        id=$(echo "$line" | awk '{print $1}')
        const=$(echo "$line" | awk '{print $2}')
        [[ -z "$const" ]] && continue
        # Const → package (snake_lower or collapsed) and CamelCase class.
        pkg_lo=$(echo "$const" | tr '[:upper:]' '[:lower:]')
        pkg_collapsed=$(echo "$pkg_lo" | tr -d '_')
        if [[ -d "$PROVIDER_DIR_V/$pkg_lo" ]]; then
            pkg="$pkg_lo"
        elif [[ -d "$PROVIDER_DIR_V/$pkg_collapsed" ]]; then
            pkg="$pkg_collapsed"
        else
            continue
        fi
        camel=$(awk -v s="$const" 'BEGIN{
            n=split(s,p,"_"); out="";
            for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) tolower(substr(p[i],2));
            print out
        }')
        provider_file="$PROVIDER_DIR_V/$pkg/${camel}Provider.java"
        [[ -f "$provider_file" ]] || continue
        # 4-tier extraction lives in extract_tracking_prefix(); see header.
        prefix=$(extract_tracking_prefix "$provider_file" "$camel")
        [[ -z "$prefix" ]] && continue
        PREFIX_PAIRS+="$prefix $const"$'\n'
    done <<< "$CODE_PAIRS"
    PREFIX_COLLISIONS=$(echo "$PREFIX_PAIRS" | awk 'NF>0 {print $1}' | sort | uniq -d)
    if [[ -n "$PREFIX_COLLISIONS" ]]; then
        while IFS= read -r collide_prefix; do
            [[ -z "$collide_prefix" ]] && continue
            carriers=$(echo "$PREFIX_PAIRS" | awk -v p="$collide_prefix" '$1==p {print $2}' \
                | tr '\n' ',' | sed 's/,$//')
            echo "⚠  tracking-prefix \"$collide_prefix\" is shared by $carriers — concurrent allocation may collide on track_number unique constraint" >&2
        done <<< "$PREFIX_COLLISIONS"
    fi

    if [[ "$ERRORS" -eq 0 ]]; then
        echo "✓ registry consistent: $(printf '%s' "$CODE_PAIRS" | grep -c .) carrier(s) registered, no drift."
        exit 0
    fi
    exit 1
fi

# ---- --remove: inverse of scaffold; tears down everything --scaffold created --

if [[ -n "$REMOVE_TARGET" ]]; then
    REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
    SLUG="$REMOVE_TARGET"
    [[ "$SLUG" =~ ^[a-z][a-z0-9_]*$ ]] || {
        echo "--remove expects a lower_snake_case slug (e.g. aramex); got: $SLUG" >&2; exit 1
    }
    # Derive everything else from the slug, matching the scaffold's conventions.
    CAMEL=$(awk -v s="$SLUG" 'BEGIN{
        n=split(s,p,"_"); out="";
        for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) substr(p[i],2);
        print out
    }')
    CODE_UP=$(echo "$SLUG" | tr '[:lower:]' '[:upper:]')

    PROVIDER_DIR_PATH="$REPO_ROOT/src/main/java/com/example/logistics/provider/$SLUG"
    TEST_FILE_PATH="$REPO_ROOT/src/test/java/com/example/logistics/${CAMEL}ProviderIntegrationTest.java"
    IDS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/LogisticsChannelIds.java"
    AGENTS_FILE="$REPO_ROOT/src/main/java/com/example/logistics/provider/AGENTS.md"
    APP_YML="$REPO_ROOT/src/main/resources/application.yml"
    APP_TEST_YML="$REPO_ROOT/src/test/resources/application-test.yml"

    # Refuse to remove anything not present anywhere — almost always a typo.
    if [[ ! -d "$PROVIDER_DIR_PATH" ]] \
            && ! grep -qE "public static final long ${CODE_UP} = [0-9]+L;" "$IDS_FILE"; then
        echo "nothing to remove: no provider/$SLUG/ dir and no LogisticsChannelIds.$CODE_UP constant" >&2
        exit 1
    fi

    if [[ "$DRY_RUN" == "true" ]]; then
        echo "DRY RUN — would remove for slug '$SLUG':"
        [[ -d "$PROVIDER_DIR_PATH" ]] && echo "  - dir   : $PROVIDER_DIR_PATH"
        [[ -f "$TEST_FILE_PATH"    ]] && echo "  - test  : $TEST_FILE_PATH"
        grep -qE "public static final long ${CODE_UP} = [0-9]+L;" "$IDS_FILE" \
            && echo "  - const : LogisticsChannelIds.$CODE_UP (+ its preceding /** … */ comment)"
        grep -qE "^\| [0-9]+ \| \`LogisticsChannelIds\.${CODE_UP}\` \|" "$AGENTS_FILE" \
            && echo "  - agents: 1 row from provider/AGENTS.md registry table"
        grep -q "^  ${SLUG}:" "$APP_YML" \
            && echo "  - yml   : logistics.$SLUG block in application.yml"
        grep -q "^  ${SLUG}:" "$APP_TEST_YML" \
            && echo "  - yml   : logistics.$SLUG block in application-test.yml"
        echo
        echo "Re-run without --dry-run to apply."
        exit 0
    fi

    sed_inplace() {
        if sed --version >/dev/null 2>&1; then sed -i "$@"; else sed -i '' "$@"; fi
    }

    # 1. Java sources + integration test.
    rm -rf "$PROVIDER_DIR_PATH"
    rm -f  "$TEST_FILE_PATH"

    # 2. LogisticsChannelIds constant + its /** … */ comment line above it.
    sed_inplace -E \
        -e "/\/\\*\\* ${CODE_UP} —.* pattern [ABC],.*\\*\//d" \
        -e "/public static final long ${CODE_UP} = [0-9]+L;/d" \
        "$IDS_FILE"
    # Collapse any double-blank-line the deletion left.
    awk 'BEGIN{prev=""} { if ($0=="" && prev=="") next; print; prev=$0 }' \
        "$IDS_FILE" > "$IDS_FILE.tmp" && mv "$IDS_FILE.tmp" "$IDS_FILE"

    # 3. AGENTS.md registry row.
    sed_inplace -E "/^\| [0-9]+ \| \`LogisticsChannelIds\.${CODE_UP}\` \|/d" "$AGENTS_FILE"

    # 4. application.yml + application-test.yml blocks (idempotent; just drops the
    #    matching `^  <slug>:` block and its indented children, leaves the rest).
    for yml in "$APP_YML" "$APP_TEST_YML"; do
        [[ -f "$yml" ]] || continue
        awk -v slug="$SLUG" '
            $0 == "  " slug ":" { skip=1; next }
            skip && /^    / { next }
            skip { skip=0 }
            { print }
        ' "$yml" > "$yml.tmp" && mv "$yml.tmp" "$yml"
    done

    echo
    echo "✓ removed '$SLUG' (constant $CODE_UP, dir + test + AGENTS.md row + any yml block)"
    echo "  Verify with:"
    echo "    scripts/new-provider.sh --validate    # registry consistent?"
    echo "    scripts/verify.sh                     # full reset + tests"
    exit 0
fi

[[ -z "$NAME" || -z "$PATTERN" ]] && {
    echo "missing required flag (--name and --pattern are required; --code defaults to upper-cased --name)" >&2
    usage 1
}

# Validate shapes early.
[[ "$NAME" =~ ^[a-z][a-z0-9_]*$ ]] || {
    echo "--name must be lower_snake_case (e.g. china_post); got: $NAME" >&2; exit 1
}

# Auto-derive --code from --name when caller didn't supply one. This is what an
# AI agent would do by hand anyway (--name yto → --code YTO, --name china_post
# → --code CHINA_POST). Saves one required flag per scaffold invocation.
[[ -z "$CODE" ]] && CODE=$(echo "$NAME" | tr '[:lower:]' '[:upper:]')

[[ "$CODE" =~ ^[A-Z][A-Z0-9_]*$ ]] || {
    echo "--code must be UPPER_SNAKE_CASE (e.g. CHINA_POST); got: $CODE" >&2; exit 1
}
case "$PATTERN" in
    A|B|C) ;;
    *) echo "--pattern must be A, B, or C; got: $PATTERN" >&2; exit 1 ;;
esac

# ---- derive identifiers ----------------------------------------------------

# CamelCase derived from snake_case slug. china_post -> ChinaPost
CAMEL=$(awk -v s="$NAME" 'BEGIN{
    n=split(s,p,"_"); out="";
    for (i=1;i<=n;i++) out = out toupper(substr(p[i],1,1)) substr(p[i],2);
    print out
}')

# Constant slug used in LogisticsChannelIds.<HERE>. Same as $CODE.
ID_CONST="$CODE"

DEFAULT_PREFIX="${TRACKING_PREFIX:-$(echo "$CAMEL" | tr -dc 'A-Z' | cut -c1-3)}"
# Fall back if the CamelCase has fewer than 2 uppercase letters.
[[ ${#DEFAULT_PREFIX} -ge 2 ]] || DEFAULT_PREFIX=$(echo "$NAME" | tr '[:lower:]' '[:upper:]' | tr -dc 'A-Z' | cut -c1-3)
TRACKING_PREFIX="$DEFAULT_PREFIX"

# Default country list if caller didn't supply one (Pattern A/B/C all use it).
[[ -z "$COUNTRIES" ]] && COUNTRIES="US"
# First country becomes the "supported" literal in test fixtures.
FIRST_COUNTRY=$(printf '%s\n' "$COUNTRIES" | awk -F',' '{ gsub(/^ +| +$/,"",$1); print toupper($1) }')
# Java source-list: "US","GB","AE"
JAVA_COUNTRY_LIST=$(printf '%s\n' "$COUNTRIES" | awk '{
    n=split($0,p,","); s="";
    for (i=1;i<=n;i++) {
        gsub(/^ +| +$/, "", p[i]);
        if (length(p[i]) > 0) s = s (s==""?"":", ") "\"" p[i] "\"";
    }
    print s
}')
# Pick an "unsupported" country literal for the calcShipFee_unsupportedCountry
# test fixture. The template ships with "JP" hardcoded, but a carrier whose
# --country list contains JP (e.g. FedEx) would generate a test that
# immediately fails — JP would be served and the assertion code==104 would
# break. Walk a sample pool of common ISO 3166-1 alpha-2 codes and pick the
# first one NOT in $COUNTRIES; fall back to "ZZ" (user-assigned, never
# claimed by any real carrier) if every common code is supported.
UPPER_COUNTRIES=$(printf '%s\n' "$COUNTRIES" | awk '{
    n=split($0,p,","); out="";
    for (i=1;i<=n;i++) {
        gsub(/^ +| +$/, "", p[i]);
        if (length(p[i]) > 0) out = out (out==""?"":",") toupper(p[i]);
    }
    print out
}')
UNSUPPORTED_TEST_COUNTRY=""
for _candidate in JP BR FR IN ZW MX TR EG; do
    if ! printf ',%s,' "$UPPER_COUNTRIES" | grep -q ",${_candidate},"; then
        UNSUPPORTED_TEST_COUNTRY="$_candidate"
        break
    fi
done
[[ -z "$UNSUPPORTED_TEST_COUNTRY" ]] && UNSUPPORTED_TEST_COUNTRY="ZZ"

# ---- locate repo root ------------------------------------------------------

REPO_ROOT=$(cd "$(dirname "$0")/.." && pwd)
SRC_PROVIDER_DIR="$REPO_ROOT/src/main/java/com/example/logistics/provider"
TEST_DIR="$REPO_ROOT/src/test/java/com/example/logistics"
IDS_FILE="$SRC_PROVIDER_DIR/LogisticsChannelIds.java"
AGENTS_FILE="$SRC_PROVIDER_DIR/AGENTS.md"
APP_YML="$REPO_ROOT/src/main/resources/application.yml"
APP_TEST_YML="$REPO_ROOT/src/test/resources/application-test.yml"

[[ -f "$IDS_FILE" ]] || { echo "not in repo? missing $IDS_FILE" >&2; exit 1; }

TARGET_PKG_DIR="$SRC_PROVIDER_DIR/$NAME"
TEST_FILE="$TEST_DIR/${CAMEL}ProviderIntegrationTest.java"

# ---- uniqueness checks -----------------------------------------------------

if [[ -d "$TARGET_PKG_DIR" && "$FORCE" != "true" ]]; then
    echo "provider dir already exists: $TARGET_PKG_DIR (rerun with --force to overwrite)" >&2
    exit 1
fi
if grep -q "^[[:space:]]*public static final long $ID_CONST = " "$IDS_FILE" && [[ "$FORCE" != "true" ]]; then
    echo "constant $ID_CONST already declared in LogisticsChannelIds.java" >&2
    exit 1
fi
# Any provider already returning this providerCode?
if grep -rl "public static final String CODE = \"$CODE\"" "$SRC_PROVIDER_DIR" \
        | grep -v "/_template" | grep -q . ; then
    if [[ "$FORCE" != "true" ]]; then
        echo "providerCode \"$CODE\" is already in use" >&2
        exit 1
    fi
fi

# ---- pick next free channel id --------------------------------------------

NEXT_ID=$(grep -oE 'public static final long [A-Z_]+ = [0-9]+L;' "$IDS_FILE" \
    | grep -oE '[0-9]+L;' | tr -d 'L;' | sort -n | tail -1 \
    | awk '{ print $1 + 1 }')
[[ -n "$NEXT_ID" ]] || NEXT_ID=1

# ---- copy template, rename files, substitute tokens -----------------------

if [[ "$PATTERN" == "C" ]]; then
    SRC_TPL="$SRC_PROVIDER_DIR/_template_http"
    PROVIDER_SRC="$SRC_TPL/HttpSkeletonProvider.java.example"
    CLIENT_SRC="$SRC_TPL/HttpSkeletonClient.java.example"
    HTTPC_SRC="$SRC_TPL/HttpSkeletonHttpClient.java.example"
    FAKE_SRC="$SRC_TPL/HttpSkeletonFakeClient.java.example"
    RATE_SRC="$SRC_TPL/HttpSkeletonRate.java.example"
    TEST_SRC="$SRC_TPL/HttpSkeletonProviderIntegrationTest.java.example"
    OLD_PKG="com.example.logistics.provider._template_http"
    OLD_CAMEL="HttpSkeleton"
    OLD_CODE="HTTP_SKELETON"
    OLD_SNAKE="http_skeleton"
    OLD_PREFIX="SK"
    OLD_AUTH_KEY="http-skeleton-demo-key"
elif [[ "$PATTERN" == "A" ]]; then
    SRC_TPL="$SRC_PROVIDER_DIR/_template_pool"
    PROVIDER_SRC="$SRC_TPL/PoolSkeletonProvider.java.example"
    TEST_SRC="$SRC_TPL/PoolSkeletonProviderIntegrationTest.java.example"
    OLD_PKG="com.example.logistics.provider._template_pool"
    OLD_CAMEL="PoolSkeleton"
    OLD_CODE="POOL_SKELETON"
    OLD_SNAKE="pool_skeleton"
    OLD_PREFIX="SK"
    OLD_AUTH_KEY="pool-skeleton-demo-key"
else
    SRC_TPL="$SRC_PROVIDER_DIR/_template"
    PROVIDER_SRC="$SRC_TPL/SkeletonProvider.java.example"
    TEST_SRC="$SRC_TPL/SkeletonProviderIntegrationTest.java.example"
    OLD_PKG="com.example.logistics.provider._template"
    OLD_CAMEL="Skeleton"
    OLD_CODE="SKELETON"
    OLD_SNAKE="skeleton"
    OLD_PREFIX="SK"
    OLD_AUTH_KEY="skeleton-demo-key"
fi

NEW_PKG="com.example.logistics.provider.$NAME"
NEW_CAMEL="$CAMEL"
NEW_CODE="$CODE"
NEW_SNAKE="$NAME"
NEW_PREFIX="$TRACKING_PREFIX"
# Use a deterministic demo key the test can match.
NEW_AUTH_KEY="${NAME}-demo-key"
# Pattern A appSecret pair to NEW_AUTH_KEY — Pattern B/C templates only have
# a single apiKey so the secret variable is set but unused there.
NEW_AUTH_SECRET="${NAME}-demo-secret"
# Pattern A only: appSecret literal in the pool template. For B/C the sentinel
# never appears in the source, so the sed is a no-op.
if [[ "$PATTERN" == "A" ]]; then
    OLD_AUTH_SECRET="pool-skeleton-demo-secret"
else
    OLD_AUTH_SECRET="__no_secret_token_in_template__"
fi
# Pattern C: every Aramex/JT/UPS de-template commit replaced the same three
# template placeholders. Derive them from the slug here so the scaffold lands
# at 0 TODOs without follow-up edits.
#   header  : "X-Carrier-Api-Key"          → X-<Camel>-Api-Key
#   baseUrl : https://api.example.local    → https://api.<snake>.example.local
#   labelUrl: https://api.example.local/.. → https://api.<snake>.example.local/..
NEW_API_HOST="api.${NEW_SNAKE}.example.local"
if [[ -z "$API_KEY_HEADER" ]]; then
    API_KEY_HEADER="X-${NEW_CAMEL}-Api-Key"
fi

# ---- dry-run: print the plan and exit without mutating anything -----------

if [[ "$DRY_RUN" == "true" ]]; then
    # Compute repo-relative paths for cleaner machine output.
    PROV_FILE_REL="src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Provider.java"
    TEST_FILE_REL="src/test/java/com/example/logistics/${CAMEL}ProviderIntegrationTest.java"
    if [[ "$JSON_OUT" == "true" ]]; then
        # Build files[] for the chosen pattern.
        if [[ "$PATTERN" == "C" ]]; then
            FILES_JSON=$(printf '["%s","%s","%s","%s","%s","%s"]' \
                "$PROV_FILE_REL" \
                "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Client.java" \
                "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}HttpClient.java" \
                "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}FakeClient.java" \
                "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Rate.java" \
                "$TEST_FILE_REL")
            YML_JSON='["src/main/resources/application.yml","src/test/resources/application-test.yml"]'
        else
            FILES_JSON=$(printf '["%s","%s"]' "$PROV_FILE_REL" "$TEST_FILE_REL")
            YML_JSON='[]'
        fi
        COUNTRIES_JSON_DR=$(printf '%s' "$COUNTRIES" | awk -F',' '{
            out="["; for(i=1;i<=NF;i++){gsub(/^ +| +$/,"",$i); out=out (i>1?",":"") "\"" $i "\""} print out "]"
        }')
        cat <<JSON
{
  "action": "plan",
  "channelId": $NEXT_ID,
  "constant": "$ID_CONST",
  "providerCode": "$CODE",
  "pattern": "$PATTERN",
  "package": "$NEW_PKG",
  "providerClass": "${CAMEL}Provider",
  "files": $FILES_JSON,
  "ymlBlocks": $YML_JSON,
  "countries": $COUNTRIES_JSON_DR,
  "trackingPrefix": "$TRACKING_PREFIX",
  "applied": false
}
JSON
    else
        echo "DRY RUN — no files written. Planned actions for pattern $PATTERN:"
        echo "  channelId        : $NEXT_ID  (would register as LogisticsChannelIds.$ID_CONST)"
        echo "  new package      : $NEW_PKG"
        echo "  files to create  :"
        if [[ "$PATTERN" == "C" ]]; then
            echo "    - $TARGET_PKG_DIR/${CAMEL}Provider.java"
            echo "    - $TARGET_PKG_DIR/${CAMEL}Client.java"
            echo "    - $TARGET_PKG_DIR/${CAMEL}HttpClient.java"
            echo "    - $TARGET_PKG_DIR/${CAMEL}FakeClient.java"
            echo "    - $TARGET_PKG_DIR/${CAMEL}Rate.java"
            echo "    - $TEST_FILE"
            echo "  yml blocks       : logistics.$NAME → application.yml + application-test.yml"
        else
            echo "    - $TARGET_PKG_DIR/${CAMEL}Provider.java"
            echo "    - $TEST_FILE"
        fi
        echo "  edits to apply   :"
        echo "    - LogisticsChannelIds.java  +1 constant"
        echo "    - provider/AGENTS.md        +1 registry row"
        echo "  tracking prefix  : $TRACKING_PREFIX"
        echo "  countries        : $COUNTRIES"
        echo
        echo "Re-run without --dry-run to apply."
    fi
    exit 0
fi

mkdir -p "$TARGET_PKG_DIR"

# Portable in-place sed (GNU vs BSD).
sed_inplace() {
    if sed --version >/dev/null 2>&1; then
        sed -i "$@"
    else
        sed -i '' "$@"
    fi
}

# Substitute tokens that are safe to apply unconditionally. BSD sed treats
# `\b` as the backspace character, not a word boundary, so we cannot rely on
# it. Instead we lean on the fact that the four token variants
# (`HTTP_SKELETON`, `HttpSkeleton`, `http_skeleton`, `http-skeleton`) are
# pairwise non-substring — no replacement contaminates another.
rewrite() {
    local file="$1"

    # 1. Header comment template name (display name in defaultChannels seed).
    #    Replace the prefixed variants `Http Skeleton Carrier` / `Pool Skeleton
    #    Carrier` first, before the bare `Skeleton Carrier` fallback — otherwise
    #    that fallback would substring-match the suffix and leave a stray
    #    "Http "/"Pool " in front. Step 2's Camel-token sub then handles any
    #    remaining `HttpSkeleton`/`Skeleton`/`PoolSkeleton` identifier forms.
    sed_inplace -e "s|Http Skeleton Carrier|$NEW_CAMEL Carrier|g" "$file"
    sed_inplace -e "s|Pool Skeleton Carrier|$NEW_CAMEL Carrier|g" "$file"
    sed_inplace -e "s|Skeleton Carrier|$NEW_CAMEL Carrier|g" "$file"

    # 2. Package + token cases (UPPER, Camel, snake, kebab demo-key, kebab demo-secret).
    # The demo-secret substitution is a no-op for Pattern B/C (sentinel never present).
    sed_inplace \
        -e "s|$OLD_PKG|$NEW_PKG|g" \
        -e "s|$OLD_CODE|$NEW_CODE|g" \
        -e "s|$OLD_CAMEL|$NEW_CAMEL|g" \
        -e "s|$OLD_SNAKE|$NEW_SNAKE|g" \
        -e "s|$OLD_AUTH_KEY|$NEW_AUTH_KEY|g" \
        -e "s|$OLD_AUTH_SECRET|$NEW_AUTH_SECRET|g" \
        "$file"

    # 3. Tracking prefix — only inside quoted strings so we don't touch any
    #    matching CamelCase identifier the previous step already renamed.
    sed_inplace -e "s|\"$OLD_PREFIX\"|\"$NEW_PREFIX\"|g" "$file"

    # 4. Channel-id wiring (provider class): un-comment the import, replace
    #    the `-1L` sentinel with the real constant. The skeleton ships with:
    #      // import com.example.logistics.provider.LogisticsChannelIds;
    #      public static final long CHANNEL_ID = -1L;
    sed_inplace \
        -e "s|// import com.example.logistics.provider.LogisticsChannelIds;|import com.example.logistics.provider.LogisticsChannelIds;|" \
        -e "s|public static final long CHANNEL_ID = -1L;|public static final long CHANNEL_ID = LogisticsChannelIds.$ID_CONST;|" \
        "$file"

    # 5. Channel-id wiring (integration test): the test file uses a literal id
    #    so it stays import-free. The provider class still pulls from
    #    LogisticsChannelIds, so a divergence would only show up at startup
    #    (initializer collision check) or test boot (unknown channel) — both
    #    surface loud failures.
    sed_inplace \
        -e "s|private static final long ${NEW_CODE}_CHANNEL_ID = -1L;|private static final long ${NEW_CODE}_CHANNEL_ID = ${NEXT_ID}L;|" \
        "$file"

    # 6. SUPPORTED_COUNTRIES list (templates ship with US-only or US,DE,GB).
    sed_inplace \
        -e "s|Set.of(\"US\")|Set.of($JAVA_COUNTRY_LIST)|" \
        -e "s|Set.of(\"US\", \"DE\", \"GB\")|Set.of($JAVA_COUNTRY_LIST)|" \
        "$file"

    # 7. Test-file hardcoded country in CalcContext. Templates use "US" as the
    #    supported country in the rate-success test; if the user passed a
    #    non-US country list, that literal would point at an unsupported
    #    destination and the test would (correctly) fail. Swap it to the first
    #    country the user supplied. The unsupported-country test uses "JP" in
    #    the template — swap it to $UNSUPPORTED_TEST_COUNTRY, which we already
    #    picked above to be guaranteed-not-in-$COUNTRIES (or "ZZ" as a
    #    user-assigned-code fallback). This kills the silent
    #    `--country US,JP …` foot-gun where the generated test would fail on
    #    its first run because JP got served.
    # Two-pass via sentinel so a --country list starting with "JP"
    # (FIRST_COUNTRY==JP) doesn't cascade: without the sentinel, rule 2 turns
    # `…, "US"` into `…, "JP"`, then rule 5 turns *that* into the unsupported
    # placeholder, leaving both the served-country and unsupported-country
    # tests pointing at the same destination. Sentinel breaks the order
    # dependency: stamp JP → sentinel, then US → FIRST_COUNTRY, then sentinel →
    # UNSUPPORTED.
    sed_inplace \
        -e "s|, 300.0, \"JP\"|, 300.0, \"__UNSUP_TEST_COUNTRY__\"|g" \
        -e "s|, 800.0, \"JP\"|, 800.0, \"__UNSUP_TEST_COUNTRY__\"|g" \
        -e "s|, 300.0, \"US\"|, 300.0, \"$FIRST_COUNTRY\"|g" \
        -e "s|, 800.0, \"US\"|, 800.0, \"$FIRST_COUNTRY\"|g" \
        -e "s|, 1000.0, \"US\"|, 1000.0, \"$FIRST_COUNTRY\"|g" \
        -e "s|, 50_000.0, \"US\"|, 50_000.0, \"$FIRST_COUNTRY\"|g" \
        -e "s|__UNSUP_TEST_COUNTRY__|$UNSUPPORTED_TEST_COUNTRY|g" \
        "$file"

    # 7c. Pattern A: the template's `SUPPORTED_COUNTRIES = Set.of("US")` already
    #     gets rewritten by step 6 (shared Set.of-replacement) to the full
    #     --country list. The legacy `DEMO_COUNTRY = "US"` constant from the
    #     pre-multi-country template no longer exists, so no separate sub here.

    # 7b. Pattern C de-templating: every hand-written Pattern C carrier has
    #     already re-edited the same three placeholders post-scaffold
    #     (see commit 06adbc1 "de-template Aramex and JT" + UPS round). Derive
    #     them from the slug here so the scaffold lands at 0 TODOs.
    #       "X-Carrier-Api-Key"           → "X-<Camel>-Api-Key" (or --api-key-header)
    #       https://api.example.local     → https://api.<snake>.example.local
    #     The Camel-cased default is what Aramex/JT picked organically; brands
    #     wanting different caps (FedEx → X-FedEx, UPS → X-UPS) pass
    #     --api-key-header explicitly. Both substitutions are pure literal
    #     replacements — no regex anchoring, no order sensitivity.
    sed_inplace \
        -e "s|\"X-Carrier-Api-Key\"|\"$API_KEY_HEADER\"|g" \
        -e "s|api\\.example\\.local|$NEW_API_HOST|g" \
        "$file"

    # 8. Strip stale TODO lines that referred to steps the script already did
    #    (un-comment LogisticsChannelIds import, replace -1L, fill countries,
    #    match CHANNEL_ID and tracking prefix). Keep TODOs for parts the user
    #    still needs to write (rate logic, auth_json shape, real HTTP endpoints).
    #
    #    Rule of thumb: if the script already resolved the next line, the TODO
    #    above it is dead weight — strip it. Stale TODOs mislead an AI agent
    #    into thinking work remains where it doesn't.
    sed_inplace \
        -e '/^\/\/ TODO uncomment after adding your YOUR_CARRIER constant/d' \
        -e '/^[[:space:]]*\/\/ TODO: add YOUR_CARRIER to LogisticsChannelIds and replace -1L below\./d' \
        -e '/^[[:space:]]*\/\/ TODO: add a YOUR_CARRIER constant to LogisticsChannelIds and replace the -1L sentinel/d' \
        -e '/^[[:space:]]*\/\/ TODO: list every country this carrier ships to\./d' \
        -e '/^[[:space:]]*\/\/ TODO: list every country this carrier ships to\. Used by calcShipFee/d' \
        -e "/^[[:space:]]*\/\/ TODO: match ${NEW_CAMEL}Provider\.CHANNEL_ID/d" \
        -e "/^[[:space:]]*\/\/ TODO: match the prefix you set in ${NEW_CAMEL}FakeClient\.TRACKING_PREFIX/d" \
        -e "/^[[:space:]]*\/\/ TODO: must satisfy ${NEW_CAMEL}Provider#checkAuth against the channel seed\./d" \
        -e "/^[[:space:]]*\/\/ TODO: pick a country in ${NEW_CAMEL}Provider\.SUPPORTED_COUNTRIES and a weight\./d" \
        -e '/^[[:space:]]*\/\/ TODO: stable uppercase carrier code, e\.g\. "FEDEX"\. Must be unique across providers\./d' \
        -e '/^[[:space:]]*\/\/ TODO: stable uppercase carrier code, e\.g\. "FEDEX"\. MUST be unique across every$/d' \
        -e '/^[[:space:]]*\/\/ @Component LogisticsProvider — duplicate is a startup-fail in DefaultLogisticsService\.$/d' \
        -e '/^[[:space:]]*\/\/ TODO: at least one ChannelSeed, otherwise the channel must be created out-of-band$/d' \
        -e '/^[[:space:]]*\/\/ (the initializer logs a WARN if you return an empty list)\.$/d' \
        -e '/^[[:space:]]*\/\/ TODO: pick a tracking-number prefix recognisable for your carrier\./d' \
        -e '/^[[:space:]]*\/\/ TODO: rename to whatever header your carrier uses\.$/d' \
        -e '/^[[:space:]]*\/\/ === PATTERN B EXAMPLE — delete and rewrite if you picked A or C ===$/d' \
        -e '/^[[:space:]]*\/\/ below with LogisticsChannelIds\.YOUR_CARRIER\.$/d' \
        -e '/^[[:space:]]*\/\/[[:space:]]*- Leaving -1L will fail startup with a clear error/d' \
        -e '/^[[:space:]]*\/\/[[:space:]]*rejects non-positive ids)\.$/d' \
        -e '/^[[:space:]]*\/\/[[:space:]]*- Reusing another provider'\''s id will fail startup naming both providers\.$/d' \
        -e '/^[[:space:]]*\/\/ with UNSUPPORTED_COUNTRY\. Delete this if your carrier accepts everywhere\.$/d' \
        "$file"

    # 9. Strip the leading `// ====== HOW TO USE ... ======` framed header.
    #    It is instructions for someone hand-copying the template; scaffolded
    #    files don't need it (and an AI reading the file shouldn't be told to
    #    "Copy this file to provider/<yours>/..." when it's already there).
    sed_inplace -e '/^\/\/ =====/,/^\/\/ =====/d' "$file"

    # 10. Strip the PATTERN A/B/C decision-tree block in the Pattern-B template.
    #     The block is a class-level explainer enumerating the three patterns
    #     so a human picking-by-hand can choose one. After scaffolding the
    #     pattern is already chosen (via --pattern), so the block is dead
    #     weight that clutters the file. It is bounded by 4-dash separator
    #     lines and contains 3 sections (PATTERN A, B, C).
    awk '
        BEGIN { in_block = 0; seen_c = 0; pending = "" }
        # Detect the opening separator + the next line being the PATTERN A header.
        /^[[:space:]]*\/\/ -{20,}$/ && in_block == 0 {
            pending = $0
            if ((getline nxt) > 0) {
                if (nxt ~ /^[[:space:]]*\/\/ PATTERN [ABC] — /) {
                    in_block = 1
                    pending = ""
                    next
                }
                print pending
                print nxt
                pending = ""
                next
            }
            print pending
            pending = ""
            next
        }
        in_block && /^[[:space:]]*\/\/ PATTERN C — / { seen_c = 1 }
        in_block && seen_c && /^[[:space:]]*\/\/ -{20,}$/ {
            in_block = 0
            seen_c = 0
            next
        }
        in_block { next }
        { print }
    ' "$file" > "$file.tmp" && mv "$file.tmp" "$file"
}

copy_one() {
    local src="$1" dst="$2"
    cp "$src" "$dst"
    rewrite "$dst"
}

if [[ "$PATTERN" == "C" ]]; then
    copy_one "$PROVIDER_SRC" "$TARGET_PKG_DIR/${CAMEL}Provider.java"
    copy_one "$CLIENT_SRC"   "$TARGET_PKG_DIR/${CAMEL}Client.java"
    copy_one "$HTTPC_SRC"    "$TARGET_PKG_DIR/${CAMEL}HttpClient.java"
    copy_one "$FAKE_SRC"     "$TARGET_PKG_DIR/${CAMEL}FakeClient.java"
    copy_one "$RATE_SRC"     "$TARGET_PKG_DIR/${CAMEL}Rate.java"
    copy_one "$TEST_SRC"     "$TEST_FILE"
else
    copy_one "$PROVIDER_SRC" "$TARGET_PKG_DIR/${CAMEL}Provider.java"
    copy_one "$TEST_SRC"     "$TEST_FILE"
fi

# ---- register channel id in LogisticsChannelIds.java ----------------------

# Insert the new constant just before the trailing private ctor.
awk -v name="$ID_CONST" -v id="$NEXT_ID" -v code="$CODE" -v pattern="$PATTERN" '
    /private LogisticsChannelIds\(\)/ && !inserted {
        print "    /** " code " — pattern " pattern ", scaffolded by scripts/new-provider.sh. */"
        print "    public static final long " name " = " id "L;"
        print ""
        inserted = 1
    }
    { print }
' "$IDS_FILE" > "$IDS_FILE.tmp" && mv "$IDS_FILE.tmp" "$IDS_FILE"

# ---- update provider/AGENTS.md table --------------------------------------

# Find the "| next | _add your constant_ |" placeholder row and insert a new
# row above it. (The literal was "5+" in Round 0 — at the time it matched the
# real next-free id — and drifted into staleness over 16 rounds of carrier
# additions. The "next" literal is drift-proof: meaning never depends on the
# current count.)
if grep -q '| next |' "$AGENTS_FILE"; then
    awk -v id="$NEXT_ID" -v const_name="LogisticsChannelIds.$ID_CONST" \
        -v code="$CODE" -v cls="${CAMEL}Provider" '
        /^\| next \|/ && !inserted {
            print "| " id " | `" const_name "` | `" code "` | `" cls "` |"
            inserted = 1
        }
        { print }
    ' "$AGENTS_FILE" > "$AGENTS_FILE.tmp" && mv "$AGENTS_FILE.tmp" "$AGENTS_FILE"
fi

# ---- Pattern C: wire application.yml + application-test.yml ---------------

append_yaml_block() {
    local file="$1"
    if grep -q "^  ${NAME}:" "$file"; then
        return 0
    fi
    cat >> "$file" <<YAML
  ${NAME}:
    client: fake
    base-url: https://api.${NAME}.example.local
YAML
}

if [[ "$PATTERN" == "C" ]]; then
    append_yaml_block "$APP_YML"
    append_yaml_block "$APP_TEST_YML"
fi

# ---- summary --------------------------------------------------------------

PROV_FILE_REL="src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Provider.java"
TEST_FILE_REL="src/test/java/com/example/logistics/${CAMEL}ProviderIntegrationTest.java"

# Pattern-specific next-step nudges, shared by text and JSON output.
if [[ "$PATTERN" == "A" ]]; then
    NEXT_STEPS=(
        "replace demo pool seeds in ${CAMEL}Provider#bootstrapDemoData with real vendor manifest"
        "tune seeded fee-rule weight bands / countries to your carrier's actual tariff"
        "auth_json shape if your carrier needs more than {appKey,appSecret}"
    )
else
    NEXT_STEPS=(
        "rate logic in calcShipFee (templates return a flat fake fee)"
        "auth_json shape if your carrier needs more than {\"apiKey\":\"…\"}"
    )
fi
if [[ "$PATTERN" == "C" ]]; then
    NEXT_STEPS+=("Pattern C: real HTTP endpoints in ${CAMEL}HttpClient (template assumes /shipments + /rates)")
fi

VERIFY_EXIT=""
if [[ "$JSON_OUT" == "true" ]]; then
    # With --json, run verify (if requested) BEFORE emitting JSON so the exit
    # code can be folded into the document. Verify output goes to stderr so
    # agents reading stdout get a single clean JSON blob.
    if [[ "$RUN_VERIFY" == "true" ]]; then
        if bash "$REPO_ROOT/scripts/verify.sh" >&2; then
            VERIFY_EXIT=0
        else
            VERIFY_EXIT=$?
        fi
    fi
    if [[ "$PATTERN" == "C" ]]; then
        FILES_JSON=$(printf '["%s","%s","%s","%s","%s","%s"]' \
            "$PROV_FILE_REL" \
            "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Client.java" \
            "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}HttpClient.java" \
            "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}FakeClient.java" \
            "src/main/java/com/example/logistics/provider/$NAME/${CAMEL}Rate.java" \
            "$TEST_FILE_REL")
        YML_JSON='["src/main/resources/application.yml","src/test/resources/application-test.yml"]'
    else
        FILES_JSON=$(printf '["%s","%s"]' "$PROV_FILE_REL" "$TEST_FILE_REL")
        YML_JSON='[]'
    fi
    NEXT_STEPS_JSON=$(printf '%s\n' "${NEXT_STEPS[@]}" | python3 -c '
import json, sys
print(json.dumps([l.rstrip("\n") for l in sys.stdin if l.strip()]))
')
    COUNTRIES_JSON_SU=$(printf '%s' "$COUNTRIES" | awk -F',' '{
        out="["; for(i=1;i<=NF;i++){gsub(/^ +| +$/,"",$i); out=out (i>1?",":"") "\"" $i "\""} print out "]"
    }')
    # Emit final JSON blob. `nextCommand` points the agent at the obvious next
    # step (list remaining TODOs for the just-scaffolded carrier).
    printf '{\n'
    printf '  "action": "scaffolded",\n'
    printf '  "channelId": %s,\n' "$NEXT_ID"
    printf '  "constant": "%s",\n' "$ID_CONST"
    printf '  "providerCode": "%s",\n' "$CODE"
    printf '  "pattern": "%s",\n' "$PATTERN"
    printf '  "package": "%s",\n' "$NEW_PKG"
    printf '  "providerClass": "%sProvider",\n' "$CAMEL"
    printf '  "files": %s,\n' "$FILES_JSON"
    printf '  "ymlBlocks": %s,\n' "$YML_JSON"
    printf '  "countries": %s,\n' "$COUNTRIES_JSON_SU"
    printf '  "trackingPrefix": "%s",\n' "$TRACKING_PREFIX"
    if [[ "$PATTERN" == "C" ]]; then
        printf '  "apiKeyHeader": "%s",\n' "$API_KEY_HEADER"
    fi
    printf '  "nextSteps": %s,\n' "$NEXT_STEPS_JSON"
    printf '  "nextCommand": "scripts/new-provider.sh --todos %s"' "$NAME"
    if [[ -n "$VERIFY_EXIT" ]]; then
        printf ',\n  "verifyExit": %s,\n' "$VERIFY_EXIT"
        if [[ "$VERIFY_EXIT" == "0" ]]; then
            printf '  "verifyPassed": true\n'
        else
            printf '  "verifyPassed": false\n'
        fi
    else
        printf '\n'
    fi
    printf '}\n'
    # Propagate verify failure as the script's exit code so agents reading the
    # exit can short-circuit without re-parsing JSON.
    [[ -n "$VERIFY_EXIT" && "$VERIFY_EXIT" != "0" ]] && exit "$VERIFY_EXIT"
    exit 0
fi

echo
echo "✓ scaffolded $PATTERN-pattern provider '$CODE'"
echo "  channelId       : $NEXT_ID  (registered in LogisticsChannelIds.$ID_CONST)"
echo "  package         : $NEW_PKG"
echo "  provider class  : $TARGET_PKG_DIR/${CAMEL}Provider.java"
echo "  integration test: $TEST_FILE"
if [[ "$PATTERN" == "C" ]]; then
    echo "  config namespace: logistics.$NAME (added to application.yml + application-test.yml)"
fi
echo "  countries seeded: $COUNTRIES"
echo "  tracking prefix : $TRACKING_PREFIX"
echo
echo "Next steps you may still want to customise inside the generated files:"
for step in "${NEXT_STEPS[@]}"; do
    echo "  - $step"
done
echo
if [[ "$RUN_VERIFY" == "true" ]]; then
    echo
    echo "==> --verify: running scripts/verify.sh"
    bash "$REPO_ROOT/scripts/verify.sh"
else
    echo "Verify:"
    echo "  scripts/verify.sh                    # canonical (registry + clean test + idempotency)"
    echo "  scripts/new-provider.sh --verify …   # or pass --verify next time to auto-run it"
    echo "  scripts/new-provider.sh --todos $NAME   # remaining TODOs for this carrier"
fi
