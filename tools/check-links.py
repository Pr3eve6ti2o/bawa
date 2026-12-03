#!/usr/bin/env python3
"""Check internal links in the repo's Markdown files.

Verifies, for every Markdown file under the repository root (the whole
tree, excluding .git, node_modules, .venv, __pycache__ and the frozen
snapshots in EXCLUDED):
  - relative link targets resolve to an existing file or directory;
  - #anchors resolve to a heading in the target file (GitHub slug rules,
    including duplicate-heading -1/-2 suffixes), an explicit <a id>/<a
    name> anchor, or a #L<n> / #L<n>-L<m> line anchor;
  - backticked path citations that are verifiable resolve to an
    existing file, and a cited :line / :line-line range exists in it
    (fix-audit-3 L-20: such citations were invisible to the checker
    before). "Verifiable" is deliberately narrow: a citation must be
    repo-root-relative (it starts with a top-level directory or
    `../`), or a bare `file.ext:line` whose basename is unique in the
    tree, and the extension must be a known file extension — so
    `host:port` (`grpc.trongrid.io:50051`) and ADR template tokens
    (`NNNN-title.md`) never match. Shorthand relative to an implicit
    base (`wallet/...`, `src/...`, `app/...`, `adapters/...`) and
    elided paths (`.../...`) are out of scope — the checker cannot tell
    which base a shorthand cites. Resolution tries, in order: the
    citing file's directory, the repository root, `apps/web/src`,
    `apps/web`, and (bare names only) the unique basename match.
    Frozen evidence under docs/archive/ and the dated historical
    records in BACKTICK_EXCLUDED_FILES are exempt from the backtick
    check only (their citations rot as files move and must not be
    rewritten; the known-stale ones are recorded in
    docs/archive/README.md); their real links are still checked like
    everything else. `docs/wallet-reference-map.md` is exempt too: it
    maps other projects' monorepos (OneKey, MetaMask), so its
    `packages/` paths are external by design.

External URLs (http/https/mailto) are out of scope: they need the network and
go stale for reasons this check cannot judge. Run from the repository root:
`python3 tools/check-links.py`. Exit 0 when every internal link resolves,
exit 1 otherwise, listing each failure as file:line: target.
"""
import os
import re
import sys
import urllib.parse

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# Verbatim-preserved historical snapshots: frozen at capture time and
# must not be edited, so their internal links rot as files move. Excluded
# from the link check; the rename map (docs/RENAME-MAP.md) records where
# the targets went. Add a file here only with a recorded reason.
EXCLUDED = {
    "docs/README-FULL.md",
}

