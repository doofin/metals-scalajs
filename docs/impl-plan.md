# Scala.js migration plan
This document is mostly AI written, treat it as a reference rather than a definitive guide.

## Goal and boundary

Replace the Metals VS Code extension's TypeScript extension-host behavior with
Scala.js while retaining the existing VS Code product surface and Metals JVM
language server. The server in [`src-ref/metals`](../src-ref/metals/) remains a
separate process communicating with the extension over LSP. Keep the upstream
TypeScript extension in [`src-ref/metals-vscode`](../src-ref/metals-vscode/)
as the behavioral reference during the migration.

Do not translate declarative manifest contributions, syntax assets, or the
language server merely because they are adjacent to the TypeScript code.
Preserve `package.json` contributions unless implementation changes require a
manifest update.

## Migration principles

1. **Keep the boundary explicit.** Scala.js owns extension-host behavior;
   Metals continues to own language features and project/build logic behind
   LSP. Use existing protocol requests, notifications, and command payloads.
2. **Migrate in vertical slices.** Each slice should compile, package, activate,
   and have a focused test before taking ownership away from its TypeScript
   equivalent.
3. **Reuse the VS Code ecosystem carefully.** Keep necessary JavaScript
   libraries such as `vscode-languageclient` where they are the supported
   integration point. Call them through typed facades/interop rather than
   reimplementing LSP transport.
4. **Preserve lifecycle correctness.** Track all registrations/disposables,
   propagate asynchronous failures to the existing output/error UI, and retain
   activation/deactivation and cancellation semantics.

## Recommended MVP: start Metals and complete an LSP round trip
The recommendation includes: 
- find a compatible installed JDK, 
- launch a pinned Metals server, 
- connect with vscode-languageclient, 
- and complete an LSP round trip on a small Scala fixture.
-  verify build import through the server,

The first useful milestone:
- prove the complete extension-host-to-server
path, 
- don't port a broad set of commands.

### MVP scope

1. Activate the Scala.js extension for a small Scala workspace and create an
   output channel for launch and client logs.
2. Resolve a compatible **installed** JDK: honor the configured minimum Java
   version, then check `JAVA_HOME` and `PATH`, and verify the selected
   executable's version. Report a clear error if none qualifies. Defer
   downloading/installing a JDK and the full set of platform-specific fallback
   paths.
3. Use a pinned Metals version and Coursier-resolved server classpath for the
   prototype. Build the JVM command for `scala.meta.metals.Main`, preserving
   required JVM options and environment, and launch it as the language
   client's server process. Defer porting Coursier bootstrapping, repository
   mirrors, retry/fallback behavior, and custom launchers until this path works.
4. Create `vscode-languageclient` through a narrow Scala.js interop boundary.
   Start it with the migrated document selector, the minimum required
   initialization options, and `metals` configuration synchronization.
5. On a small sbt fixture, verify that initialization completes, a Scala file
   is opened, one ordinary LSP request receives a response, and diagnostics or
   server output are visible. Stop the client and child process cleanly on
   extension deactivation.

### Bloop boundary

Bloop is not a separate process that this extension should launch directly.
Metals owns build import and its interaction with Bloop; the extension starts

Metals and communicates with it over LSP. For the MVP, verify a fixture project
can be imported by Metals and that the server reports build/Bloop activity.

### MVP from original extension
The original extension’s parts that are essential for starting Metals, connecting through LSP,etc:

1. **Find Java and Coursier.** `getJavaHome.ts` validates Java from `metals.metalsJavaHome`, `JAVA_HOME`, or `PATH`. `setupCoursier.ts`  resolves or downloads Coursier and has a JAR fallback.
2. **Resolve and launch Metals.** `extension.ts` orchestrates startup. `fetchMetals.ts` uses Coursier to fetch the configured Metals artifact and classpath. `getServerOptions.ts` assembles the Java command for `scala.meta.metals.Main`, including JVM options and environment.
3. **Connect through LSP.** The extension creates `vscode-languageclient`, configures document selectors, initialization options, and `metals` settings sync, then starts the client. A successful client start is when it registers the extension window for optional Bloop shutdown tracking.
4. **Let Metals handle Bloop.** Metals owns build import and Bloop interaction. The extension’s Bloop-specific work is optional multi-window tracking: on the last window closing, it requests `build-disconnect-and-shutdown` with a five-second timeout before stopping the client.

