# Adding a new logistics provider

This is the single source of truth for adding a carrier. The top-level README links here.
The router (`DefaultLogisticsService`) needs zero changes — Spring DI auto-discovers your `@Component`.

## TL;DR — what you must write

A new provider is **one Java file** (Patterns A/B) or a five-file group (Pattern C, HTTP
carrier) in a new sibling package under `provider/`:

```
provider/
├── LogisticsProvider.java          (contract — don't touch)
├── LogisticsResultCode.java        (status codes — don't touch)
├── LogisticsChannelIds.java        (claimed channelId constants — register yours here)
├── AuthJsons.java                  (auth parse helper — don't touch)
├── ChannelSeed.java                (seed record — don't touch)
├── TrackNumberPoolIds.java         (registry-pattern row-id generator — don't touch)
├── LogisticsChannelInitializer.java (startup seeder + guard rails — don't touch)
├── _template/                       (copy-paste skeleton — Pattern B, registry-on-allocate)
│   ├── SkeletonProvider.java.example
│   └── SkeletonProviderIntegrationTest.java.example
├── _template_pool/                  (copy-paste skeleton — Pattern A, pre-seeded pool)
│   ├── PoolSkeletonProvider.java.example
│   └── PoolSkeletonProviderIntegrationTest.java.example
├── _template_http/                  (copy-paste skeleton — Pattern C, HTTP carrier)
│   ├── HttpSkeletonProvider.java.example
│   ├── HttpSkeletonClient.java.example
│   ├── HttpSkeletonHttpClient.java.example
│   ├── HttpSkeletonFakeClient.java.example
│   ├── HttpSkeletonRate.java.example
│   └── HttpSkeletonProviderIntegrationTest.java.example
├── chinapost/ChinaPostProvider.java (legacy pool-based reference, hand-written before _template_pool/)
├── usps/UspsProvider.java           (reference template, registry-based, no network)
├── dhl/                             (reference template, HTTP carrier)
│   ├── DhlProvider.java
│   ├── DhlClient.java + DhlHttpClient.java + DhlFakeClient.java + DhlRate.java
├── fedex/                           (reference template, HTTP carrier, multi-region)
│   ├── FedexProvider.java
│   ├── FedexClient.java + FedexHttpClient.java + FedexFakeClient.java + FedexRate.java
└── <yours>/<Yours>Provider.java     ← you write this
```

**Fastest path: run the scaffold script.** One command does the whole copy/rename/register
ritual; what's left is carrier-specific business logic.

### Pattern picker (answer one question)

| If your carrier… | Pick | How |
|---|---|---|
| Pre-issues tracking numbers in batches (e-packet, vendor-supplied pool) | **A** | `--pattern A` (uses `_template_pool/`, see `ChinaPostProvider` / `EmsProvider` for references) |
| Generates tracking numbers locally with a known format, no HTTP needed | **B** | `--pattern B` (see `UspsProvider`, `YtoProvider`) |
| Calls a remote carrier API to get tracking numbers / labels / rates | **C** | `--pattern C` (see `DhlProvider`, `FedexProvider`, `AramexProvider`) |

