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

object metalsImportSuite {
  private val fixtureUri = {
    val workspace = vscode.workspace.workspaceFolders.toOption
      .flatMap(_.headOption)
      .getOrElse(throw new AssertionError("The integration test requires an open workspace."))
    vscode.Uri.joinPath(workspace.uri, "src/main/scala/Main.scala")
  }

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

              val allNames = flattenSymbols(documentSymbols)
              val expectedNames = Set("Main", "greeting", "main", "obj1", "cls1")
              val missingNames = expectedNames -- allNames

              // Document symbol names: Main:1, cls1:4, greeting:5, main:5, obj1:1
              consoleLog(s"Document symbol names: ${allNames.toSeq.sorted.mkString(", ")}")

              assert(
                missingNames.isEmpty,
                s"Expected document symbols to include all fixture symbols; missing: ${missingNames.mkString(", ")}"
              )
            }

        symbols.toJSPromise
      }

    }

  /** the vscode.DocumentSymbol structure is a tree, where each symbol can have child symbols.
    *
    * @param symbols
    * @return
    */
  def flattenSymbols(symbols: js.Array[vscode.DocumentSymbol]): Set[String] = {
    val names = scala.collection.mutable.Set.empty[String]
    def collectNames(symbol: vscode.DocumentSymbol): Unit = {
      val kind = SymbolKind(symbol.kind.asInstanceOf[Double])
      names += s"${symbol.name}"
      if (symbol.children != null && !js.isUndefined(symbol.children)) {
        symbol.children.iterator.foreach(collectNames)
      }
    }
    symbols.iterator.foreach(collectNames)
    names.toSet
  }

}
