package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*
import metalsServer.*

object metalsCodeLens {

  def initializationOptions(compilerOptions: js.Dynamic): js.Dynamic =
    js.Dynamic.literal(
      compilerOptions = compilerOptions,
      debuggingProvider = true,
      runProvider = true,
      testExplorerProvider = false
    )

  /** registers the CodeLens for main and test
    */
  def register(
      context: vscode.ExtensionContext,
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel
  ): Unit = {
    val runCodeLensHandler: Any => Any =
      params => startCodeLensSession(client, output, params.asInstanceOf[js.Any], noDebug = true)
    // val debugCodeLensHandler: Any => Any =
    //   params => startCodeLensSession(client, output, params.asInstanceOf[js.Any], noDebug = false)

    val runCodeLens =
      vscode.commands.registerCommand(metalsServer.RunSessionCommand, runCodeLensHandler)
    // val debugCodeLens = vscode.commands.registerCommand(DebugSessionCommand, debugCodeLensHandler)

    context.pushDisposable(runCodeLens.asInstanceOf[vscode.Disposable])
    // context.pushDisposable(debugCodeLens.asInstanceOf[vscode.Disposable])
  }

  /** calls JavaScript's Object.assign({}, params) to copy all properties from params into the new
    * object without mutating params
    */
  def shallowCopy(source: js.Any): js.Dynamic =
    js.Dynamic.global.Object
      .applyDynamic("assign")(js.Dynamic.literal(), source)
      .asInstanceOf[js.Dynamic]

  /** starts a CodeLens session for running or debugging
    */
  def startCodeLensSession(
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel,
      params: js.Any,
      noDebug: Boolean
  ): js.Promise[Unit] = {
    val codeLensParams =
      shallowCopy(params)
    codeLensParams.updateDynamic("noDebug")(noDebug)

    val debugParams = codeLensParams.asInstanceOf[metalsServer.DebugSessionParams]
    def startDebugAdapter(): js.Promise[metalsServer.DebugSession] =
      metalsServer.DebugAdapterStartRequest.send(client, debugParams)

    val session =
      if (!noDebug)
        startDebugAdapter()
      else {
        val targets =
          debugParams.targets
        val hasNoTargets = targets == null || js.isUndefined(targets) || targets.length == 0

        if (hasNoTargets) {
          rejected[metalsServer.DebugSession](
            error("Metals test CodeLens did not include a build target.")
          )
        } else {
          metalsServer.CompileTargetRequest
            .send(client, targets(0))
            .`then`[metalsServer.DebugSession] { result =>
              val statusCode = result.statusCode.toInt
              if (statusCode == 1) startDebugAdapter()
              else {
                val message =
                  if (statusCode == 2) "Cannot run test CodeLens because compilation failed."
                  else if (statusCode == 3)
                    "Cannot run test CodeLens because compilation was cancelled."
                  else s"Cannot run test CodeLens: unexpected compile status $statusCode."
                output.appendLine(message)
                vscode.window.showErrorMessage(message)
                rejected[metalsServer.DebugSession](error(message))
              }
            }
        }
      }

    session.`then`[Unit] { debugSession =>
      if (debugSession == null || js.isUndefined(debugSession)) {
        rejected[Unit](error("Metals did not return a debug session for the CodeLens."))
      } else {
        val uri = vscode.Uri.parse(debugSession.uri)
        val authority = uri.authority.split(":")
        val port = authority.lastOption.flatMap(_.toIntOption)
        port match {
          case Some(debugPort) =>
            val configuration = js.Dynamic.literal(
              `type` = "scala",
              name = debugSession.name,
              noDebug = noDebug,
              request = "launch",
              debugServer = debugPort
            )
            val started = vscode.debug
              .startDebugging((), configuration.asInstanceOf[vscode.DebugConfiguration])
              .asInstanceOf[js.Promise[Boolean]]
            started.`then`[Unit] { didStart =>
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
