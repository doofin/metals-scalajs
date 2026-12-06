package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

object workspaceStatusTest {
  private val workspaceUri = {
    val workspace = vscode.workspace.workspaceFolders.toOption
      .flatMap(_.headOption)
      .getOrElse(throw new AssertionError("The integration test requires an open workspace."))
    workspace.uri
  }

  def workspaceStatusSuite() =
    suite("Metals workspace status integration suite") { () =>
      test("mScala status command shows the active sbt project and platform") { () =>
        val statusTest =
          IntegrationTestMain.thisExtension.get
            .activate()
            .toFuture
            .flatMap(_ =>
              vscode.workspace
                .openTextDocument(
                  vscode.Uri.joinPath(workspaceUri, "src/main/scala/Main.scala")
                )
                .toFuture
            )
            .flatMap(vscode.window.showTextDocument(_).toFuture)
            .flatMap { _ =>
              vscode.commands
                .executeCommand[String](projectInfo.ShowProjectInfoCommand)
                .toFuture
            }
            .map { message =>
              assert(
                message.contains("Project: metals-mvp"),
                s"Unexpected project info message: $message"
              )
              assert(
                message.contains("Platform: JVM"),
                s"Unexpected platform info message: $message"
              )
            }

        statusTest.toJSPromise
      }
    }
}
