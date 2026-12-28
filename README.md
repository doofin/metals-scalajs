# metals extension with Scala.js
This is a rewrite of the original metals extension(https://github.com/scalameta/metals-vscode) using Scala.js. It also introduces some new features.

Download at [releases](https://github.com/doofin/metals-scalajs/releases) or build from source.


Prerequisites:
- [coursier](https://get-coursier.io/) available in your PATH

New features:
- go to definition for package folders(show the list of files within the folder). For example, go to definition for `import typings.vscode.mod` will show the files within the `mod` folder in a quick pick list.<img width="500" alt="image" src="https://github.com/user-attachments/assets/175fb135-e329-454f-9fdb-1d8f86cbd7e4" />
- simplified view of document symbols(so it only shows methods, classes, etc, not values)



Existing features:
As most features are provided via lsp by metals server, many features are almost automatically available in this extension,as it implements the lsp client:

| Feature               | Status | Notes                                                                                            |
| --------------------- | :----: | ------------------------------------------------------------------------------------------------ |
| Import build          |   Y    | Works with sbt, Gradle, Maven, Mill and Bloop.                                                   |
| Compile errors        |   Y    | Syntax errors as you type and type errors on file save.                                          |
| Completions           |   Y    |                                                                                                  |
| Hover (type at point) |   Y    |                                                                                                  |
| Goto definition       |   Y    | Works for project sources and Java/Scala library dependencies.                                   |
| Document symbols      |   Y    |                                                                                                  |
| Formatting            |   Y    | Uses Scalafmt.                                                                                   |
| Find references       |   Y    |                                                                                                  |
| Find implementations  |   Y    |                                                                                                  |
| Workspace symbol      |   Y    | Searches workspace sources and library dependencies. All-lowercase queries are case-insensitive. |
| Highlight             |   Y    |                                                                                                  |
| Folding               |   Y    |                                                                                                  |
| Rename symbol         |   Y    |                                                                                                  |
| Run/Debug             |   Y    |                                                                                                  |
| Code actions          |   Y    |                                                                                                  |
| Organize imports      |   Y    |                                                                                                  |
| Show implicits        |   Y    |                                                                                                  |
| Basic Java support    |   Y    | Most basic features aside from signature help and semantic tokens.                               |


## Get started

Requirements: [Node.js/npm](https://nodejs.org/) and [sbt](https://www.scala-sbt.org/).

1. Clone the repository and open it in VS Code. Let Metals import the sbt build.
2. Run `sbt open` in the project root. This compiles the extension and opens a VS Code Extension Development Host. The first run may take a while.
3. In the new window, open the Command Palette, run **Hello World**, and
   confirm the notification appears.
4. To try the language server, open a Plain Text document, type `AAA`, and
   confirm the warning appears. Request completion to see TypeScript and
   JavaScript suggestions.

## Build and package

Compile the extension and prepare its language server:
```bash
sbt fastOptJS prepareExtension
```

To create a `.vsix` package in `out/`:
```bash
sbt pkg
```

To package and install the extension in the currently selected VS Code instance:
```bash
sbt i
```

## Testing
For MUnit unit tests, use `sbt test`. For details on the Scala.js integration
test setup, see [docs/test.md](./docs/test.md).


Run the integration test(involving the vscode api) with `npm test`. It checks
that the extension activates and registers the Hello World command. 

## Usage
### Use it as a template
click on the `Use this template` button to create a new repository with the same structure in github.

### Use it as sbt dependency
In your `build.sbt` add the following:
```scala
lazy val vsc = RootProject(uri("https://github.com/doofin/vscode-scalajs-hello.git")) 
lazy val root = Project("root", file(".")) dependsOn(vsc)
```

### Use it as a library
**Currently not working** due to jitpack missing npm! Welcome to contribute to fix it.

You can use this project as a library in your project by adding the following to your `build.sbt`:
```scala
resolvers += Resolver.bintrayRepo("jitpack", "https://jitpack.io")
libraryDependencies += "com.github.doofin" % "vscode-scalajs-hello" % "master-SNAPSHOT" // might be wrong
```

You can find the latest version on
[jitpack.](https://jitpack.io/#doofin/vscode-scalajs-hello)

Note: 
 - I recommend using the Metals extension for Scala in VSCode.
 - If you have any issues, please open an issue on this repository.

## Project structure
The project file structure in src/main/scala is as follows:
```bash
src/main/scala
├── extensionMain.scala // main entry point for the extension
├── commands.scala, codeActions.scala,etc // files for different extension features
│   ├── facade // facade for extra vscode api
│   ├── io // file and network io functions
src/test/scala // unit tests with MUnit
src/inteTest/scala // integration tests with VS Code api
```

## How to code in Scala js?

In general, javascript functions and classes can be used in the same way as in JS/TS!
If the typechecker disagrees, you can insert casts with `.asInstanceOf[Type]`.

The JS types (like `js.Array`) are available from
```scala
import scala.scalajs.js
```

The VSCode classes and functions are available from
```scala
import typings.vscode.mod as vscode

vscode.window.showInformationMessage("Hello World!")
```

Some additional types are available in the `anon` subpackage, for example:
```scala
import typings.vscode.anon.Dispose
// register a command. The cast is necessary due to typescript conversion limitations.
vscode.commands.registerCommand(name, fun).asInstanceOf[Dispose]
```

You can find more information and tutorials on the [Scala.js website](https://www.scala-js.org/).

# references:
 - original [vscode-scalajs-hello](https://github.com/pme123/vscode-scalajs-hello) with Scala 3.3.3 and sbt.version=1.9.7.
 - [VSCode Extension Samples](https://github.com/microsoft/vscode-extension-samples) repository.
 - [visualstudio.com/api/get-started](https://code.visualstudio.com/api/get-started/your-first-extension) in typescript.
 - [scalablytyped.com](https://scalablytyped.org/docs/plugin) for the typing plugin.
 - [scala js](https://www.scala-js.org/doc/project/) for the scala.js project.
 - [SBT](https://www.scala-sbt.org) build tool for building the project
 - [scalajs-bundler](https://github.com/scalacenter/scalajs-bundler) for bundling the JavaScript dependencies

# Motivation
Originally, I tried to simplify the view of document symbols(so it only shows methods, classes, etc, not values). I tried to contribute to the Metals server side, but found it challenging to make the unit tests work, and the CI and tests running took long time. so I do some research and found that there is an middleware mechanism in VSCode extensions that allows to intercept and modify the lsp messages.

Then I clone the original metals extension(written in TypeScript) and ask AI to add the feature. However, this is not successful(may be due to the hybrid nature of typescript, or my lack of familiarity with TypeScript).

Why spend so much effort on a language I don't like? And I also have some experience with Scala.js with vscode extensions before, so I decided to try implementing the whole extension in Scala.js. It's much more enjoyable, and the effort required is much lower than I anticipated, as most features come for free thanks to metals server and lsp.
