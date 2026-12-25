#!/usr/bin/env bash
# JOB5-PRACTICES #49 (DEEP-LEVEL Job 5, 8 Dec 2026): the one-command
# verification gate. No delivery ships without running this and pasting
# its output into the delivery's branch/deep-level record.
#
# Gate order (fail-fast, set -e):
#   0. source guards (IMPORTEDB8 A12: frozen-four hashes, the
#      no-Upstream-endpoint grep, the registry-digest pin — the
#      checks every batch re-verified by hand, now mechanical)
#   1. secret scan (self-test first — the anti-DA-001 discipline: a
#      scanner that has not proven it can catch a planted secret is
#      not trusted with a clean result)
#   2. unit tests            (gradle :app:testDebugUnitTest)
#   3. lint                  (gradle :app:lintDebug — config in
#                             app/build.gradle.kts, practice #45)
#   4. build                 (gradle :app:assembleDebug — AGP ABI
#                             splits produce the arm64 deliverable
#                             and the universal APK; Job 1 recipe)
#   5. attestation printout  (SHA-256 + size of the arm64 APK, and
#                             its signing-certificate SHA-256, which
#                             MUST equal the pinned Job 1 fingerprint
#                             below — if it differs, STOP, do not
#                             deliver)
#
# Build tool: the checked-in wrapper (Gradle 8.11.1, see
# gradle/wrapper/gradle-wrapper.properties) on JDK 17; it is
# preferred automatically below, with a PATH `gradle` only as
# the fallback if the wrapper is ever removed.
set -euo pipefail

cd "$(dirname "$0")/.."

# apksigner (stage 5) execs `java` from PATH; a JDK supplied only
# via JAVA_HOME (the documented setup) must still reach it, or the
# attestation false-FAILs with an empty certificate hash.
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    PATH="$JAVA_HOME/bin:$PATH"
    export PATH
fi

PINNED_CERT_SHA256="6a4801327f4d2a17a2fdf628da9b114621d786d7ec959cd298ad73b39fc70329"
APK="app/build/outputs/apk/debug/app-arm64-v8a-debug.apk"
UNIVERSAL_APK="app/build/outputs/apk/debug/app-universal-debug.apk"

if [ -x ./gradlew ]; then
    GRADLE="./gradlew"
else
    GRADLE="gradle"
fi

echo "== [0/5] source guards (IMPORTEDB8 A12) =="
# The frozen four: safety surfaces that must stay
# byte-identical across batches. A change here is a STOP,
# not a warning — it means a batch touched a frozen gate.
check_frozen() {
    local file="$1" expected="$2"
    local actual
    actual="$(sha256sum "$file" | awk '{print $1}')"
    if [ "$actual" != "$expected" ]; then
        echo "FAIL: frozen file $file changed: $actual != $expected. STOP — do not deliver." >&2
        exit 1
    fi
}
SRC="app/src/main/java/com/bawa/wallet"
check_frozen "$SRC/send/TxFinality.kt" \
    "d31fb6636c511161345a6190ac2133673df244505cbdfc501ae3de4a041a1a42"
check_frozen "$SRC/ui/screens/Defense.kt" \
    "b2421f26b8738986b0481a56d4f07803a8dc7833d9d7cdb0fa2ee37040256ae8"
check_frozen "$SRC/ui/DefensePolicy.kt" \
    "ac7e71577c1a093eb4a827d909ad576a45eca810fdf4b04283e2dcdde79f0b0e"
check_frozen "$SRC/ui/SuccessBeat.kt" \
    "8c308a7be6809450f9c7d80df088cf1e3dd3edc107e359c57c5919cfbfb43b52"
echo "frozen four byte-identical."
# No Upstream endpoint anywhere in the shipped source — the
# wallet is keyless and backend-free; a Upstream host string
# appearing here means a batch wired one in.
if grep -rn "gemnodes\|api\.gemwallet\|gemwallet\.com" app/src/main --include='*.kt' >/dev/null; then
    echo "FAIL: a Upstream endpoint string is present in app/src/main. STOP — do not deliver." >&2
    grep -rn "gemnodes\|api\.gemwallet\|gemwallet\.com" app/src/main --include='*.kt' >&2
    exit 1