**A sensible first Scala.js slice:** 
- pin a Metals version; 
- support an installed compatible JDK and a resolvable Coursier; 
- fetch and launch the real server; 
- start the language client with the original selector and initialization contracts; 
- verify build import and one LSP request on a small sbt fixture; report launch failures and stop cleanly. Defer Coursier/JDK downloads, platform fallbacks, custom launchers, and Bloop multi-window coordination until that round trip works.
- using Coursier to fetch a pinned server is closer to the original extension’s real startup path.


### MVP exit criteria

- The Scala.js extension activates without registering duplicate ownership
  with the legacy extension.
- With a compatible installed JDK and the pinned server dependency available,
  the Metals process starts, the LSP client reaches the initialized state,
  and a request/response succeeds for a Scala document in the fixture.
- Missing/incompatible Java and server-start failures are actionable in the
  output channel and VS Code UI; shutdown disposes the client and process.
- The flow is repeatable in an Extension Development Host. It does not yet
  claim VSIX parity or support every platform-specific download path.

This is deliberately a **connection MVP**, not a feature-complete Metals
extension. After it passes, add normal server resolution/download and Java
installation behavior before expanding into UI features.

## Essential tools and prerequisites
The original extension uses these tools in the startup path:

| Tool                                         | How the extension uses it                                                                                                                                                                                                                                                                         | MVP priority                                                                                                                                                                       |
| -------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Java/JDK**                                 | Finds and validates a Java home, then runs the Metals JVM process. The setup can also ask Coursier to obtain a compatible JDK when one isn’t installed. JVM options come from settings, environment variables, and `.jvmopts`. See `getJavaHome.ts`, `setupCoursier.ts`, and `getJavaOptions.ts`. | **Required.** Start by supporting a compatible installed JDK; add managed JDK downloads later.                                                                                     |
| **Coursier**                                 | Resolves the Metals dependency and returns its classpath. It can also provide a JDK. If no Coursier is found, the extension bootstraps it using OS-specific download commands, with a JAR fallback. See `fetchMetals.ts` and `setupCoursier.ts`.                                                  | **Required to follow the normal server-resolution path.** For the first pass, pin the Metals version and require an installed Coursier; defer bootstrapping and fallback behavior. |
| **Metals server**                            | Runs as a child JVM process: Java gets the resolved classpath and starts `scala.meta.metals.Main`. The extension communicates with it through `vscode-languageclient`, not by calling server internals directly. See `getServerOptions.ts` and `extension.ts`.                                    | **Essential.** Prove startup, initialization, one LSP request/response, and clean shutdown.                                                                                        |
| **Bloop**                                    | Metals manages build import and Bloop interaction. The extension’s notable direct Bloop-related behavior is optional multi-window tracking and a `build-disconnect-and-shutdown` request on final shutdown.                                                                                       | **Don’t launch Bloop directly.** Verify that Metals imports a small fixture project; defer multi-window shutdown coordination.                                                     |
| **VS Code APIs and `vscode-languageclient`** | Supply activation, configuration, output/progress, document selection, and the LSP client/server-process connection.                                                                                                                                                                              | **Essential.** Reuse the original selector and initialization contracts needed for the fixture.                                                                                    |

For a fixture using sbt, **sbt is a test-project dependency**, not ordinarily something the extension itself launches: Metals/Bloop handles build import. The extension may also use `curl`, `gzip`, `tar`, or Windows `move` while bootstrapping Coursier, but those are not necessary for the first MVP if Coursier is preinstalled.

So the lean MVP prerequisites are: VS Code’s extension host, a compatible installed JDK, installed Coursier, and network access to resolve a pinned Metals version. Then validate Metals/Bloop build import through a small workspace, without implementing all the original extension’s download fallbacks or Bloop lifecycle coordination yet.
## Phases

### 1. Establish a runnable migration shell

- Confirm the intended source and output layout in `build.sbt`, the VS Code
  manifest's `main` entry, and `prepareExtension`/packaging tasks.
