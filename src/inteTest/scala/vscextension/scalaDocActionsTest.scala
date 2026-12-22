package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

import IntegrationTestMain.thisExtension

object scalaDocActionsTest {
  private val actionTitle = scalaDocActions.actionTitle

  def registerSuite(): Unit =
    suite("Scaladoc code actions") { () =>
      test("offers and applies brief Scaladoc for a class and method") { () =>
        thisExtension.get
          .activate()
          .toFuture
          .flatMap(_ =>
            vscode.workspace
              .openTextDocument(
                vscode.Uri.joinPath(
                  vscode.workspace.workspaceFolders.get(0).uri,
                  "src/main/scala/Main.scala"
                )
              )
              .toFuture
          )
          .flatMap(vscode.window.showTextDocument(_).toFuture)
          .flatMap { editor =>
            val document = editor.document
            val originalText = document.getText()
            val assertions = addScaladoc(document, "class cls1")
              .flatMap(_ => addScaladoc(document, "def greeting"))
              .map { _ =>
                val text = document.getText()
                assert(text.contains("/**\n   * \n   */\n  class cls1"))
                assert(text.contains("/**\n   * \n   */\n  def greeting"))
                assert(!text.contains("@param"))
                assert(!text.contains("@return"))
              }
            assertions
              .recoverWith { case failure =>
                restoreDocument(document, originalText).flatMap(_ => Future.failed(failure))
              }
              .flatMap(_ => restoreDocument(document, originalText))
          }
          .toJSPromise
      }
    }

  private def addScaladoc(
      document: vscode.TextDocument,
      declaration: String
  ): scala.concurrent.Future[Unit] = {
    val offset = document.getText().indexOf(declaration)
    assert(offset >= 0, s"Could not find `$declaration` in the fixture")
    val position = document.positionAt(offset)
    vscode.commands
      .executeCommand[js.Array[vscode.CodeAction]](
        "vscode.executeCodeActionProvider",
        document.uri,
        new vscode.Range(position, position)
      )
      .toFuture
      .flatMap { actions =>
        val action = actions.find(_.title == actionTitle)
        assert(action.nonEmpty, s"No `$actionTitle` action for `$declaration`")
        action.get.edit.toOption match {
          case Some(workspaceEdit) =>
            vscode.workspace.applyEdit(workspaceEdit).toFuture.map { applied =>
              assert(applied, s"Failed to apply `$actionTitle` for `$declaration`")
              ()
            }
          case None =>
            scala.concurrent.Future.failed(
              new AssertionError(s"`$actionTitle` did not provide an edit")
            )
        }
      }
  }

  private def restoreDocument(document: vscode.TextDocument, text: String): Future[Unit] = {
    val edit = new vscode.WorkspaceEdit()
    edit.replace(
      document.uri,
      new vscode.Range(new vscode.Position(0, 0), document.positionAt(document.getText().length)),
      text
    )
    vscode.workspace.applyEdit(edit).toFuture.flatMap { applied =>
      assert(applied, "Failed to restore the Scaladoc fixture after the test")
      document.save().toFuture.map(_ => ())
    }
  }
}
