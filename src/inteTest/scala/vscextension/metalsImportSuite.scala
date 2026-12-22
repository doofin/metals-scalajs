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
              val expectedNames = Set("Main", "cls1", "greeting", "main", "obj1", "run")
              val expectedKinds: Set[SymbolKind] =
                Set(
                  SymbolKind.Method,
                  SymbolKind.Function,
                  SymbolKind.Module,
                  SymbolKind.Object,
                  SymbolKind.Class
                )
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

      test("Metals returns syntax-highlightable hover content for a selection") { () =>
        val hover =
          thisExtension.get
            .activate()
            .toFuture
            .flatMap(_ => vscode.workspace.openTextDocument(fixtureUri).toFuture)
            .flatMap(vscode.window.showTextDocument(_).toFuture)
            .flatMap { editor =>
              val text = editor.document.getText()
              val offset = text.lastIndexOf("greeting")
              assert(offset >= 0, "Could not find the greeting reference in the fixture")
              val start = editor.document.positionAt(offset)
              val end = editor.document.positionAt(offset + "greeting".length)
              editor.selection = new vscode.Selection(start, end)
              vscode.commands
                .executeCommand[js.Array[js.Dynamic]](
                  "vscode.executeHoverProvider",
                  editor.document.uri,
                  start
                )
                .toFuture
            }
            .map { hovers =>
              assert(hovers != null && hovers.length > 0, "Metals returned no hover content")
              val contents = hovers(0).selectDynamic("contents")
              val firstContent =
                contents.asInstanceOf[js.Array[js.Dynamic]](0)
              val markdown = firstContent.selectDynamic("value").asInstanceOf[String]
              assert(
                markdown.contains("```scala"),
                s"Expected a Scala-fenced code block in hover content, got $markdown"
              )
            }

        hover.toJSPromise
      }
    }

}
