# Incident log

This is Bawa's public incident log. It records security incidents that
affect people who use the live wallet or build from this repository, and
the failure classes the wallet is designed against. It is written in
Bawa's own words and kept current by the maintainers.

## Disclosure practice

- **What gets an entry.** Any confirmed incident affecting user funds,
  keys, or the availability of the live wallet. Near-misses and
  vulnerabilities caught before exploitation are recorded at maintainer
  discretion, because a log that only shows disasters teaches nothing.
- **When.** A new entry is published within 72 hours of confirming a
  user-affecting incident. While an incident is open, its entry is
  updated with dated notes as facts change. Entries are never silently
  edited or deleted: corrections are added as dated updates so the
  record shows what was believed, and when.
- **Entry fields.** Date, type, severity, status, funds affected,
  impact, dated updates, and the fix commit where one exists.
- **Severity.** Critical means user funds or keys are at risk now.
  High means funds or keys were at risk, or personal data was exposed.
  Medium means a security property was weakened without known
  exploitation. Low means availability or a minor property was affected.
- **What is never published.** Recovery phrases, private keys, extended
  private keys, vault material, credentials, or exploit detail that
  would put users at risk before a fix ships. The full list is in
  [SECURITY.md](../SECURITY.md), and reporting a vulnerability follows
  the procedure in [docs/SECURITY.md](SECURITY.md).

## Current record

No known incidents affecting user funds or keys as of 2026-12-11.

That is an honest empty state, not a claim of perfection. Bawa is a
reference wallet and builder with a small user base; the absence of
entries says only that no incident meeting the criteria above is known.
When one is confirmed, it will appear here under the practice above.

## Designed against

Real wallet incidents in the field fall into recurring classes. Bawa is
designed against each of these, and the countermeasure is named so a
builder can check it rather than trust it.

1. **Extension and dependency supply-chain compromise.** A compromised
   dependency or build tool ships malicious code inside a trusted
   wallet. Countermeasures: dependency age gates, no install scripts,
   frozen lockfiles, and provenance checks on release artefacts. The
   supply-chain rules are hard requirements in the guide
   (`docs/CREATE-THIS-SPEC.md` §33.2), and dependency sandboxing —
   key-handling code cannot reach the network, network code cannot
   reach keys — is the recorded optional build on top.
2. **Seed material leaking into analytics or crash reporting.**
   Recovery phrases or private keys end up in telemetry, logs, or error
   reports sent to a third party. Countermeasures: no analytics by
   default, secret material never written to a log, and privacy hygiene
   as a hard rule in the guide (§33.2). Anything that could recreate a
   wallet stays on the user's machine.
3. **Reduced-entropy key generation.** A weak random source or a
   derivation bug makes keys guessable even though the phrase looks
   normal. Countermeasures: derivation paths are pinned per chain and
   fixture-tested against known vectors (guide §3), so a silent change
   in key generation fails tests instead of shipping.
4. **Shipping-data and support-channel phishing.** A customer list —
   names, addresses, order details — becomes a target list for
   phishing or physical theft, and fake support channels harvest
   phrases. Countermeasures: collect as little personal data as the
   product allows (Bawa collects none by default), never ask for a
   recovery phrase in any support flow, and say so plainly wherever a
   user might be tricked into offering one.
5. **Bridge and aggregator drains.** A swap or bridge path approves an
   unlimited allowance, or routes funds to a recipient the user never
   saw. Countermeasures: swap paths disclose recipients and amounts
   before signing, approvals are exact-amount where the protocol
   allows, and unlimited approvals are never requested (guide §15.8).
6. **Secrets in logs and over-powerful sessions.** Session tokens,
   viewing keys, or personal data reach server logs — including logs
   kept by self-hosted observability tools — and a server can queue
   approvals or raise spending limits that a later unlock silently
   completes. Countermeasures: secrets and personal data are redacted
   before anything is logged; observability tools are part of the
   attack surface, patched and access-controlled like production; and
   signing binds to user-visible intent at signing time, so no queued
   server-side approval can complete without the user seeing exactly
   what they are signing.
7. **Key-derivation and signing implementation leaks.** A bug in one
   derivation or signing path exposes one address type's private keys
   while the seed phrase itself stays safe, so "rotate everything" and
   "do nothing" are both wrong advice. Countermeasures: per-address-type
   derivation and signing fixtures pin every path; known-bad firmware
   or app versions get a hard warning rather than a quiet note; and
   recovery guidance distinguishes which funds must move from which
   need not, instead of treating every leak as a full seed compromise.
