# Metals VS Code TypeScript implementation

## Scope and repository layout

The reference VS Code extension is in [`src-ref/metals-vscode`](../src-ref/metals-vscode/).
Its extension-host implementation is TypeScript under `src/`, with
[`src/extension.ts`](../src-ref/metals-vscode/src/extension.ts) as the main
activation and wiring module. The VS Code manifest and declarative
contributions are in [`package.json`](../src-ref/metals-vscode/package.json).

The Metals language server is a separate JVM project in
[`src-ref/metals`](../src-ref/metals/). Migrating the extension host to
Scala.js does not mean porting the language server: the extension must continue
to launch and communicate with the existing server using the Language Server
Protocol (LSP).

The paths in [`impl.md`](./impl.md) refer to `src-res/`; in this checkout the
reference sources are under `src-ref/`.

## Extension-host responsibilities

| Area | TypeScript implementation | Responsibility |
| --- | --- | --- |
| Lifecycle and composition | `src/extension.ts`, `src/index.ts` | Activate/deactivate the extension, initialize settings and state, launch the server, register providers and commands, and dispose resources. |
| Server startup and updates | `src/fetchMetals.ts`, `src/getServerOptions.ts`, `src/getServerVersion.ts`, `src/checkServerVersion.ts`, `src/setupCoursier.ts`, `src/downloadProgress.ts` | Resolve/download the server, configure Java and process options, report progress, and supply server options to the language client. |
| LSP integration | `src/extension.ts`, `src/lspMiddleware.ts`, `src/documentSelector.ts`, `src/interfaces/` | Construct/configure `vscode-languageclient`, select supported documents, exchange initialization/configuration data, handle middleware and protocol conversions, and expose typed client/server command contracts. |
| Commands and editor features | `src/extension.ts`, `src/commands/`, `src/workbenchCommands.ts`, `src/openSymbolSearch.ts`, `src/goToLocation.ts`, `src/hoverExtension.ts`, `src/metalsCopyPaste.ts` | Register commands and implement navigation, symbol search, hover, copy/paste, restart, and editor interactions. Most language-specific computation remains in the server and is requested over LSP. |
| Views and status UI | `src/treeview.ts`, `src/findInFiles.ts`, `src/doctor.ts`, `src/releaseNotesProvider.ts`, `src/` status and progress modules | Create tree views, diagnostics/doctor UI, release notes, output/status UI, and other VS Code-facing presentation. |
| Test Explorer | `src/testExplorer/` | Maintain VS Code test items and run/debug profiles; discover suites and cases and translate test-run events between VS Code and Metals over LSP commands/notifications. |
| Debugging | `src/debugger/`, `src/detectLaunchConfigurationChanges.ts` | Register Scala debug configuration providers and adapter descriptors, interpret server-provided run/debug data, and manage run tasks, JVM options, and environment variables. |
| Virtual/decompiled files | `src/classFileCustomEditor.ts`, `src/metalsContentProvider.ts`, `src/jarFileSystemProvider.ts`, `src/decorationProtocol.ts` | Register custom editors, content and filesystem providers, and protocol handling for class files, JARs, decompiled content, and decorations. |
| Settings, Java, and utilities | `src/getJava*.ts`, `src/readRequiredVmOptions.ts`, `src/ConfigurationTarget.ts`, `src/util.ts`, `src/types.ts`, `src/interfaces/` | Normalize configuration, resolve Java/JVM settings, and provide shared helpers and API contracts. |
| Tests | `src/test/unit/`, `src/test/extension/` | Unit-test pure helpers and run extension-host tests against VS Code APIs and the Test Explorer. |

This is a set of functional areas, not a recommendation to translate each
TypeScript file one-for-one. `extension.ts` is a large composition root; it
should be split into Scala.js modules as responsibilities move, while preserving
the current behavior and LSP contracts.

## Declarative extension surface

`package.json` contributes activation events, language IDs and file
associations, grammars, commands, settings, menus, views, and a custom editor.
These are VS Code manifest declarations, not extension-host logic; they should
remain in the extension package and be migrated only when a specific manifest
change is required. Likewise, syntax resources, icons, and other packaged
assets are not Scala code.

The TypeScript project uses the VS Code API and `vscode-languageclient/node`.
The Scala.js implementation needs compatible VS Code facades and a deliberate
interop boundary for the language client, Node APIs, callbacks, promises,
disposables, and protocol payloads. Types in `src/interfaces/` are a useful
inventory of those contracts, but the upstream TypeScript files should remain
the behavioral reference until their Scala.js replacements are verified.

## Current Scala.js starting point

This repository already has an sbt/Scala.js build in [`build.sbt`](../build.sbt)
and a minimal extension entry point in
[`src/main/scala/vscextension/extensionMain.scala`](../src/main/scala/vscextension/extensionMain.scala).
That entry point demonstrates VS Code API calls through Scala.js facades and a
third-party Scala.js extension library; it is not yet a port of the Metals
extension. `src/main/scala-pure/` and `src/test/` hold independent pure Scala.js
code and tests. The extension-host smoke test is under `src/inteTest/` and is
compiled through the separate `integrationTest` sbt project.

The current build also has packaging tasks that copy the compiled Scala.js
bundle and server assets into an extension output directory. Confirm and adapt
those paths as part of the migration rather than assuming the reference
extension can be packaged by the demo build unchanged.