Full pattern contracts live in [§ Contract: `track_number_pool`](#contract-track_number_pool) below.

```bash
# Discover state first (no flags required):
scripts/new-provider.sh --list             # registered carriers, including prefix + #ctry columns
scripts/new-provider.sh --list --json      # same, JSON. Each carrier carries trackingPrefix +
                                            # countryCount so a single call gives the full survey
                                            # table without looping --info per carrier.
scripts/new-provider.sh --info <slug>      # one-carrier dump (pattern, countries, auth shape, …)
scripts/new-provider.sh --info <slug> --json  # JSON form of --info
scripts/new-provider.sh --validate         # registry drift check (code ↔ AGENTS.md). Also emits
                                            # ⚠ stderr warnings for tracking-prefix collisions
                                            # across carriers — advisory, doesn't change exit code.

# Preview before mutating:
scripts/new-provider.sh --name <slug> --pattern <A|B|C> \
                        [--code <CODE>] [--country US,GB,AE] [--tracking-prefix XY] --dry-run
scripts/new-provider.sh --name <slug> --pattern <A|B|C> --dry-run --json  # JSON plan, applied=false

# Actually scaffold (and prove green in one step with --verify):
scripts/new-provider.sh --name <slug> --pattern <A|B|C> --verify \
                        [--code <CODE>] [--country US,GB,AE] [--tracking-prefix XY]
scripts/new-provider.sh --name <slug> --pattern <A|B|C> --verify --json  # JSON on stdout, mvn on stderr

# After scaffolding, list the remaining TODOs (exit code = count, 0 = ready):
scripts/new-provider.sh --todos <slug>            # text
scripts/new-provider.sh --todos <slug> --json     # array of {file,line,kind,text}

# Tight iteration (~5s) while editing one carrier — runs only that test:
scripts/new-provider.sh --quick-test <slug>            # text
scripts/new-provider.sh --quick-test <slug> --json     # {testClass, exit, passed}

# "Is this carrier done?" — composite gate over todos + validate + carrier test:
scripts/new-provider.sh --ready <slug>                 # text
scripts/new-provider.sh --ready <slug> --json          # {todosCount, validateOk, testOk, ready}

# Repo-wide: every carrier's todos + validate + full mvn test:
scripts/new-provider.sh --ready --all                  # CI/pre-commit gate
scripts/new-provider.sh --ready --all --json           # {validateOk, testAllOk, carriers[], allReady}
```

`--info` and `--todos` accept the SCREAMING constant (`FEDEX`), the underscored slug
(`china_post`), or the collapsed package name (`chinapost`).

`--info` reports channelId, pattern, providerCode, package location, supported countries
(parsed from `SUPPORTED_COUNTRIES`), auth shape (`apiKey` vs `appKey+appSecret`), fake/http
client presence, and `application.yml` block presence.

`--todos` scans the carrier's source + test files for surviving `TODO:` markers and any
`-1L` sentinels. The exit code equals the TODO count — `0` means the carrier is ready to
verify. The text/JSON forms include `file:line` so an AI agent can jump straight to the next
edit without re-grepping.

The `--json` scaffold output (`--name … --json`) emits one document with `action`,
`channelId`, `package`, `providerClass`, `files[]`, `ymlBlocks[]`, `countries[]`,
`nextSteps[]`, and `nextCommand`. When combined with `--verify`, `verifyExit` and
`verifyPassed` are folded in so an agent reads success in one shot.

`--quick-test` runs only the carrier's integration test class (`mvn test -Dtest=…`) — ~5s
versus `verify.sh`'s ~15s full reset + double-test. Use it on the inner edit/test loop;
fall back to `verify.sh` once before committing.

`--ready` is the single command an agent runs to declare "done": it succeeds (exit 0,
`ready:true`) only when `--todos` returns 0, `--validate` passes, and the carrier's
integration test passes. Unknown slugs surface a `did you mean:` suggestion before
exiting.

`--ready --all` is the repo-wide variant — the natural CI / pre-commit gate. It scans
every registered carrier's TODOs, runs `--validate` once, runs the full `mvn test` once,
and aggregates. Exit 0 + `allReady:true` means the branch is shippable. The per-carrier
breakdown in `carriers[]` pinpoints which carrier is blocking.

### Failure-state JSON contract

`--quick-test`, `--ready`, and `--ready --all` all carry the same diagnostic
envelope so an agent that just made an edit can resolve the failure
without abandoning `--json` mode:

| Field | Type | Meaning |
|---|---|---|
| `failureReason` | `"compile"` / `"test"` / `null` | derived from whether mvn produced a fresh surefire report |
| `failedTests` | `string[]` | per-class: method names; `--ready --all`: `"Class.method"` |
| `summary` | `string` | first actionable `[ERROR]` line from the captured mvn log (compile errors include file path + line+col) |
| `logPath` | `string` | deterministic `/tmp/...` path to the full mvn output — `Read` it for more than the single-line summary |

The script pre-deletes the carrier's stale surefire report before each
mvn run so `failureReason="compile"` is honest — an absent report means
mvn never got past javac on this run, never a leftover from earlier.

Example — agent introduces a typo in `HttpClient.java`:

```json
{
  "passed": false,
  "failureReason": "compile",
  "failedTests": [],
  "summary": "[ERROR] .../ZzCfHttpClient.java:[37,50] cannot find symbol",
  "logPath": "/tmp/new-provider-quick-test-zz_cf.log"
}
```

Example — agent's edit compiled but broke an assertion:

```json
{
  "passed": false,
  "failureReason": "test",
  "failedTests": ["calcShipFee_servedCountry_returnsFakeRate"],
  "summary": "[ERROR] Tests run: 6, Failures: 1, ...",
  "logPath": "/tmp/new-provider-quick-test-zz_fail.log"
}
```

`--code` defaults to upper-cased `--name` (`yto` → `YTO`, `china_post` → `CHINA_POST`). Pass it
explicitly only when the carrier's `providerCode` differs from the package slug.

The script:
- picks the next free channel id by reading `LogisticsChannelIds.java`
- copies `_template/` (Pattern B) or `_template_http/` (Pattern C) into `provider/<slug>/`
- drops the `.example` suffix, rewrites the `package` line, substitutes every token
  (`HttpSkeleton`/`HTTP_SKELETON`/`http_skeleton`/`http-skeleton-demo-key`) consistently
- inserts the new `LogisticsChannelIds.<CODE>` constant + un-comments the import + replaces the
  `-1L` sentinel
- appends a row to the channel-id registry table below
- (Pattern C only) appends a `logistics.<slug>` block to `application.yml` and `application-test.yml`
- (Pattern C only) auto-substitutes the `API_KEY_HEADER` literal to `X-<Camel>-Api-Key`
  (override via `--api-key-header X-FedEx-Api-Key`) and replaces `https://api.example.local`
  with `https://api.<slug>.example.local` in both `*HttpClient.java` (`@Value` default) and
  `*FakeClient.java` (label URL) so the carrier lands at **0 TODOs**, `--ready:true` out of the box
- strips stale TODO lines + the `// =====` HOW-TO-USE header so generated files are drop-in clean
- prints the next-step TODOs left for you (empty for a default-Pattern-A or default-Pattern-C scaffold)

> **Pattern A scaffolding.** `_template_pool/` ships a working pool-based provider:
> appKey+appSecret auth, `@EventListener(ApplicationReadyEvent.class)` seed that inserts
> {`POOL_SIZE` = 5} demo pool rows + three weight-banded fee rules, idempotent on re-boot
> via `findByTrackNumber`. Pool / fee-rule row IDs derive as `CHANNEL_ID * 1000 + i` so
> multiple Pattern A carriers cannot collide in `track_number_pool` or `ship_fee_rule`.
> `ChinaPostProvider` predates the template and is the legacy reference; new pool carriers
> go through `--pattern A`.

**Manual path (still supported).** If you prefer to copy by hand, the layout above lists every
file. Drop the `.example` suffix on each, change the `package` line, fill in every TODO. Add your
`YOUR_CARRIER = nL;` constant to `LogisticsChannelIds.java` and use it for `CHANNEL_ID`. The
skeleton ships with `CHANNEL_ID = -1L` so startup fails loudly if you forget to replace it.

You do **not** edit:
- `DefaultLogisticsService.java` (router resolves by `providerCode()`)
- `schema.sql` (DDL only — no per-provider seed lives here)
- `LogisticsController.java`
- Any DTO

## ChannelId registry

`ChannelSeed.id` must be globally unique and positive. `LogisticsChannelInitializer` fails
startup if any two providers claim the same id (naming both offenders) or if any seed has a
non-positive id (catches a forgotten `-1L` skeleton sentinel).

The authoritative registry lives in code at
[`LogisticsChannelIds.java`](LogisticsChannelIds.java). Add your constant there before you
reference it from your provider's `CHANNEL_ID` field, and keep this table in sync:

| channelId | constant | providerCode | provider class |
|---|---|---|---|
| 1 | `LogisticsChannelIds.CHINA_POST` | `CHINA_POST` | `ChinaPostProvider` |
| 2 | `LogisticsChannelIds.USPS` | `USPS` | `UspsProvider` |
| 3 | `LogisticsChannelIds.DHL` | `DHL` | `DhlProvider` |
| 4 | `LogisticsChannelIds.FEDEX` | `FEDEX` | `FedexProvider` |
| 5 | `LogisticsChannelIds.ARAMEX` | `ARAMEX` | `AramexProvider` |
| 6 | `LogisticsChannelIds.YTO` | `YTO` | `YtoProvider` |
| 7 | `LogisticsChannelIds.JT` | `JT` | `JtProvider` |
| 8 | `LogisticsChannelIds.UPS` | `UPS` | `UpsProvider` |
| 9 | `LogisticsChannelIds.SF_EXPRESS` | `SF_EXPRESS` | `SfExpressProvider` |
| 10 | `LogisticsChannelIds.EMS` | `EMS` | `EmsProvider` |
| 11 | `LogisticsChannelIds.YAMATO` | `YAMATO` | `YamatoProvider` |
| 12 | `LogisticsChannelIds.ROYAL_MAIL` | `ROYAL_MAIL` | `RoyalMailProvider` |
| 13 | `LogisticsChannelIds.CANADA_POST` | `CANADA_POST` | `CanadaPostProvider` |
| 14 | `LogisticsChannelIds.DPD` | `DPD` | `DpdProvider` |
| 15 | `LogisticsChannelIds.AUSTRALIA_POST` | `AUSTRALIA_POST` | `AustraliaPostProvider` |
| 16 | `LogisticsChannelIds.CAINIAO` | `CAINIAO` | `CainiaoProvider` |
| 17 | `LogisticsChannelIds.INDIA_POST` | `INDIA_POST` | `IndiaPostProvider` |
| 18 | `LogisticsChannelIds.CORREIOS` | `CORREIOS` | `CorreiosProvider` |
| 19 | `LogisticsChannelIds.POSTNORD` | `POSTNORD` | `PostnordProvider` |
| 20 | `LogisticsChannelIds.GLS` | `GLS` | `GlsProvider` |
| 21 | `LogisticsChannelIds.SINGAPORE_POST` | `SINGAPORE_POST` | `SingaporePostProvider` |
| 22 | `LogisticsChannelIds.AMAZON_LOGISTICS` | `AMAZON_LOGISTICS` | `AmazonLogisticsProvider` |
| 23 | `LogisticsChannelIds.POCHTA_RUSSIA` | `POCHTA_RUSSIA` | `PochtaRussiaProvider` |
| 24 | `LogisticsChannelIds.SAPO` | `SAPO` | `SapoProvider` |
| 25 | `LogisticsChannelIds.NZ_POST` | `NZ_POST` | `NzPostProvider` |
| 26 | `LogisticsChannelIds.CJ_LOGISTICS` | `CJ_LOGISTICS` | `CjLogisticsProvider` |
| 27 | `LogisticsChannelIds.HK_POST` | `HK_POST` | `HkPostProvider` |
| 28 | `LogisticsChannelIds.SEPOMEX` | `SEPOMEX` | `SepomexProvider` |
| 29 | `LogisticsChannelIds.ISRAEL_POST` | `ISRAEL_POST` | `IsraelPostProvider` |
| 30 | `LogisticsChannelIds.POS_INDONESIA` | `POS_INDONESIA` | `PosIndonesiaProvider` |
| 31 | `LogisticsChannelIds.THAILAND_POST` | `THAILAND_POST` | `ThailandPostProvider` |
| 32 | `LogisticsChannelIds.VIETNAM_POST` | `VIETNAM_POST` | `VietnamPostProvider` |
| 33 | `LogisticsChannelIds.EGYPT_POST` | `EGYPT_POST` | `EgyptPostProvider` |
| 34 | `LogisticsChannelIds.SAUDI_POST` | `SAUDI_POST` | `SaudiPostProvider` |
| 35 | `LogisticsChannelIds.JAPAN_POST` | `JAPAN_POST` | `JapanPostProvider` |
| 36 | `LogisticsChannelIds.KOREA_POST` | `KOREA_POST` | `KoreaPostProvider` |
| 37 | `LogisticsChannelIds.AN_POST` | `AN_POST` | `AnPostProvider` |
| 38 | `LogisticsChannelIds.PAKISTAN_POST` | `PAKISTAN_POST` | `PakistanPostProvider` |
| 39 | `LogisticsChannelIds.POLISH_POST` | `POLISH_POST` | `PolishPostProvider` |
| 40 | `LogisticsChannelIds.POSTE_ITALIANE` | `POSTE_ITALIANE` | `PosteItalianeProvider` |
| 41 | `LogisticsChannelIds.LA_POSTE` | `LA_POSTE` | `LaPosteProvider` |
| 42 | `LogisticsChannelIds.EVRI` | `EVRI` | `EvriProvider` |
| 43 | `LogisticsChannelIds.CORREOS_ESPANA` | `CORREOS_ESPANA` | `CorreosEspanaProvider` |
| 44 | `LogisticsChannelIds.CORREOS_CHILE` | `CORREOS_CHILE` | `CorreosChileProvider` |
| 45 | `LogisticsChannelIds.NIPOST` | `NIPOST` | `NipostProvider` |
| 46 | `LogisticsChannelIds.PHILPOST` | `PHILPOST` | `PhilpostProvider` |
| 47 | `LogisticsChannelIds.SWISS_POST` | `SWISS_POST` | `SwissPostProvider` |
| 48 | `LogisticsChannelIds.CORREO_ARGENTINO` | `CORREO_ARGENTINO` | `CorreoArgentinoProvider` |
| 49 | `LogisticsChannelIds.BANGLADESH_POST` | `BANGLADESH_POST` | `BangladeshPostProvider` |
| 50 | `LogisticsChannelIds.KENYA_POST` | `KENYA_POST` | `KenyaPostProvider` |
| 51 | `LogisticsChannelIds.ELTA` | `ELTA` | `EltaProvider` |
| 52 | `LogisticsChannelIds.FOURPX` | `FOURPX` | `FourpxProvider` |
| 53 | `LogisticsChannelIds.CZECH_POST` | `CZECH_POST` | `CzechPostProvider` |
| 54 | `LogisticsChannelIds.COLOMBIA_POST` | `COLOMBIA_POST` | `ColombiaPostProvider` |
| 55 | `LogisticsChannelIds.MAGYAR_POSTA` | `MAGYAR_POSTA` | `MagyarPostaProvider` |
| 56 | `LogisticsChannelIds.POST_NL` | `POST_NL` | `PostNlProvider` |
| 57 | `LogisticsChannelIds.POSTA_ROMANA` | `POSTA_ROMANA` | `PostaRomanaProvider` |
| 58 | `LogisticsChannelIds.SERPOST` | `SERPOST` | `SerpostProvider` |
| 59 | `LogisticsChannelIds.SRI_LANKA_POST` | `SRI_LANKA_POST` | `SriLankaPostProvider` |
| 60 | `LogisticsChannelIds.AUSTRIAN_POST` | `AUSTRIAN_POST` | `AustrianPostProvider` |
| 61 | `LogisticsChannelIds.CTT` | `CTT` | `CttProvider` |
| 62 | `LogisticsChannelIds.MONGOL_POST` | `MONGOL_POST` | `MongolPostProvider` |
| 63 | `LogisticsChannelIds.IPOSTEL` | `IPOSTEL` | `IpostelProvider` |
| 64 | `LogisticsChannelIds.BPOST` | `BPOST` | `BpostProvider` |
| 65 | `LogisticsChannelIds.CAMBODIA_POST` | `CAMBODIA_POST` | `CambodiaPostProvider` |
| 66 | `LogisticsChannelIds.MYANMAR_POST` | `MYANMAR_POST` | `MyanmarPostProvider` |
| 67 | `LogisticsChannelIds.LAOS_POST` | `LAOS_POST` | `LaosPostProvider` |
| 68 | `LogisticsChannelIds.NEPAL_POST` | `NEPAL_POST` | `NepalPostProvider` |
| 69 | `LogisticsChannelIds.GHANA_POST` | `GHANA_POST` | `GhanaPostProvider` |
| 70 | `LogisticsChannelIds.LA_POSTE_SENEGAL` | `LA_POSTE_SENEGAL` | `LaPosteSenegalProvider` |
| 71 | `LogisticsChannelIds.POSTE_MAROC` | `POSTE_MAROC` | `PosteMarocProvider` |
| 72 | `LogisticsChannelIds.ETHIOPIA_POST` | `ETHIOPIA_POST` | `EthiopiaPostProvider` |
| 73 | `LogisticsChannelIds.FIJI_POST` | `FIJI_POST` | `FijiPostProvider` |
| 74 | `LogisticsChannelIds.BHUTAN_POST` | `BHUTAN_POST` | `BhutanPostProvider` |
| 75 | `LogisticsChannelIds.EMPOST` | `EMPOST` | `EmpostProvider` |
| 76 | `LogisticsChannelIds.LA_POSTE_TUNISIENNE` | `LA_POSTE_TUNISIENNE` | `LaPosteTunisienneProvider` |
| 77 | `LogisticsChannelIds.ICELAND_POST` | `ICELAND_POST` | `IcelandPostProvider` |
| 78 | `LogisticsChannelIds.CORREOS_CUBA` | `CORREOS_CUBA` | `CorreosCubaProvider` |
| 79 | `LogisticsChannelIds.JAMAICA_POST` | `JAMAICA_POST` | `JamaicaPostProvider` |
| 80 | `LogisticsChannelIds.PNG_POST` | `PNG_POST` | `PngPostProvider` |
| 81 | `LogisticsChannelIds.IRAN_POST` | `IRAN_POST` | `IranPostProvider` |
| 82 | `LogisticsChannelIds.KAZPOST` | `KAZPOST` | `KazpostProvider` |
| 83 | `LogisticsChannelIds.PTT` | `PTT` | `PttProvider` |
| 84 | `LogisticsChannelIds.AZERPOST` | `AZERPOST` | `AzerpostProvider` |
| 85 | `LogisticsChannelIds.INPOSDOM` | `INPOSDOM` | `InposdomProvider` |
| 86 | `LogisticsChannelIds.JORDAN_POST` | `JORDAN_POST` | `JordanPostProvider` |
| 87 | `LogisticsChannelIds.CORREOS_BOLIVIA` | `CORREOS_BOLIVIA` | `CorreosBoliviaProvider` |
| 88 | `LogisticsChannelIds.CORREO_URUGUAYO` | `CORREO_URUGUAYO` | `CorreoUruguayoProvider` |
| 89 | `LogisticsChannelIds.CROATIAN_POST` | `CROATIAN_POST` | `CroatianPostProvider` |
| 90 | `LogisticsChannelIds.BULGARIAN_POST` | `BULGARIAN_POST` | `BulgarianPostProvider` |
| 91 | `LogisticsChannelIds.SLOVAK_POST` | `SLOVAK_POST` | `SlovakPostProvider` |
| 92 | `LogisticsChannelIds.SLOVENIAN_POST` | `SLOVENIAN_POST` | `SlovenianPostProvider` |
| 93 | `LogisticsChannelIds.OMNIVA` | `OMNIVA` | `OmnivaProvider` |
| 94 | `LogisticsChannelIds.MAURITIUS_POST` | `MAURITIUS_POST` | `MauritiusPostProvider` |
| 95 | `LogisticsChannelIds.TT_POST` | `TT_POST` | `TtPostProvider` |
| 96 | `LogisticsChannelIds.BRUNEI_POST` | `BRUNEI_POST` | `BruneiPostProvider` |
| 97 | `LogisticsChannelIds.BAHRAIN_POST` | `BAHRAIN_POST` | `BahrainPostProvider` |
| 98 | `LogisticsChannelIds.Q_POST` | `Q_POST` | `QPostProvider` |
| 99 | `LogisticsChannelIds.OMAN_POST` | `OMAN_POST` | `OmanPostProvider` |
| 100 | `LogisticsChannelIds.KUWAIT_POST` | `KUWAIT_POST` | `KuwaitPostProvider` |
| 101 | `LogisticsChannelIds.LIMI` | `LIMI` | `LimiProvider` |
| next | _add your constant_ | _yours_ | claim the next free id |

## Checklist

0. **Scaffold via script (recommended).** `scripts/new-provider.sh --name <slug> --pattern <A|B|C>
   --country US,GB,... --verify` does steps 0–5 + 7 + the build check for you (file copies,
   channel-id constant, AGENTS.md table row, Pattern C `application.yml` blocks, then `verify.sh`).
   `--code` defaults to upper-cased `--name`; pass it explicitly only when the carrier's
   `providerCode` differs from the package slug. All three patterns land at 0 TODOs by default —
   Pattern A from `_template_pool/`, Pattern B from `_template/` (3 real TODOs survive — rate
   logic / tracking format / real carrier call), Pattern C from `_template_http/`. **Manual
   fallback:** duplicate the matching `_template*/` skeleton, drop the `.example` suffix, and
   fill in `LogisticsChannelIds.<YOUR_CARRIER>` + the registry row by hand.
1. **Create package** `provider/<yours>/` with one class implementing `LogisticsProvider`.
2. **Annotate** the class with `@Component`.
3. **Declare a unique `providerCode()`** — a stable uppercase string (e.g. `"FEDEX"`).
   The router uses this to look you up. If it collides with an existing code, the router
   fails to construct with a message naming both offending classes.
4. **Implement the four primitives** — see contract details below.
5. **Implement `defaultChannels()`** — return at least one `ChannelSeed(id, name, authJson)`.
   The initializer inserts missing rows on startup, idempotently. Add your `YOUR_CARRIER`
   constant to `LogisticsChannelIds.java` first, then use it for the seed id. An empty list
   is allowed but logs a WARN — the channel then must be created out-of-band (admin API,
   manual SQL) before any RPC can reach your provider.
6. **Add a per-provider integration test** — extend `BaseProviderRpcTest` (not the bare
   `AbstractProviderIntegrationTest`). The base class enforces 8 contract checks for free
   (allocate, label, checkAuth ✓/✗, checkAuth on malformed JSON → false, and calcShipFee
   on missing-channelId / null-weight / null-country all → INVALID_INPUT 120). Add your
   provider-specific `@Test` methods alongside.
7. **HTTP-carriers only** — flip the test client to `fake` in
   `src/test/resources/application-test.yml`:
   ```yaml
   logistics:
     <carrier>:
       client: fake
   ```
   And register `<Carrier>FakeClient` with `@ConditionalOnProperty(name="logistics.<carrier>.client", havingValue="fake")`.
   Pool-style (Pattern A) and locally-generated registry (Pattern B) providers skip this step.
8. **Verify**:
   ```bash
   rm -rf ./data && mvn clean test
   ```

That's the entire path. No SQL. No router edit. No DTO change.

## Contract: the four primitives

| Method | Throws on error? | Failure surface |
|---|---|---|
| `allocateTrackNumber` | `LogisticsException` → HTTP 409 | exhaustion, API failure |
| `allocateLabel`       | `LogisticsException` → HTTP 409 | unknown track number, API failure |
| `calcShipFee`         | **Never throws** — return `CalcResult{success=false, code=...}` | use `LogisticsResultCode` constants |
| `checkAuth`           | **Never throws** — return `false` for any failure | malformed JSON, wrong creds |

If you throw from `calcShipFee` or `checkAuth`, the client gets HTTP 409 instead of a structured
failure code. Keep the contracts.

## Contract: `track_number_pool`

`DefaultLogisticsService.allocateLabel` resolves `trackNumber → channelId` via
`TrackNumberPoolRepository.findByTrackNumber`. **Every track number you issue must be reachable
via that lookup**, or `allocateLabel` will throw with `unknown track number`.

Three valid patterns — pick the one that matches your carrier:

### Pattern A — Pre-seeded pool (see `ChinaPostProvider`)

You seed rows into `track_number_pool` at startup with `allocated=false`. On
`allocateTrackNumber`, you pick the first unallocated row for your channel and flip
`allocated=true`.

- Use when: track numbers are issued by a vendor in batches (typical for tax-paid e-packet codes).
- Row IDs: small contiguous integers are fine; declare them in your `@EventListener` self-seed.

### Pattern B — Local registry-on-allocate (see `UspsProvider`)

You generate the track number yourself, then insert a row into `track_number_pool` with
`allocated=true` so the label lookup still works.

- Use when: carrier number format is well-known and you generate it locally (USPS IMpb, internal codes).
- **Row IDs must not collide with Pattern-A pool IDs.** Use
  `TrackNumberPoolIds.generateRegistryId()` — it returns a long in
  `[10^9, Long.MAX_VALUE)`, the convention every registry-style provider follows. Do not
  re-implement; the helper is the single source of truth for this constraint.

### Pattern C — HTTP-backed registry-on-allocate (see `DhlProvider`)

Same registry mechanics as Pattern B, but the tracking number comes from a remote carrier
API call. Use the **client abstraction template** to keep `LogisticsProvider` free of HTTP plumbing.

**Fastest path: copy the entire `_template_http/` group** — it's a working five-file
skeleton mirroring the DHL shape:

```
HttpSkeletonProvider.java.example       → <Carrier>Provider
HttpSkeletonClient.java.example         → <Carrier>Client (interface: 3 methods)
HttpSkeletonHttpClient.java.example     → <Carrier>HttpClient (@ConditionalOnProperty http, real RestClient)
HttpSkeletonFakeClient.java.example     → <Carrier>FakeClient (@ConditionalOnProperty fake, canned data)
HttpSkeletonRate.java.example           → <Carrier>Rate (record returned by quoteRate)
```

Or reference the production-grade `dhl/` group:

```
DhlClient.java         (interface — 3 methods: createShipment, fetchLabel, quoteRate)
DhlHttpClient.java     (@ConditionalOnProperty "logistics.X.client=http" — real RestClient)
DhlFakeClient.java     (@ConditionalOnProperty "logistics.X.client=fake" — canned, no network)
DhlRate.java           (rate quote record returned by quoteRate)
```

Key practices these demonstrate:
- Bounded connect/read timeouts on the `RestClient` (never block the RPC thread forever).
- `.onStatus(HttpStatusCode::isError, ...)` for explicit 4xx/5xx → `LogisticsException` mapping.
- `ResourceAccessException` (timeout / connect failure) and other `RestClientException` collapse
  to `LogisticsException` with the operation name in the message.
- `quoteRate` returns `Optional.empty()` for **any** failure — the provider's `calcShipFee`
  contract forbids throwing.
- The API key flows from `channel.auth_json`, never from `System.getenv()` or a hard-coded literal.

Tests should use the fake client (`logistics.<carrier>.client=fake` in
`application-test.yml`). Production overrides to `http` and supplies `base-url`.

If you need none of these three patterns (e.g. track number IS the order ID), you still
must insert a mapping row — there is no other way for the router to recover the channel.

## Canonical status codes (`LogisticsResultCode`)

| Constant | Code | Meaning |
|---|---|---|
| `SUCCESS`             | `"0"`   | calcShipFee succeeded |
| `NO_RULE_MATCHED`     | `"103"` | weight/country outside any configured rule, or carrier rate API failure |
| `UNSUPPORTED_COUNTRY` | `"104"` | provider does not serve this destination |
| `INVALID_INPUT`       | `"120"` | required field missing / channel not found |

Always use `LogisticsResultCode.<X>` — never inline the string. New codes go in that class first.

## `auth_json` parsing

Use `AuthJsons.parse(json)` — returns `Map<String,String>` or `null` on any failure.
Do not roll your own try/catch; do not inject `ObjectMapper` for this purpose.

The shape of `auth_json` is **per-provider** — define your own keys:
- ChinaPost: `{"appKey":"...","appSecret":"..."}`
- USPS: `{"apiKey":"..."}`
- DHL: `{"apiKey":"..."}`
- Yours: whatever the carrier needs

`checkAuth` parses the incoming JSON and the channel's stored `auth_json`, then compares the
keys you care about.

## Test harness: `BaseProviderRpcTest`

Extend it and supply three primitives:

```java
class FedexProviderIntegrationTest extends BaseProviderRpcTest {
    @Override protected long channelId() { return 4L; }
    @Override protected String validAuthJson() { return "{\"apiKey\":\"fedex-demo\"}"; }
    @Override protected String invalidAuthJson() { return "{\"apiKey\":\"nope\"}"; }

    // …add provider-specific @Test methods for rate tables / format checks …
}
```

You inherit 8 `@Test` contract checks: allocate non-blank, label resolves from allocated
number, checkAuth ✓, checkAuth ✗, checkAuth on malformed JSON returns false (pins the
"never throws" contract), calcShipFee with missing channelId / null weight / null country
all return 120. Any provider-specific behaviour (rate ladders, country support, tracking
format) lives in the subclass.

`AbstractProviderIntegrationTest` still exists for the lower-level HTTP helpers — only use it
directly for cross-provider tests like `LogisticsRpcIntegrationTest` that don't fit the
single-channel contract shape.

## Provider-internal seed data (optional)

If your provider needs more than a channel row — for example, a fee-rule table or a pre-seeded
track-number pool — do it inside your provider class with
`@EventListener(ApplicationReadyEvent.class)`. See `ChinaPostProvider#bootstrapDemoData` for the
pattern. **Make every insert idempotent** (`findById(...).isEmpty()` guard).

Do not edit `schema.sql` — it stays DDL-only.

## Anti-patterns to avoid

- ❌ Hardcoding status code strings — use `LogisticsResultCode`.
- ❌ Copy-pasting `parseAuth(...)` — use `AuthJsons.parse(...)`.
- ❌ Throwing from `calcShipFee` or `checkAuth` — return the envelope/boolean.
- ❌ Adding INSERT statements to `schema.sql` — own your seed in Java.
- ❌ Generating track numbers without writing the lookup row → silent breakage of `allocateLabel`.
- ❌ Sharing `providerCode()` strings across implementations — router throws at construction with both class names.
- ❌ Reusing a `channelId` from the registry table above — initializer fails startup naming both providers.
- ❌ Leaving the skeleton's `-1L` channelId sentinel in place — initializer rejects non-positive ids on startup.
- ❌ Hardcoding a channelId literal in your provider — declare it in `LogisticsChannelIds` and reference the constant.
- ❌ Re-implementing the `ThreadLocalRandom.nextLong(10^9, Long.MAX_VALUE)` row-id trick — use `TrackNumberPoolIds.generateRegistryId()`.
- ❌ Returning an empty `defaultChannels()` "to be safe" — logs WARN and your provider is unreachable until a channel exists.
- ❌ Calling `restClient` directly from your provider class for HTTP carriers — extract a `XClient` interface so tests can swap in a fake.
- ❌ Reading API keys from `System.getenv()` inside the provider — the channel's `auth_json` is the source of truth.

## Verification

```bash
# Canonical one-shot: registry consistency + clean build + idempotency.
scripts/verify.sh

# Smoke (DHL with fake client returns canned data — no network)
mvn spring-boot:run
curl -X POST http://localhost:8080/rpc/logistics/allocateTrackNumber \
  -H 'Content-Type: application/json' -d '{"channelId":<your_channel_id>}'
```
