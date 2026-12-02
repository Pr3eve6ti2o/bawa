#!/usr/bin/env python3
"""Check internal links in the repo's Markdown files.

Verifies, for every Markdown file under the repository root (the whole
tree, excluding .git, node_modules, .venv, __pycache__ and the frozen
snapshots in EXCLUDED):
  - relative link targets resolve to an existing file or directory;
  - #anchors resolve to a heading in the target file (GitHub slug rules,
    including duplicate-heading -1/-2 suffixes), an explicit <a id>/<a
    name> anchor, or a #L<n> / #L<n>-L<m> line anchor.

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


def check_file(path, cache):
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
    return failures


def main():
    total = 0
    failed = 0
    for path in markdown_files():
        cache = {}
        problems = check_file(path, cache)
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
