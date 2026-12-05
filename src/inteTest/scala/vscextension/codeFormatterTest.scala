package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.inteTestUtils.*
import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

object codeFormatterTest {
  private val workspaceUri = {
    val workspace = vscode.workspace.workspaceFolders.toOption
      .flatMap(_.headOption)
      .getOrElse(throw new AssertionError("The integration test requires an open workspace."))
    workspace.uri
  }
  private val fixtureUri = vscode.Uri.joinPath(workspaceUri, "src/main/scala/Main.scala")

  def formatterSuite() =
    suite("Metals formatting integration suite") { () =>
      test("Metals is the Scala formatter and formats documents") { () =>
        val formatterTest =
          vscode.extensions
            .getExtension[js.Any](IntegrationTestMain.extensionId)
            .get
            .activate()
            .toFuture
            .flatMap(_ => vscode.workspace.openTextDocument(fixtureUri).toFuture)
            .flatMap { document =>
              val formatterId =
                vscode.workspace
                  .getConfiguration("editor", document)
                  .get[String]("defaultFormatter", "")
              consoleLog(s"Scala default formatter: '$formatterId'")
              assert(
                formatterId == IntegrationTestMain.extensionId,
                s"Expected ${IntegrationTestMain.extensionId} as Scala formatter, got $formatterId."
              )

              vscode.commands
                .executeCommand[js.Array[js.Dynamic]](
                  "vscode.executeFormatDocumentProvider",
                  document.uri,
                  js.Dynamic.literal(tabSize = 2, insertSpaces = true)
                )
                .toFuture
            }
            .map { edits =>
              consoleLog(s"Scala formatter returned ${if (edits == null) "null" else edits.length.toString} edits.")
              assert(
                edits != null && !js.isUndefined(edits),
                "Metals did not return edits from the Scala formatting provider."
              )
              assert(edits.length > 0, "Metals returned no formatting edits for the Scala fixture.")
            }

        formatterTest.toJSPromise
      }
    }
}
