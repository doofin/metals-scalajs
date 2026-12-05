package vscextension
import scala.scalajs.js

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode
import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.inteTestUtils.*
import com.ecofunctor.vsc.inteTestUtils.MochaTest.*
import IntegrationTestMain.thisExtension
import vscode.SymbolKind

import metalsLspMiddleware.*

object metalsImportSuite {
  private val workspaceUri = {
    val workspace = vscode.workspace.workspaceFolders.toOption
      .flatMap(_.headOption)
      .getOrElse(throw new AssertionError("The integration test requires an open workspace."))
    workspace.uri
  }
  private val fixtureUri = vscode.Uri.joinPath(workspaceUri, "src/main/scala/Main.scala")
  private val testFixtureUri = vscode.Uri.joinPath(workspaceUri, "src/test/scala/test1.scala")

  def suite1() =
    suite("Metals imports integration suite") { () =>
      test("Metals MVP imports fixture1") { () =>
        thisExtension.get
          .activate()
          .`then`((_: js.Any) =>
            vscode.commands
              .executeCommand[js.Array[String]]("metalsMvp.importBuild")
              .`then`({ buildTargets =>
                consoleLog(s"Metals build targets: ${buildTargets.mkString(", ")}")

                assert(
                  buildTargets.length > 0,
                  "Metals did not return any build targets for the fixture"
                )
              })
          )
          .asInstanceOf[js.Thenable[Unit]]
      }

      test("Metals provides document symbols") { () =>
        val symbols =
          thisExtension.get
            .activate()
            .toFuture
            .flatMap(_ => vscode.workspace.openTextDocument(fixtureUri).toFuture)
            .flatMap(document =>
              vscode.languages.setTextDocumentLanguage(document, "scala").toFuture
            )
            .flatMap { scalaDocument =>
              vscode.commands
                .executeCommand[js.Array[vscode.DocumentSymbol]](
                  "vscode.executeDocumentSymbolProvider",
                  scalaDocument.uri
                )
                .toFuture
            }
            .map { documentSymbols =>
              assert(
                documentSymbols != null && !js.isUndefined(documentSymbols),
                "no document symbols for the Scala fixture."
              )

              val allSymbols = flattenSymbols(documentSymbols)
              val allNames = allSymbols.map(_.name)
              val expectedNames = Set("Main", "greeting", "main", "obj1", "run")
              val expectedKinds: Set[SymbolKind] =
                Set(SymbolKind.Method, SymbolKind.Function, SymbolKind.Module, SymbolKind.Object)
              val unexpectedKinds =
                allSymbols.filterNot(symbol => expectedKinds.contains(symbol.kind))

              // Document symbol names: Main:1, cls1:4, greeting:5, main:5, obj1:1, run:1
              consoleLog(s"Document symbol names: ${allNames.toSeq.sorted.mkString(", ")}")

              assert(
                allNames == expectedNames,
                s"Expected symbols $expectedNames but got $allNames"
              )
              assert(
                unexpectedKinds.isEmpty,
                s"Unexpected symbol kinds: ${unexpectedKinds.map(_.kind).mkString(", ")}"
              )
            }

        symbols.toJSPromise
      }

      test("Metals provides MUnit test CodeLens") { () =>
        val codeLensTest =
          thisExtension.get
            .activate()
            .toFuture
            .flatMap(_ => vscode.commands.executeCommand[js.Any]("compile-clean").toFuture)
            .flatMap(_ => vscode.workspace.openTextDocument(testFixtureUri).toFuture)
            .flatMap { document =>
              vscode.commands
                .executeCommand[js.Array[js.Dynamic]](
                  "vscode.executeCodeLensProvider",
                  document.uri
                )
                .toFuture
            }
            .map { codeLenses =>
              assert(
                codeLenses != null && !js.isUndefined(codeLenses),
                "Metals returned no CodeLenses for the MUnit test fixture."
              )

              consoleLog(
                s"Test CodeLenses: ${codeLenses.iterator
                    .map { lens =>
                      val command = lens.selectDynamic("command")
                      if (command == null || js.isUndefined(command)) "<unresolved>"
                      else
                        s"${command.selectDynamic("title")}: ${command.selectDynamic("command")}"
                    }
                    .mkString(", ")}"
              )

              val runTestCommand = codeLenses.iterator
                .map(_.selectDynamic("command"))
                .find { command =>
                  command != null && !js.isUndefined(command) &&
                  command.selectDynamic("command").asInstanceOf[String] ==
                    "metals-run-session-start" &&
                    command.selectDynamic("title").asInstanceOf[String].toLowerCase.contains("test")
                }

              assert(runTestCommand.nonEmpty, "Metals did not provide a test run CodeLens.")
              val arguments = runTestCommand.get
                .selectDynamic("arguments")
                .asInstanceOf[js.Array[js.Dynamic]]
              assert(arguments != null && arguments.length > 0, "Test CodeLens had no arguments.")

              val params = arguments(0)
              val dataKind = params.selectDynamic("dataKind").asInstanceOf[String]
              val targets = params.selectDynamic("targets").asInstanceOf[js.Array[js.Dynamic]]
              assert(
                dataKind != null && dataKind.toLowerCase.contains("test"),
                s"Unexpected test CodeLens data kind: $dataKind"
              )
              assert(
                targets != null && targets.length > 0,
                "Test CodeLens did not identify a build target."
              )
              consoleLog(s"MUnit CodeLens: ${runTestCommand.get.selectDynamic("title")}")
            }

        codeLensTest.toJSPromise
      }

    }

}