# Link targets may contain one level of balanced parentheses (e.g.
# foo_(bar).md); the target group matches a parenthesised run as
# well as plain characters, so such a target is not truncated at
# the first ')'. The plain class excludes '(' too, or '(' would
# match as a plain character and the parenthesised alternative
# would never be tried. Nested parens are still truncated.
# (Phase 4, F-28.)
LINK_RE = re.compile(r"!?\[[^\]]*\]\(((?:[^)\s()]|\([^)]*\))+)(?:\s+\"[^\"]*\")?\)")
# Reference links [text][ref] — including collapsed references [text][],
# where the label is the link text itself (fix-audit-2 L-25: the old
# pattern required a non-empty ref, so collapsed references were never
# checked). Groups are (text, ref); an empty ref means collapsed.
REF_LINK_RE = re.compile(r"!?\[(?P<text>[^\]]*)\]\[(?P<ref>[^\]]*)\]")
REF_DEF_RE = re.compile(r"^\s*\[([^\]]+)\]:\s*(\S+)")
# Relative autolinks <./foo.md> / <../foo.md> (fix-audit-2 L-25: these
# were unchecked). Only ./- and ../-prefixed targets match, so <a ...>
# tags, absolute URLs and email autolinks are untouched.
AUTOLINK_RE = re.compile(r"<((?:\./|\../)[^<>\s]*)>")
# Backticked path citations (fix-audit-3 L-20): `path/to/file.ext`,
# `path/to/file.ext:12`, `path/to/file.ext:12-34`, or a bare
# `file.ext:12` / `file.ext:12-34`. The extension must be a known
# file extension: that is what keeps `host:port` out (`io`, `com`
# and friends are not extensions, so `grpc.trongrid.io:50051` never
# matches). The caller additionally requires the span to be
# repo-root-relative (a top-level directory or `../`) or a bare name,
# so bare filenames (`seed.enc.json`), hashes, versions and derivation
# paths (`m/44'/60'/0'/0/0`) never match. Absolute paths, `~` paths,
# URLs and globs cannot match: the first character class has no `/`,
# `~`, `:` or `*`.
BACKTICK_EXTS = (
    "md|markdown|json|jsonl|py|mjs|js|jsx|ts|tsx|mts|cts|svg|png|jpg|"
    "jpeg|gif|webp|log|yml|yaml|toml|lock|css|scss|html|htm|kt|kts|"
    "java|gradle|sh|bash|txt|xml|c|h|cc|cpp|rs|go|mmd|sql|proto|tf"
)
BACKTICK_CITE_RE = re.compile(
    r"`((?:\.\./)?(?:[A-Za-z0-9_.\-]+/)*[A-Za-z0-9_.\-]+\.(?:" + BACKTICK_EXTS + ")"
    r"(?::\d+(?:-\d+)?)?)`"
)
# Top-level directories: a citation starting with one of these (or
# with ../) claims to be repo-root-relative and is therefore checked.
BACKTICK_TOP_DIRS = {
    "apps", "docs", "tools", "tests", "test", "scripts", "registry",
    "templates", "packages", "tasks", "research", "captcha", ".github",
}
# Frozen evidence and dated historical records: exempt from the
# backtick check only. Their citations are historical by design —
# RENAME-MAP and NAMING-MAP record old paths, DECISIONS and
# CHANGELOG are dated logs, the NOV18 files are dated research
# snapshots — and must not be rewritten to current paths.
BACKTICK_EXCLUDED_PREFIXES = ("docs/archive/",)
BACKTICK_EXCLUDED_FILES = {
    "docs/RENAME-MAP.md",
    "docs/DECISIONS.md",
    "CHANGELOG.md",
    "NAMING-MAP.md",
    "docs/REVERIFY-PROGRAMME.md",
    "docs/UI-UX-REFERENCE-RESEARCH.md",
    "NOV18-WALLET-PANEL-RESEARCH.md",
    "NOV18-TRUTH-REPRODUCIBILITY-EVIDENCE.md",
    "NOV18-WALLET-GENERATION-SDK-PICK.md",
    # Cross-repo reference map: its packages/ paths are OneKey and
    # MetaMask monorepo paths, external by design.
    "docs/wallet-reference-map.md",
}
# Implicit bases tried after the citing directory and the repo root.
# The docs' dominant shorthand is relative to the web app (`wallet/`,
# `src/`, `adapters/`); these two bases cover it without guessing at
# deeper roots (apps/android, apps/web/src/wallet, ...), whose
# shorthand stays out of scope.
BACKTICK_BASES = ("apps/web/src", "apps/web")
HEADING_RE = re.compile(r"^(#{1,6})\s+(.+)$")
FENCE_RE = re.compile(r"^\s*(```|~~~)")
# Explicit anchors: <a id="..."> / <a name="..."> (GitHub renders them
# as link targets, as do #L<n> line anchors).
ANCHOR_TAG_RE = re.compile(r"<a\s[^>]*\b(?:id|name)\s*=\s*[\"']([^\"']+)[\"']")
LINE_ANCHOR_RE = re.compile(r"^L(\d+)(?:-L(\d+))?$")