fi
echo "no Upstream endpoint in shipped source."
# The token-registry digest pin: the unit suite enforces
# the computed digest; this guard pins the constant itself
# so a silent re-pin cannot ride along with a registry edit.
# Batch 9: pin brought to the batch-6 registry (114 verified
# entries, DigestPins 529a0f70…) — the script still carried
# the pre-batch-6 pin, so stage 0 stopped every delivery.
PINNED_REGISTRY_SHA256="f968520482f379f26c88363732eabe7a02868fd83c135d30eeb6bed69190875f" # fixall B: 116 entries incl. canonical PEPE/SHIB
ACTUAL_REGISTRY_PIN="$(grep -oE 'REGISTRY_SHA256 = "[0-9a-f]{64}"' \
    "$SRC/data/DigestPins.kt" | grep -oE '[0-9a-f]{64}' | head -n 1 || true)"
if [ "$ACTUAL_REGISTRY_PIN" != "$PINNED_REGISTRY_SHA256" ]; then
    echo "FAIL: REGISTRY_SHA256 pin drifted: $ACTUAL_REGISTRY_PIN != $PINNED_REGISTRY_SHA256. STOP." >&2
    exit 1
fi
echo "registry digest pin intact."
# SA-01 falling-count gate (continuation batches 3-13):
# Unlock + Onboarding (92 strings + 1 plurals; parity
# 381/381), Settings + Swap (136 strings + 1 plurals;
# parity 518/518), Send + Positions (146 strings + 1
# plurals; parity 665/665) and NonEvm (106 strings;
# parity 771/771) and Portfolio (98 strings + 5 plurals;
# batch7 parity 1008/1008 with the SolanaExtras +
# NonEvmHistory slice) and ScamGate + WatchOnly (B7-05
# safety) + Accounts + Activity + BatchSend (143 strings
# + 4 plurals; batch8 parity 1155/1155) and ResultScreen
# + SwapPickerSheet + Collectibles + Discover +
# GlobalSearch + More + Receive (159 strings + 4 plurals;
# batch9 parity 1318/1318; BatchSend was batch8) and
# LearnLiveUi + AddToken + ReplacementReview + Contacts
# (90 strings; batch10 parity 1408/1408) and AmountKeypad
# + Approvals + AddressBlock + InAppBrowser +
# PoisoningTakeover + SimulationCard (57 strings + 1
# plurals; batch11 parity 1466/1466) and XpubAddresses
# + Scan + StepUpChallenge + Widgets + AllowlistGate +
# ChainDirectoryPicker + HouseKit + About +
# PullToRefresh (43 strings; batch12 parity 1509/1509)
# and the policy-fed SendErrorPresentation/CleanErrors/
# ImpactPolicy lines (27 strings incl. CleanErrors
# subjects; batch13 parity 1536/1536, returned as
# LocalizedLine resources; classification keys stay in
# code) user strings moved to EN/ES resources. Hardcoded
# user-string literals in those forty-one screen files
# plus the three policy files must stay at zero (exceptions: the AnimatedContent
# debug label "onboarding-step", Settings' address-preview
# subtitle template, Send's asset-menu template,
# Portfolio's allocation-segment debug label and its
# verb+symbol history template, ResultScreen's
# step-label/status template, SwapPickerSheet's
# name/symbol template, Collectibles' trait template,
# Discover's dapp-icon debug label, GlobalSearch's
# pool/verb/chain templates, AmountKeypad's digit/dot key
# labels and animation debug labels, InAppBrowser's
# title/host semantics template, and HouseKit's/Widgets'
# animation debug labels, which carry no words);
# the count only falls from here as later
# slices land. Swap/Send/Positions throw literals and
# Positions' PositionExit labelKey are classification /
# internal keys, not display copy — they move with the
# error-mapper slice, not here.
# (|| true: zero hits is the PASS case; grep exits 1 on
# no match and pipefail would kill the gate on success.)
SA01_HITS="$({ grep -hE '(Text\(|label =|title =|heading =|contentDescription =|blockerLabel =|HouseBanner\(|error =|subtitle =|actionLabel =|amountLabel =|recipientLabel =|HouseSectionLabel\(|HouseSheetTitle\(|text =|onMessage\(|status =|customError =|backupError =|revealError =|NoteRow\(|HouseInfoRow\(|placeholder =|detail =|description =|backContentDescription =|readyLabel =|message =|onClickLabel =|onLongClickLabel =|CustomAccessibilityAction\()[[:space:]]*"' \
    "$SRC/ui/screens/Unlock.kt" "$SRC/ui/screens/Onboarding.kt" \
    "$SRC/ui/screens/Settings.kt" "$SRC/ui/screens/Swap.kt" \
    "$SRC/ui/screens/Send.kt" "$SRC/ui/screens/Positions.kt" \
    "$SRC/ui/screens/NonEvm.kt" "$SRC/ui/screens/Portfolio.kt" \
    "$SRC/ui/screens/ScamGate.kt" "$SRC/ui/screens/WatchOnly.kt" \
    "$SRC/ui/screens/Accounts.kt" "$SRC/ui/screens/Activity.kt" \
    "$SRC/ui/screens/BatchSend.kt" "$SRC/ui/screens/ResultScreen.kt" \
    "$SRC/ui/screens/SwapPickerSheet.kt" "$SRC/ui/screens/Collectibles.kt" \
    "$SRC/ui/screens/Discover.kt" "$SRC/ui/screens/GlobalSearch.kt" \
    "$SRC/ui/screens/More.kt" "$SRC/ui/screens/Receive.kt" \
    "$SRC/ui/screens/LearnLiveUi.kt" "$SRC/ui/screens/AddToken.kt" \
    "$SRC/ui/screens/ReplacementReview.kt" \
    "$SRC/ui/screens/Contacts.kt" \
    "$SRC/ui/screens/SolanaExtras.kt" \
    "$SRC/ui/screens/NonEvmHistory.kt" \
    "$SRC/ui/screens/AmountKeypad.kt" \
    "$SRC/ui/screens/Approvals.kt" \
    "$SRC/ui/screens/AddressBlock.kt" \
    "$SRC/ui/screens/InAppBrowser.kt" \
    "$SRC/ui/screens/PoisoningTakeover.kt" \
    "$SRC/ui/screens/SimulationCard.kt" \
    "$SRC/ui/screens/XpubAddresses.kt" \
    "$SRC/ui/screens/Scan.kt" \
    "$SRC/ui/screens/StepUpChallenge.kt" \
    "$SRC/ui/screens/Widgets.kt" \
    "$SRC/ui/screens/AllowlistGate.kt" \
    "$SRC/ui/screens/ChainDirectoryPicker.kt" \
    "$SRC/ui/screens/HouseKit.kt" \
    "$SRC/ui/screens/About.kt" \
    "$SRC/ui/screens/AdditionalFeatures.kt" \
    "$SRC/ui/ExplorerOpener.kt" \
    "$SRC/ui/screens/PullToRefresh.kt" \
    "$SRC/send/SendErrorPolicy.kt" "$SRC/ui/CleanErrors.kt" \
    "$SRC/swap/ImpactPolicy.kt" || true; } \
    | { grep -v 'label = "onboarding-step"' || true; } \
    | { grep -v 'subtitle = "${entry.address' || true; } \
    | { grep -v 'Text("${option.symbol}' || true; } \
    | { grep -v 'label = "allocation-segment-' || true; } \
    | { grep -v 'Text("$verb $symbol"' || true; } \
    | { grep -v 'contentDescription = "$stepLabel: $statusWord"' || true; } \
    | { grep -v 'Text("$name ($symbol)"' || true; } \
    | { grep -v 'text = "${attr.traitType}: ${attr.value}"' || true; } \
    | { grep -v 'label = "dapp-icon-fade-' || true; } \
    | { grep -v 'subtitle = "${pool.baseSymbol}' || true; } \
    | { grep -v 'title = "${ActivityFeed.verbFor' || true; } \
    | { grep -v 'subtitle = "${entry.chain.name}' || true; } \
    | { grep -v 'label = "\."' || true; } \
    | { grep -v 'label = "0"' || true; } \
    | { grep -v 'label = "keypad-' || true; } \
    | { grep -v 'contentDescription = "$title, $currentHost"' || true; } \
    | { grep -v 'label = "house-press"' || true; } \
    | { grep -v 'label = "quick-action-pill"' || true; } \
    | { grep -v 'label = "quick-action-strong-scale"' || true; } \
    | { grep -v 'label = "mascot-bob' || true; } \
    | { grep -v 'title = "${entry.symbol}' || true; } \
    | { grep -v 'title = "${option.symbol}' || true; } | wc -l)"
if [ "$SA01_HITS" -ne 0 ]; then
    echo "FAIL: $SA01_HITS hardcoded user strings back in Unlock/Onboarding/Settings/Swap/Send/Positions/NonEvm/SolanaExtras/NonEvmHistory/Portfolio/ScamGate/WatchOnly/Accounts/Activity/BatchSend/ResultScreen/SwapPickerSheet/Collectibles/Discover/GlobalSearch/More/Receive/LearnLiveUi/AddToken/ReplacementReview/Contacts/AmountKeypad/Approvals/AddressBlock/InAppBrowser/PoisoningTakeover/SimulationCard/XpubAddresses/Scan/StepUpChallenge/Widgets/AllowlistGate/ChainDirectoryPicker/HouseKit/About/AdditionalFeatures/ExplorerOpener/PullToRefresh/SendErrorPolicy/CleanErrors/ImpactPolicy (SA-01). STOP." >&2
    exit 1
fi
echo "SA-01 slices intact: 0 hardcoded user strings in Unlock/Onboarding/Settings/Swap/Send/Positions/NonEvm/SolanaExtras/NonEvmHistory/Portfolio/ScamGate/WatchOnly/Accounts/Activity/BatchSend/ResultScreen/SwapPickerSheet/Collectibles/Discover/GlobalSearch/More/Receive/LearnLiveUi/AddToken/ReplacementReview/Contacts/AmountKeypad/Approvals/AddressBlock/InAppBrowser/PoisoningTakeover/SimulationCard/XpubAddresses/Scan/StepUpChallenge/Widgets/AllowlistGate/ChainDirectoryPicker/HouseKit/About/AdditionalFeatures/ExplorerOpener/PullToRefresh/SendErrorPolicy/CleanErrors/ImpactPolicy."
# QG-04: dependency lockfile (app/build.gradle.kts enables
# lockAllConfigurations). The lock state is generated, never
# hand-written. Exact generation command (run on the build
# machine, then keep app/gradle.lockfile with the tree):
#   ./gradlew :app:dependencies --write-locks
# Regenerate after any dependency change; OSV-scan the
# committed app/gradle.lockfile (QUALITY-GATES-1 §3).
# Missing lockfile is a WARN, not a FAIL, until the first
# generation lands — Gradle's default lock mode lets it
# through, and this gate must not break before then. Once
# the lockfile is in the tree, drift from it fails Gradle
# resolution itself.
if [ -f app/gradle.lockfile ]; then
    echo "dependency lockfile present (app/gradle.lockfile)."
else
    echo "WARN: app/gradle.lockfile missing — generate with:" >&2
    echo "  ./gradlew :app:dependencies --write-locks" >&2
fi

echo "== [1/5] secret scan =="
python3 scripts/secret_scan.py --self-test
python3 scripts/secret_scan.py

echo "== [2/5] unit tests =="
"$GRADLE" :app:testDebugUnitTest

echo "== [3/5] lint =="
"$GRADLE" :app:lintDebug
# BH-S07: warnings are non-breaking by config, so print
# their count from the fresh report — a rising count is
# visible in the gate output instead of scrolling past.
LINT_TXT="$(ls -t app/build/reports/lint-results-debug.txt 2>/dev/null | head -n 1 || true)"
if [ -n "${LINT_TXT:-}" ] && [ -f "$LINT_TXT" ]; then
    echo "lint warnings (fresh report): $(grep -c 'Warning:' "$LINT_TXT" || true) — baseline app/lint-baseline.xml"
else
    echo "WARN: no lint text report found to count warnings (BH-S07)." >&2
fi
# BH-S06: detekt is config-only (no plugin in catalog).
# If a detekt CLI is on PATH, run it against the checked-in
# config and fail on findings; if absent, say so loudly —
# never silently claim the stage ran. Baseline (23 Dec
# fix-all): 232 pre-existing issues pinned in
# config/detekt/baseline.xml; NEW issues fail the gate.
if command -v detekt >/dev/null 2>&1; then
    echo "== detekt (CLI present) =="
    detekt --config config/detekt/detekt.yml \
        --baseline config/detekt/baseline.xml \
        --input app/src/main/java --excludes '**/Defense.kt,**/DefensePolicy.kt,**/TxFinality.kt,**/SuccessBeat.kt'
elif command -v detekt-cli >/dev/null 2>&1; then
    echo "== detekt (CLI present) =="
    detekt-cli --config config/detekt/detekt.yml \
        --baseline config/detekt/baseline.xml \
        --input app/src/main/java --excludes '**/Defense.kt,**/DefensePolicy.kt,**/TxFinality.kt,**/SuccessBeat.kt'
else
    echo "WARN: detekt CLI not on PATH — detekt NOT run (BH-S06 config-only). Do not cite detekt as gate-proven." >&2
fi

echo "== [4/5] build (AGP splits: arm64 deliverable + universal) =="
"$GRADLE" :app:assembleDebug

echo "== [5/5] attestation =="
if [ ! -f "$APK" ]; then
    echo "FAIL: deliverable APK not found at $APK" >&2
    exit 1
fi
ls -l "$APK" "$UNIVERSAL_APK"
sha256sum "$APK"

# Locate apksigner/zipalign: PATH first, then the Android SDK
# build-tools (ANDROID_HOME / ANDROID_SDK_ROOT / local.properties).
find_tool() {
    local name="$1"
    if command -v "$name" >/dev/null 2>&1; then
        command -v "$name"
        return 0
    fi
    local sdk=""
    sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -z "$sdk" ] && [ -f local.properties ]; then
        sdk="$(sed -n 's/^sdk.dir=//p' local.properties | head -n 1)"
    fi
    if [ -n "$sdk" ]; then
        ls "$sdk"/build-tools/*/"$name" 2>/dev/null | sort -V | tail -n 1
    fi
}

APKSIGNER="$(find_tool apksigner || true)"
ZIPALIGN="$(find_tool zipalign || true)"

if [ -n "${APKSIGNER:-}" ]; then
    CERT_LINE="$("$APKSIGNER" verify --print-certs "$APK" | grep -i "SHA-256" | head -n 1 || true)"
    echo "apksigner: $CERT_LINE"
    CERT_SHA256="$(echo "$CERT_LINE" | grep -oE '[0-9a-fA-F]{64}' | head -n 1 | tr 'A-F' 'a-f' || true)"
    if [ "$CERT_SHA256" != "$PINNED_CERT_SHA256" ]; then
        echo "FAIL: signing certificate SHA-256 '$CERT_SHA256' != pinned '$PINNED_CERT_SHA256'. STOP — do not deliver." >&2
        exit 1
    fi
    echo "signing certificate matches the pinned Job 1 fingerprint."
else
    echo "WARN: apksigner not found — certificate fingerprint NOT verified. Do not deliver on this run." >&2
    exit 1
fi

if [ -n "${ZIPALIGN:-}" ]; then
    "$ZIPALIGN" -c -p 4 "$APK"
    echo "zipalign check passed."
else
    echo "WARN: zipalign not found — alignment NOT verified." >&2
fi

echo "VERIFY GATE PASSED"
