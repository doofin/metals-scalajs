# New feature and improvement ideas

## Purpose

This plan explores ways the Scala.js-based extension could offer a better
experience than a direct port of the existing Metals VS Code extension. These
are hypotheses, not commitments: first compare each idea against the upstream
extension and confirm that it solves a real user problem. Core feature parity
and reliable server startup remain prerequisites, not differentiators.

The strongest current opportunity is a more trustworthy feedback loop:
diagnostics should track the latest source, and the extension should make
startup and build readiness easy to understand.

## Candidate ideas

### 1. Fresh, explainable diagnostics

**Priority: first to investigate; high user value**

The reported case of an error remaining visible after it is fixed is a concrete
pain point. Make diagnostic freshness and latency a reliability goal rather
than adding a second diagnostics UI.

- Reproduce the issue with a fixture that introduces and fixes an error, then
  repeat with rapid edits, multiple files, and a build import in progress.
- Determine whether the stale result originates in Metals, LSP diagnostic
  versioning/order, or the VS Code client before choosing a workaround.
- Prefer version-aware rejection of outdated publications when the protocol
  provides enough information. Do not clear valid diagnostics just because a
  document changed or a timer elapsed.
- Add integration assertions that the fixed diagnostic disappears and that a
  later valid diagnostic remains visible.
- If the root cause is in Metals, prefer fixing or reporting it upstream over
  maintaining a client-side workaround that diverges from LSP behavior.

**Possible distinction:** users can trust that the editor reflects their
current code, with measurable freshness behavior rather than opaque delays.
This only differentiates the extension if it is demonstrably better than the
upstream behavior.

### 2. Workspace readiness and actionable recovery

**Priority: high value; medium effort**

Present the existing startup/build lifecycle as a compact, actionable status:
Java found, Metals resolved, server initialized, build import running or
complete, and workspace ready or blocked.

- Give each blocked state a useful next action, such as selecting a JDK,
  retrying build import, or opening the relevant output.
- Keep detailed logs in the existing output channel; make the status surface a
  summary and navigation aid, not another log viewer.
- Distinguish “language server is running” from “build targets are ready” so
  users know why language features may not yet work.
- Reuse Metals' existing progress, doctor, and build information where
  available instead of duplicating server diagnostics.

**Possible distinction:** the extension helps users recover from setup and
build-import problems instead of merely reporting that startup failed.

### 3. Reproducible and offline-aware setup

**Priority: medium; defer until startup parity is established**

Make it clear which Java and Metals versions a workspace is using and what is
cached or still needs network access.

- Show the resolved Java executable/version and Metals version in a concise
  status/details view.
- Explain resolution failures with the attempted coordinate/repositories and
  a safe retry path.
- Consider an explicit “prepare/cache this workspace” action for users who
  need to work offline or on restricted networks.
- Keep workspace overrides opt-in and document precedence relative to VS Code
  settings and environment variables.

**Possible distinction:** predictable onboarding and fewer surprises in
restricted, remote, or reproducible development environments.

**Guardrail:** do not build a second dependency manager. Reuse Coursier and the
existing server resolution path; add caching controls only when tests and user
feedback show a gap.

### 4. Scala-focused symbol navigation modes

**Priority: low-to-medium; build on the current document-symbol middleware**

The current middleware experiments with a compact outline containing methods,
functions, modules, and objects. This could become a deliberate, optional
Scala-oriented navigation mode rather than a hard-coded filter.

- Compare the current behavior with upstream before claiming a distinction.
- Consider selectable views, such as a compact object/method outline and a
  complete structural outline.
- Preserve useful hierarchy and symbol metadata; do not silently discard
  classes or other symbol kinds in the default view.
- Test nested objects/classes and verify that filtering never makes relevant
  methods unreachable.

**Possible distinction:** a configurable outline optimized for navigating
Scala source, while retaining the complete view for users who need it.

### 5. A small Scala.js extension-authoring layer

**Priority: exploratory; long-term**

If this project is also intended to be a reusable Scala.js extension platform,
consider extracting stable typed helpers for registering VS Code features,
language-client middleware, commands, and lifecycle resources.

- Build on existing `com.ecofunctor.vsc` helpers rather than creating a
  competing abstraction.
- Keep JavaScript interop explicit and narrow; expose only APIs proven by
  real features in this extension.
- Validate the value with a second small extension or independently useful
  example before treating the layer as a supported public API.

**Possible distinction:** Scala teams can author and test extension-host
behavior in Scala while continuing to use the VS Code and Metals ecosystems.

## Recommended sequence

1. Finish a parity inventory and mark which ideas are already supported by
   upstream.
2. Investigate and reproduce diagnostic staleness; add a regression test
   before implementing any special handling.
3. If the cause is client-side and can be fixed without violating LSP
   semantics, ship the freshness fix as the first quality differentiator.
4. Add a minimal workspace-readiness summary only after the current startup
   and build-import lifecycle has clear integration tests.
5. Gather feedback before investing in offline setup, alternative symbol
   views, or a public Scala.js authoring API.

## Evaluation criteria

For each candidate, record:

- The user problem and evidence that it occurs.
- Whether upstream already solves it and what measurable improvement is
  proposed.
- Whether the extension host or Metals server owns the behavior.
- A narrow acceptance test and a way to observe regressions.
- Ongoing maintenance cost, including platform and LSP compatibility.

Do not pursue an idea solely because Scala.js makes it possible. Prefer
improvements that are visible to users, testable end to end, and do not
duplicate responsibilities that Metals already handles well.
