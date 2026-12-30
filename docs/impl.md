# implementation notes
This project aims to migrate the existing metals vscode extension(written in TypeScript) to a Scala.js-based implementation.

This document is mostly hand-written, not generated from AI. so this should be treated with high confidence.

- original implementation is in `src-res/metals-vscode`. server side logic is src-res/metals/
- an half done Scala.js migration is at `src-ref/scalaMetals-half`, which can be utilized

## principles:
- keep the migration incremental, starting with the most crucial features and gradually expanding.
- DRY: check the library `com.ecofunctor.vsc` for existing Scala.js bindings and utilities, including integration test utils that can be reused in the migration. 
- use functional programming principles, but don’t overcomplicate. don't use recursion unnecessarily. 
- write modular and reusable code.
- use metals mcp.
- unit test: `sbt test`
- integration test: `npm test`
- AI/agent: don't modify this document.


## actual steps
1st step:
- understand the existing TypeScript implementation and identify the components that need to be migrated to Scala.js. write down the information in a new file metals-typescript.md
- think about how to do the migration and document the plan in a new file impl-plan.md
- think about the first steps, like bloop integration, get java home, connect to the metals server, etc and whats a good MVP.
- analyze how the original one in `src-res/metals-vscode` do for those MVP features.
- list the crucial tools invoked by the extension, such as Java, Coursier, and Metals, etc. and understand how they are used in the MVP features

2nd step: implement the MVP:
- assume we have a installed JDK, installed Coursier, and network access to resolve a pinned Metals version.
- what's the current state of the MVP and the current issues? maybe language client version mismatches?
- ok, run npm test again and debug
- check MVP status, and what's the next step?
- ok, let's test the document symbol
- implement the lsp middleware to filter document symbols(just show methods, functions and objects) in a new file. remember to use com.ecofunctor.vsc
- ok, I've implemented the LSP middleware to filter document symbols, but now no symbols are showing up. fix it

3rd step: refine and expand the migration:
- all good, what’s the recommended next steps 
- the old extension sometimes delay on diagnostics, for example, when an error is resolved it's still showing up.
- think about potential good different features/improvements that will possibly position our new extension differently from the original one and write down the ideas in new-features-plan.md
- analyze and think what features are already supported for free, as we have implemented the lsp client.
- think about the code lens feature for unit tests, check the original implementation in `src-res/metals-vscode` 
- when I click "test" CodeLens, it fails. fix this
- think about formatting with scalafmt, check the original implementation.
- move lsp client request commands to a separate file for better modularity
- Status Bar: add a status bar item "mScala", when clicked, show a dialog with current sbt project name and their platform type(jvm,js,native,etc)
- add support for commenting code. now i got "command 'extension.multiCommand.execute' not found"
- add "sbt i" command to install vsix. 
- add feature: go to matching braces
- add code actions to generate brief docstrings(no parameters, returns) for methods and functions, objects, classes, etc. utilize the document symbol information


4th phase: 
- provide go to definition for class files, JARs, decompiled content, and decorations(already implemented via LSP)
- go to definition for package when package is a folder: can we list the files within the folder and allow navigation to them? 
- not work. go to definition for a package folder: if Metals has no definition for a package clause in a file located under that package folder, list sibling Scala files through the document URI's workspace filesystem and navigate to the selected file. This also supports decompiled sources under `.metals/readonly`. try browsing `typings.vscode.mod`(under `.metals/readonly/dependencies/vscode_sjs1_3-sources.jar/typings/vscode/mod/`)
- add syntax highlighting on hover tooltip(show syntax highlighted scala code in the tooltip), similar to the original extension at src-res/metals-vscode
- add code lens support for unit tests, similar to the original extension.
- when code lens is unavailable, show a message 
- Ensure Scala syntax grammar is installed so modifiers such as `private` and `final` are highlighted in the editor and hover tooltip.
- investigate if we can use better type information for lsp request like client.sendRequest. refer to src-res/metals for server side code. don't code yet.
- Add a New Scala File command to Explorer folder context menus, using Metals' `new-scala-file` request.
- look at original extension for creating new Scala files. use quick pick
- create new Scala files: not work after last changes.
- Support Metals settings for JVM properties, MCP, test Code Lenses, icons, semantic highlighting, and project Java home.
- go to symbol in workspace: implement a middle ware to filter out symbols which are not in the current workspace.(allow user to hide symbols in library,etc)
- add a test case in BrowsePackageFilesSuite for `typings.vscode.mod`(under `.metals/readonly/dependencies/vscode_sjs1_3-sources.jar/typings/vscode/mod/`) so it can resolve package paths to this folder(the quick pick contains this folder item). assuming the folder exists, no need to mock/create it.

5th phase: 
- Expose Metals' "Recompile workspace" and confirmation-based "Clear caches and reimport project" commands through the Command Palette.
- code action for case split(match exhaustive). we already have autocompletion for match case via lsp. it will provide code actions for a value
- Add a code action to case-split a value into an exhaustive match. needs implementation on server side.
- setup github actions for release  to build vsix so that users can easily download it from github. make the action trigger on new tags.

## REPL feature
- REPL support for interactive Scala sessions(sbt console) like a Haskell-style REPL


## metals configuration
- Metals User Configuration:check original extension, and make metals configuration complete
- make package.json modular: split the configuration section into a separate file.

## metals extra features
Metals supports two kinds of JSON-RPC endpoints(https://scalameta.org/metals/docs/integrations/new-editor#metals-lsp-extensions):
- Language Server Protocol: for the main functionality of the server, including editor text synchronization and semantic features such as goto definition.
- Metals extensions: for additional functionality that is missing in LSP but improves the user experience.
- when click "mScala" in status bar:when multiple build targets found, display all of them rather than showing error. also display the current metals server version.

## metals v2 and metals version handling
- when downloading other versions of Metals, display a progress notification
- investigate the new metals v2(https://metals-lsp.org/), its features compared to the current version 1.6.9


## new features
Here's potential new features aside from the original extension:
- scala REPL like interactive scala , or haskell style REPL
- 
