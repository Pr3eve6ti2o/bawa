# ADR-0011: The end-to-end harness runs against the root-base build

- **Status:** Accepted
- **Date:** 2026-11-20 (corrected 2026-12-02)
- **Deciders:** Repository owner and the testing lane

## Context

End-to-end (E2E) tests drive the built wallet in a real browser, unlike
unit tests, which test code in isolation. For the E2E results to mean
anything, the tests must run against the same build the user would get.
The repository has two ways of building the web wallet: the development
server, which serves source files with hot reloading, and the production
build, which bundles, minifies, and serves the finished files. Testing
against the development server would test a different artifact from the
one users receive — different bundling, different asset handling,
different performance — so the harness must test the production build.

The production build used for E2E is the root-base build. "Root-base"
means the build is produced with the base path set to the site root, as
opposed to the `/bawa/` subpath the live site uses on GitHub Pages. The
harness builds it with `build:e2e` and serves it with `preview:e2e`, on
port 4193 by default (controlled by the `E2E_PORT` environment variable).

Two things were learned while setting this up, and both are recorded here
because they change how failures are read. First, the failure mechanism:
when the harness fails, it fails with a route 404 — a page the browser
asked for that the server does not have — not with missing assets. That
means a failing E2E run points at routing, not at the bundle. Second, the
verified run that proved the harness worked was first reported as 18
passed and 6 failed; the correction dated 2026-12-02 records the true
count as 17 passed and 7 failed, with all 7 diagnosed and re-run to
green. The corrected count is the record; the earlier count was a
miscount, not a different run.

## Decision

- The E2E harness runs against the root-base production build, built with
  `build:e2e` and served with `preview:e2e`.
- The default E2E port is 4193, set by the `E2E_PORT` environment
  variable.
- E2E failures are read as route failures first: a 404 on a route, not
  missing assets, is the expected failure shape.

## Verified run

The harness was verified with a run of 24 tests: 17 passed and 7 failed.
All 7 failures were diagnosed — each one traced to a specific cause, not
left as an unexplained red — and re-run to green. The run therefore
proved two things: the harness can run the full suite against the
root-base build, and its failures are diagnosable.

## Options considered

- **Root-base production build via `build:e2e` / `preview:e2e` (chosen).**
  Tests the artifact closest to what users receive, on a stable port,
  with a known failure shape.
- **Development server.** Rejected. The dev server serves unbundled
  source with hot reloading; a test that passes there may fail against
  the production bundle, and a test that fails there may be a dev-server
  artefact rather than a real bug.
- **The `/bawa/` subpath build (the GitHub Pages layout).** Rejected for
  the harness. The subpath build is what the live site serves, but the
  harness needs a root-base build so its routes resolve without the
  subpath prefix; the live site's own serving is verified separately by
  the live checks.

## Consequences

- E2E results describe the production build, so a green E2E run is
  evidence about the artifact users receive, not about the development
  server.
- The harness has a fixed port (4193 by default) and fixed build
  commands, so any lane can run it the same way and get comparable
  results.
- When an E2E run fails, the first thing to check is routing — a 404 on
  a route — before suspecting the bundle or the assets.

## Correction

- **2026-12-02:** The verified run's count is corrected from 18 passed
  / 6 failed to 17 passed / 7 failed. All 7 failures were diagnosed and
  re-run to green. The earlier figure was a miscount of the same run.

## Related records

- The E2E harness scripts (`build:e2e`, `preview:e2e`) live in
  `apps/web/package.json`.
- The verification run and its diagnoses are recorded in the testing
  lane's notes; the harness's later use is covered by the guide's testing
  sections.