def content_lines(lines):
    """Yield (number, line) for lines that are live Markdown: lines
    inside fenced code blocks are dropped, and HTML comment spans are
    blanked (a multi-line comment blanks through its closing -->).
    Fences and comments do not nest: a fence marker inside a comment
    does not toggle the fence, and a comment marker inside a fence
    does not open a comment. 1E-F30: reference definitions (and links
    and anchors) inside fences or comments used to be collected as
    live, so a broken link could hide behind an example or a
    commented-out block."""
    in_fence = False
    in_comment = False
    for number, line in enumerate(lines, start=1):
        if not in_comment and FENCE_RE.match(line):
            in_fence = not in_fence
            continue
        if in_fence:
            continue
        if in_comment:
            close = line.find("-->")
            if close == -1:
                continue
            in_comment = False
            line = line[close + 3:]
        while True:
            open_at = line.find("<!--")
            if open_at == -1:
                break
            close_at = line.find("-->", open_at + 4)
            if close_at == -1:
                line = line[:open_at]
                in_comment = True
                break
            line = line[:open_at] + line[close_at + 3:]
        yield number, line


def slugify(text):
    """GitHub heading anchor: lowercase, drop punctuation except - and _,
    spaces become hyphens."""
    text = re.sub(r"<[^>]+>", "", text).strip().lower()
    text = re.sub(r"[^\w\s-]", "", text)
    return re.sub(r"\s", "-", text)


def anchors_of(path):
    """Every linkable anchor in a file: heading slugs (with GitHub's
    duplicate suffixes: the second identical heading is slug-1, the
    third slug-2, ...) and explicit <a id>/<a name> anchors.

    L-22: headings inside fenced code blocks are not headings — the old
    code collected them, so a bad anchor could pass via a ```-fenced
    "# example" line. #L<n> line anchors are handled separately in
    check_file via is_line_anchor (a range L<n>-L<m> is one anchor).
    1E-F30: the same rule now covers HTML comments — an <a id> or a
    heading inside a comment is not a live anchor.
    """
    anchors = set()
    counts = {}
    with open(path, encoding="utf-8") as fh:
        lines = fh.readlines()
    for _number, line in content_lines(lines):
        m = HEADING_RE.match(line.rstrip("\n"))
        if m:
            slug = slugify(m.group(2))
            seen = counts.get(slug, 0)
            counts[slug] = seen + 1
            anchors.add(slug if seen == 0 else f"{slug}-{seen}")
        for anchor in ANCHOR_TAG_RE.findall(line):
            anchors.add(anchor)
    return anchors


def line_count_of(path):
    with open(path, encoding="utf-8") as fh:
        return sum(1 for _ in fh)


def is_line_anchor(anchor, line_count):
    """#L<n> / #L<n>-L<m>: valid when every named line exists."""
    m = LINE_ANCHOR_RE.match(anchor)
    if not m:
        return False
    first = int(m.group(1))
    last = int(m.group(2)) if m.group(2) else first
    return 1 <= first <= last <= line_count


def markdown_files():
    found = []
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames
                       if d not in (".git", "node_modules", ".venv", "__pycache__")]
        for name in filenames:
            if name.endswith(".md"):
                path = os.path.join(dirpath, name)
                if os.path.relpath(path, ROOT) in EXCLUDED:
                    continue
                found.append(path)
    return sorted(found)


