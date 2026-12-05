package vscextension

import scala.scalajs.js
import scala.scalajs.js.annotation.JSImport

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*

@js.native
@JSImport("vscode", "debug")
private object VSCodeDebug extends js.Object {
  def startDebugging(folder: js.UndefOr[js.Any], configuration: js.Any): js.Promise[Boolean] =
    js.native
}

object MetalsCodeLens {

  private val RunSessionCommand = "metals-run-session-start"
  private val DebugSessionCommand = "metals-debug-session-start"
  private val CompileTargetCommand = "compile-target"
  private val DebugAdapterStartCommand = "debug-adapter-start"

  def initializationOptions(compilerOptions: js.Dynamic): js.Dynamic =
    js.Dynamic.literal(
      compilerOptions = compilerOptions,
      debuggingProvider = true,
      runProvider = true,
      testExplorerProvider = false
    )

  def register(
      context: vscode.ExtensionContext,
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel
  ): Unit = {
    val runCodeLensHandler: Any => Any =
      params => startCodeLensSession(client, output, params.asInstanceOf[js.Any], noDebug = true)
    val debugCodeLensHandler: Any => Any =
      params => startCodeLensSession(client, output, params.asInstanceOf[js.Any], noDebug = false)
    val runCodeLens = vscode.commands.registerCommand(RunSessionCommand, runCodeLensHandler)
    val debugCodeLens = vscode.commands.registerCommand(DebugSessionCommand, debugCodeLensHandler)
    context.pushDisposable(runCodeLens.asInstanceOf[vscode.Disposable])
    context.pushDisposable(debugCodeLens.asInstanceOf[vscode.Disposable])
  }

  private def startCodeLensSession(
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel,
      params: js.Any,
      noDebug: Boolean
  ): js.Promise[Unit] = {
    val codeLensParams = js.Dynamic.global.Object
      .applyDynamic("assign")(js.Dynamic.literal(), params)
      .asInstanceOf[js.Dynamic]
    codeLensParams.updateDynamic("noDebug")(noDebug)

    def startDebugAdapter(): js.Promise[js.Dynamic] =
      client.sendRequest[js.Dynamic](
        "workspace/executeCommand",
        js.Dynamic.literal(
          command = DebugAdapterStartCommand,
          arguments = js.Array(codeLensParams.asInstanceOf[js.Any])
        )
      )

    val session =
      if (!noDebug) startDebugAdapter()
      else {
        val targets =
          codeLensParams.selectDynamic("targets").asInstanceOf[js.Array[js.Dynamic]]
        if (targets == null || js.isUndefined(targets) || targets.length == 0) {
          rejected[js.Dynamic](error("Metals test CodeLens did not include a build target."))
        } else {
          client
            .sendRequest[js.Dynamic](
              "workspace/executeCommand",
              js.Dynamic.literal(
                command = CompileTargetCommand,
                arguments = js.Array(targets(0).asInstanceOf[js.Any])
              )
            )
            .`then`[js.Dynamic] { result =>
              val statusCode = result.selectDynamic("statusCode").asInstanceOf[Double].toInt
              if (statusCode == 1) startDebugAdapter()
              else {
                val message =
                  if (statusCode == 2) "Cannot run test CodeLens because compilation failed."
                  else if (statusCode == 3)
                    "Cannot run test CodeLens because compilation was cancelled."
                  else s"Cannot run test CodeLens: unexpected compile status $statusCode."
                output.appendLine(message)
                vscode.window.showErrorMessage(message)
                rejected[js.Dynamic](error(message))
              }
            }
        }
      }

    session.`then`[Unit] { debugSession =>
      if (debugSession == null || js.isUndefined(debugSession)) {
        rejected[Unit](error("Metals did not return a debug session for the CodeLens."))
      } else {
        val uri = vscode.Uri.parse(debugSession.selectDynamic("uri").asInstanceOf[String])
        val authority = uri.authority.split(":")
        val port = authority.lastOption.flatMap(_.toIntOption)
        port match {
          case Some(debugPort) =>
            val configuration = js.Dynamic.literal(
              `type` = "scala",
              name = debugSession.selectDynamic("name").asInstanceOf[String],
              noDebug = noDebug,
              request = "launch",
              debugServer = debugPort
            )
            // vscode.debug.startDebugging(js.undefined, configuration)
            VSCodeDebug
              .startDebugging(js.undefined, configuration)
              .`then`[Unit] { didStart =>
                if (didStart) {
                  output.appendLine(
                    s"${if (noDebug) "Running" else "Debugging"} test CodeLens."
                  )
                  ()
                } else {
                  rejected[Unit](error("VS Code did not start the Metals test session."))
                }
              }
          case None =>
            rejected[Unit](error(s"Metals returned an invalid debug server URI: ${uri.toString}"))
        }
      }
    }
  }
}