- Make the current Scala.js entry point load and activate in a VS Code extension
  host, with a minimal activation/deactivation smoke test.
- Keep server assets, extension dependencies, and manifest files in the
  package; verify the packaged extension can resolve them at runtime.
- Record the supported Scala.js/VS Code facade versions and how npm packages
  are supplied to generated JavaScript.

**Exit:** a packaged development extension activates Scala.js and can be
launched/tested without relying on the demo extension's unrelated behavior.

### 2. Define interop and LSP contracts

- Audit `src/interfaces/` and the language-client setup in
  `src/extension.ts`. Define Scala types/facades for the subset of VS Code and
  LanguageClient APIs needed by the first slice.
- Handle JavaScript promises, optional/undefined values, callbacks,
  disposables, URIs, and protocol JSON explicitly at the boundary.
- Implement the MVP's constrained Java lookup and pinned-server launch first,
  then establish a client connection and complete the fixture round trip.
  Preserve document selectors and configuration synchronization; add
  middleware, full initialization capabilities, and custom URI conversion as
  their dependent features are migrated.
- Keep low-level or platform-specific Node behavior behind narrow facades.

**Exit:** Scala.js can start the pinned real server with an installed
compatible JDK, complete an LSP request against the fixture, and shut down
cleanly; focused tests cover Java selection, launch options, and extension-host
startup/disposal.

### 3. Migrate activation and shared infrastructure

- Move lifecycle composition from `src/extension.ts` into a small Scala.js
  activation module and feature registration modules.
- Migrate settings/defaults, Java/server configuration, output/progress
  handling, configuration-change listeners, and shared command registration.
- Preserve existing activation triggers and `MetalsApi` behavior where it is
  consumed by other extension code.
- Use a temporary, explicit feature gate if TypeScript and Scala.js must coexist
  during rollout.

**Exit:** the Scala.js activation path owns server startup and shared lifecycle
without duplicate listeners or registrations.

### 4. Migrate user-facing features by dependency

Suggested order, adjusted where dependency analysis requires:

1. Simple commands and editor helpers (navigation, symbol search, restart).
2. Status/progress, output, doctor, release notes, and configuration UI.
3. Tree views and find-in-files.
4. Virtual documents, JAR filesystem support, decompilation, custom editor,
   and protocol-specific URI conversion.
5. Test Explorer discovery, updates, run/debug profiles, cancellation, and
   test output.
6. Scala debugger providers, launch configuration changes, run tasks, and
   JVM/environment handling.
7. Remaining extension commands and specialized middleware/features.

For each slice, map its TypeScript entry points and LSP contracts, implement
Scala.js ownership, add focused tests, and remove or disable the old
registration. Keep manifest declarations and feature behavior aligned.

**Exit:** all runtime extension-host behavior in the supported migration scope
is implemented and registered from Scala.js; no TypeScript feature path remains
active unintentionally.

### 5. Verify, package, and retire the reference runtime

- Add or port focused tests for pure transformations and extension-host
  behavior; retain the VS Code extension-host test runner for API-dependent
  cases.
- Test clean activation, startup failures, server shutdown, workspace/config
  changes, cancellation, and representative commands/views.
- Package and install the VSIX in a clean VS Code profile; verify its manifest,
  bundled Scala.js output, runtime npm dependencies, server files, and assets.
- Compare the command/settings/view surface against
  `src-ref/metals-vscode/package.json`; document any intentional differences.
- Remove obsolete TypeScript runtime code only after parity is demonstrated.

**Exit:** the VSIX is usable in a clean environment and core behavior has
regression coverage. Keep the upstream reference snapshot available for
comparison as appropriate.

## Validation checklist

- Scala.js compilation and Scala tests pass using the repository's Metals build
  workflow.
- Extension-host tests run in VS Code and cover activation, one representative
  LSP interaction, and disposal.
- Server startup and errors are visible through the extension's output/error
  UI; no failed operation silently becomes a success-shaped fallback.
- Manifest commands, settings, activation events, views, and custom editors
  resolve to active implementations.
- No command/provider/listener is registered twice during or after migration.
- VSIX packaging includes generated JavaScript, required npm runtime modules,
  server launcher/assets, and static extension resources.
