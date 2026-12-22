package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

import IntegrationTestMain.thisExtension

object scalaCommentTest {
  def commentSuite() =
    suite("Scala comment integration suite") { () =>
      test("Scala editors expose the native line comment command") { () =>
        val workspace = vscode.workspace.workspaceFolders.get(0).uri
        val fixture = vscode.Uri.joinPath(workspace, "src/test/scala/test1.scala")
        thisExtension.get
          .activate()
          .toFuture
          .flatMap(_ => vscode.workspace.openTextDocument(fixture).toFuture)
          .flatMap { document =>
            vscode.commands.getCommands().toFuture.map { available =>
              assert(document.languageId == "scala")
              assert(
                available.contains("editor.action.commentLine"),
                "VS Code does not expose the native line-comment command"
              )
            }
          }
          .toJSPromise
      }
    }
}
