package vscextension
import scala.scalajs.js

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode
import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.inteTestUtils.*
import com.ecofunctor.vsc.inteTestUtils.MochaTest.*
import IntegrationTestMain.thisExtension
import metalsServer.*

object codeLensTest {
  private val workspaceUri = {
    val workspace = vscode.workspace.workspaceFolders.toOption
      .flatMap(_.headOption)
      .getOrElse(throw new AssertionError("The integration test requires an open workspace."))
    workspace.uri
  }
  private val fixtureUri = vscode.Uri.joinPath(workspaceUri, "src/main/scala/Main.scala")
  private val testFixtureUri = vscode.Uri.joinPath(workspaceUri, "src/test/scala/test1.scala")

  def lensSuite1() =
    suite("Metals CodeLens integration suite") { () =>
      test("Metals provides MUnit test CodeLens") { () =>
        val codeLensTest =
          thisExtension.get
            .activate()
            .toFuture
            .flatMap(_ => vscode.commands.getCommands().toFuture)
            .flatMap { registeredCommands =>
              assert(
                registeredCommands.contains(metalsCmds.RecompileWorkspaceCommand),
                "The Recompile workspace command was not registered."
              )
              assert(
                registeredCommands.contains(metalsCmds.ResetWorkspaceCommand),
                "The Clear caches and reimport project command was not registered."
              )
              vscode.commands
                .executeCommand[js.Any](metalsCmds.RecompileWorkspaceCommand)
                .toFuture
            }
            .flatMap(_ => vscode.workspace.openTextDocument(testFixtureUri).toFuture)
            .flatMap { document =>
              vscode.commands
                .executeCommand[js.Array[js.Dynamic]](
                  "vscode.executeCodeLensProvider",
                  document.uri
                )
                .toFuture
            }
            .flatMap { codeLenses =>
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
                  command.selectDynamic("command").asInstanceOf[String] == RunSessionCommand &&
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
              val command = runTestCommand.get
              vscode.commands
                .executeCommand[js.Any](
                  command.selectDynamic("command").asInstanceOf[String],
                  params
                )
                .toFuture
                .map { _ =>
                  consoleLog(s"MUnit CodeLens executed: ${command.selectDynamic("title")}")
                }
            }

        codeLensTest.toJSPromise
      }

    }

}
