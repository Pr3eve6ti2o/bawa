// check-live-claim.mjs — the README live-site claim must never pin a build.
//
// The live-site claim kept going stale because it pinned a commit / bundle
// hash / gh-pages commit that changes on every publish (README said the live
// demo served 1a85258 / index-B9gxTjOm.js after the site had moved on to
// 658937d / index-DShv8S5N.js). The fix is to never pin it: the live claim
// always says "the latest published build of this branch" with no hash, so
// there is nothing to go stale. Bundle hashes belong only in the dated build
// record in docs/DEVELOPMENT-TIMELINE.md, which records what was live, when.
// "Project history" was removed from README.md by owner order 2026-12-05
// (docs-refresh-3); no bundle hash, branch-tip pin or gh-pages pin is
// allowed anywhere in README.md any more.
//
// This check enforces that rule. It is offline (no network) so it can run
// anywhere, including CI. Run from the repo root:
//   node scripts/check-live-claim.mjs [repo-root]
//
// Rules:
//  1. README.md: no bundle hash (index-<hash>.js) anywhere — the dated
//     build record lives in docs/DEVELOPMENT-TIMELINE.md now.
//  2. README.md: no "branch tip is `<hash>`" pin and no gh-pages pin
//     anywhere (the old "## Project history" dated-bullet exception went
//     away with the section itself, owner order 2026-12-05).
//  3. README.md must still contain the unpinned live claim
//     ("latest published build of this branch") — the claim must exist,
//     just unpinned.
//  4. apps/web/README.md: no bundle hash at all, and no tip / gh-pages pin
//     on an undated line (it pins the tip at HEAD — the same staleness as
//     the root README's claim, so the same dated-record rule applies).
//  5. ARCHITECTURE.md: a bundle hash may appear ONLY in a dated bullet
//     (a line starting "- " carrying a YYYY-MM-DD date).
//  6. docs/TESTING.md, docs/CREATE-EXAMPLE-WALLET.md, docs/CAPABILITY-MAP.md
//     and AGENTS.md: a bundle hash, a branch-tip pin or a gh-pages pin may
//     appear ONLY on a line carrying a date — their dated verification
//     records legitimately name the entry that was live at that tip, but a
//     present-tense pin with no date goes stale the same way the README one
//     did. (AGENTS.md §1 pins the tip — it was outside this check's scope
//     until the 2026-12-02 fix-audit-3 Lane E pass caught it stale.)
//
// Rule 7 (added 2026-12-11, closing a proven blind spot): a "Current
// state" line in a rule-6 file may pin the wallet-code commit only if
// that commit is an ancestor of HEAD and no wallet code (apps/web/src)
// has changed since it. A date on the line is not freshness — the stale
// CREATE-EXAMPLE-WALLET current-state line carried the same day's date
// and passed rule 6 while pinning a superseded build. Docs-only merges
// after the pinned commit keep passing (they do not republish); the
// next wallet-code merge fails until the line is updated. The check
// needs git history (CI checks out with fetch-depth: 0); outside a git
// checkout it is skipped and says so, never silently passed as checked.
//
// A tip pin is any backticked 7–40 hex hash named as the live tip by one of
// "tip", "branch", "main", "serves/serving" or "at HEAD" within 40 characters
// before it — the phrasings the docs actually use ("tip `…`", "at main `…`",
// "the live site now serves main `…`", "at HEAD `…`"). Deliberately NOT
// matched: "commit `…`" / "merge `…`" / "worktree HEAD `…`" — those are
// historical build records, not live-tip claims, and flagging them would
// force dates onto evidence lines that are not live claims.
import { readFileSync, existsSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { join, resolve } from 'node:path';

const repoRoot = resolve(process.argv[2] || '.');
const BUNDLE_RE = /index-[A-Za-z0-9_-]+\.js/;
const DATED_BULLET_RE = /^- \*\*.*\(\d{4}-\d\d-\d\d\)/;
const DATED_LINE_RE = /^- .*\d{4}-\d\d-\d\d/;
const DATED_ANY_RE = /\d{4}-\d\d-\d\d/;
const TIP_RE = /(tip|branch|main|serv\w*)\b[^`\n]{0,40}`[0-9a-f]{7,40}`|at HEAD `[0-9a-f]{7,40}`/;
const GHPAGES_RE = /gh-pages (commit )?`[0-9a-f]{7,40}`/;
const UNPINNED_PHRASE = 'latest published build of this branch';

const failures = [];
function fail(message) {
  failures.push(message);
}

function checkFile(relPath) {
  const text = readFileSync(join(repoRoot, relPath), 'utf8');
  const lines = text.split('\n');
  return { text, lines };
}

// Rule 1 + 2: root README.md. "## Project history" was removed from
// README.md by owner order 2026-12-05 (docs-refresh-3); the dated build
// record lives in docs/DEVELOPMENT-TIMELINE.md. With no history section,
// no bundle hash / tip / gh-pages pin is allowed anywhere in README.md.
// (If the section ever returns, dated bullets under it are allowed again:
// historyAt !== -1 re-enables the old exception.)
const readme = checkFile('README.md');
let historyAt = -1;
readme.lines.forEach((line, i) => {
  if (/^## Project history/.test(line)) historyAt = i;
});
readme.lines.forEach((line, i) => {
  const n = i + 1;
  const isDatedBullet = historyAt !== -1 && i > historyAt && DATED_BULLET_RE.test(line);
  if (BUNDLE_RE.test(line) && !isDatedBullet) {
    fail('README.md:' + n + ': pinned bundle hash outside a dated history bullet: ' + line.trim().slice(0, 120));
  }
  if (TIP_RE.test(line) && !isDatedBullet) {
    fail('README.md:' + n + ': pinned branch-tip claim outside a dated history bullet: ' + line.trim().slice(0, 120));
  }
  if (GHPAGES_RE.test(line) && !isDatedBullet) {
    fail('README.md:' + n + ': pinned gh-pages commit outside a dated history bullet: ' + line.trim().slice(0, 120));
  }
});

// Rule 3: the unpinned live claim must exist.
if (!readme.text.includes(UNPINNED_PHRASE)) {
  fail('README.md: missing the unpinned live claim "' + UNPINNED_PHRASE + '"');
}

// Rule 4: apps/web/README.md — no bundle hash at all, and no tip /
// gh-pages pin on an undated line.
const webReadme = checkFile('apps/web/README.md');
webReadme.lines.forEach((line, i) => {
  const n = i + 1;
  if (BUNDLE_RE.test(line)) {
    fail('apps/web/README.md:' + n + ': pinned bundle hash: ' + line.trim().slice(0, 120));
  }
  if (DATED_ANY_RE.test(line)) return;
  if (TIP_RE.test(line)) {
    fail('apps/web/README.md:' + n + ': pinned branch-tip claim on an undated line: ' + line.trim().slice(0, 120));
  }
  if (GHPAGES_RE.test(line)) {
    fail('apps/web/README.md:' + n + ': pinned gh-pages commit on an undated line: ' + line.trim().slice(0, 120));
  }
});

// Rule 5: ARCHITECTURE.md — bundle hash only in dated bullets.
const arch = checkFile('ARCHITECTURE.md');
arch.lines.forEach((line, i) => {
  if (BUNDLE_RE.test(line) && !DATED_LINE_RE.test(line)) {
    fail('ARCHITECTURE.md:' + (i + 1) + ': pinned bundle hash outside a dated bullet: ' + line.trim().slice(0, 120));
  }
});

// Rule 6: the three dated verification docs + AGENTS.md — pins only on dated lines.
for (const relPath of ['docs/TESTING.md', 'docs/CREATE-EXAMPLE-WALLET.md', 'docs/CAPABILITY-MAP.md', 'AGENTS.md']) {
  const doc = checkFile(relPath);
  doc.lines.forEach((line, i) => {
    const n = i + 1;
    if (DATED_ANY_RE.test(line)) return;
    if (BUNDLE_RE.test(line)) {
      fail(relPath + ':' + n + ': pinned bundle hash on an undated line: ' + line.trim().slice(0, 120));
    }
    if (TIP_RE.test(line)) {
      fail(relPath + ':' + n + ': pinned branch-tip claim on an undated line: ' + line.trim().slice(0, 120));
    }
    if (GHPAGES_RE.test(line)) {
      fail(relPath + ':' + n + ': pinned gh-pages commit on an undated line: ' + line.trim().slice(0, 120));
    }
  });
}

// Rule 7: "Current state" pins must still describe the wallet code.
let rule7Note = 'rule 7 checked';
if (existsSync(join(repoRoot, '.git'))) {
  const git = (args) => execFileSync('git', args, { cwd: repoRoot, encoding: 'utf8' }).trim();
  for (const relPath of ['docs/TESTING.md', 'docs/CREATE-EXAMPLE-WALLET.md', 'docs/CAPABILITY-MAP.md', 'AGENTS.md']) {
    const doc = checkFile(relPath);
    doc.lines.forEach((line, i) => {
      if (!/Current state/.test(line)) return;
      const pin = line.match(/main[^`\n]{0,20}`([0-9a-f]{7,40})`/);
      if (!pin) return;
      let resolved = '';
      try { resolved = git(['rev-parse', '--verify', pin[1] + '^{commit}']); } catch { resolved = ''; }
      if (!resolved) {
        fail(relPath + ':' + (i + 1) + ': Current state pin `' + pin[1] + '` does not resolve to a commit');
        return;
      }
      let ancestor = true;
      try { git(['merge-base', '--is-ancestor', resolved, 'HEAD']); } catch { ancestor = false; }
      if (!ancestor) {
        fail(relPath + ':' + (i + 1) + ': Current state pin `' + pin[1] + '` is not an ancestor of HEAD');
        return;
      }
      const changed = git(['rev-list', '--count', resolved + '..HEAD', '--', 'apps/web/src']);
      if (changed !== '0') {
        fail(relPath + ':' + (i + 1) + ': Current state pin `' + pin[1] + '` is stale — ' + changed + ' wallet-code commit(s) since it; update the current-state line');
      }
    });
  }
} else {
  rule7Note = 'rule 7 SKIPPED (no .git checkout — current-state freshness unchecked)';
}

if (failures.length > 0) {
  console.log('live-claim check: FAIL (' + failures.length + ' problem(s))');
  failures.forEach((f) => console.log('  - ' + f));
  process.exit(1);
}
console.log('live-claim check: OK — no pinned live-build claim in README.md, apps/web/README.md, ARCHITECTURE.md, docs/TESTING.md, docs/CREATE-EXAMPLE-WALLET.md, docs/CAPABILITY-MAP.md, AGENTS.md; ' + rule7Note);