def check_file(path, cache, basenames):
    failures = []
    with open(path, encoding="utf-8") as fh:
        lines = fh.readlines()
    # 1E-F30: definitions, links and anchors are collected from live
    # lines only — a [ref]: target inside a fenced example or an HTML
    # comment is not a definition, and a link inside either is not a
    # live link. (The old code collected defs from every line while
    # the link loop already skipped fences, so a fenced def could
    # satisfy — or fail — a live reference link.)
    live = list(content_lines(lines))
    defs = {}
    for _number, line in live:
        m = REF_DEF_RE.match(line)
        if m:
            defs[m.group(1).lower()] = m.group(2)
    rel_path = os.path.relpath(path, ROOT)
    backtick_on = not (
        rel_path.startswith(BACKTICK_EXCLUDED_PREFIXES)
        or rel_path in BACKTICK_EXCLUDED_FILES
    )
    for number, line in live:
        targets = LINK_RE.findall(line)
        for m in REF_LINK_RE.finditer(line):
            # Collapsed reference [text][]: the label is the link text.
            key = (m.group('ref') or m.group('text')).lower()
            if key in defs:
                targets.append(defs[key])
        # Relative autolinks resolve like any other relative target
        # (including a #anchor, handled by the shared loop below).
        targets.extend(AUTOLINK_RE.findall(line))
        for target in targets:
            target = target.strip()
            if not target:
                continue
            if target.startswith(("http://", "https://", "mailto:")):
                continue
            if target.startswith("#"):
                anchor = urllib.parse.unquote(target[1:])
                if anchor and anchor not in cache.setdefault(path, anchors_of(path)):
                    # #L<n> line anchors resolve against the file's
                    # line count, not its headings.
                    if not is_line_anchor(anchor, line_count_of(path)):
                        failures.append((number, target, "anchor not found"))
                continue
            if "#" in target:
                rel, _, anchor = target.partition("#")
                anchor = urllib.parse.unquote(anchor)
            else:
                rel, anchor = target, ""
            rel = urllib.parse.unquote(rel)
            resolved = os.path.normpath(os.path.join(os.path.dirname(path), rel))
            if not os.path.exists(resolved):
                failures.append((number, target, "target not found"))
            elif anchor:
                if anchor not in cache.setdefault(resolved, anchors_of(resolved)):
                    if not is_line_anchor(anchor, line_count_of(resolved)):
                        failures.append((number, target, "anchor not found"))
        # Backticked path citations (fix-audit-3 L-20). Fenced lines
        # are already skipped above, so grep output inside ``` blocks
        # is never treated as a citation. Only verifiable citations
        # are checked: repo-root-relative (a top-level directory or
        # `../`) or a bare `file.ext:line`. Elided paths (`.../...`)
        # are skipped. Resolution tries the citing file's directory,
        # the repository root, the implicit web-app bases, and — for
        # bare names only — the unique basename match.
        if backtick_on:
            for m in BACKTICK_CITE_RE.finditer(line):
                span = m.group(1)
                cited, _, line_ref = span.partition(":")
                if "..." in cited or "NNNN" in cited:
                    continue
                if "/" in cited:
                    first = cited.split("/")[0]
                    if first != ".." and first not in BACKTICK_TOP_DIRS:
                        continue
                elif not line_ref:
                    continue
                candidates = [
                    os.path.normpath(os.path.join(os.path.dirname(path), cited)),
                    os.path.normpath(os.path.join(ROOT, cited)),
                ]
                candidates.extend(
                    os.path.normpath(os.path.join(ROOT, base, cited))
                    for base in BACKTICK_BASES
                )
                resolved = next((c for c in candidates if os.path.exists(c)), None)
                if resolved is None and "/" not in cited:
                    matches = basenames.get(cited, [])
                    if len(matches) == 1:
                        resolved = matches[0]
                if resolved is None:
                    failures.append((number, span, "backticked path not found"))
                elif line_ref:
                    first, _, last = line_ref.partition("-")
                    first = int(first)
                    last = int(last) if last else first
                    if not 1 <= first <= last <= line_count_of(resolved):
                        failures.append((number, span, "backticked line out of range"))
    return failures


def basename_index():
    """basename -> [repo-relative paths] for every file in the tree."""
    index = {}
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames
                       if d not in (".git", "node_modules", ".venv", "__pycache__")]
        for name in filenames:
            index.setdefault(name, []).append(os.path.join(dirpath, name))
    return index


def main():
    total = 0
    failed = 0
    basenames = basename_index()
    for path in markdown_files():
        cache = {}
        problems = check_file(path, cache, basenames)
        total += 1
        for number, target, reason in problems:
            failed += 1
            print(f"{os.path.relpath(path, ROOT)}:{number}: {target} ({reason})")
    if failed:
        print(f"check-links: {failed} broken internal link(s) in {total} files")
        return 1
    print(f"check-links: OK ({total} files)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
