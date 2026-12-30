package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*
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
      test("multiple build targets are listed together") { () =>
        val message = projectInfo.formatTargets(
          Seq(("app", "JVM"), ("appJS", "JS"), ("appNative", "NATIVE"))
        )
        assert(
          message ==
            "Scala Projects:\n- app | Platform: JVM\n- appJS | Platform: JS\n- appNative | Platform: NATIVE",
          s"Unexpected project list: $message"
        )
        js.Promise.resolve(())
      }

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
              val output = vscode.window.createOutputChannel("Status bar integration test")
              vscode.commands
                .getCommands()
                .toFuture
                .flatMap { commands =>
                  projectInfo.currentProjectInfo(output, "1.6.9").map { message =>
                    assert(commands.contains(metalsCmds.ShowProjectInfoCommand))
                    assert(
                      message.contains("Scala Projects: metals-mvp"),
                      s"Unexpected project info message: $message"
                    )
                    assert(
                      message.contains("Platform: JVM"),
                      s"Unexpected platform info message: $message"
                    )
                    assert(
                      message.contains("Metals server version: 1.6.9"),
                      s"Unexpected Metals version in status message: $message"
                    )
                    output.dispose()
                  }
                }
            }

        statusTest.toJSPromise
      }
    }
}
