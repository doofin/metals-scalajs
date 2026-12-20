package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

object scalaCommentTest {
  def commentSuite() =
    suite("Scala comment integration suite") { () =>
      test("native line comment command comments Scala code") { () =>
        val commentTest =
          vscode.workspace
            .asInstanceOf[js.Dynamic]
            .applyDynamic("openTextDocument")(
              js.Dynamic.literal(language = "scala", content = "val value = 1")
            )
            .asInstanceOf[js.Promise[vscode.TextDocument]]
            .toFuture
            .flatMap(vscode.window.showTextDocument(_).toFuture)
            .flatMap(_ =>
              vscode.commands.executeCommand[js.Any]("editor.action.commentLine").toFuture
            )
            .map { _ =>
              val text = vscode.window.activeTextEditor.get.document.getText()
              assert(text.trim.startsWith("//"), s"Expected Scala line comment, got: $text")
            }

        commentTest.toJSPromise
      }
    }
}
