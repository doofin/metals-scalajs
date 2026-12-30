package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*
import metalsServer.*

/** Metals generates run/test CodeLens items over LSP; this enables that server-side provider.
  */
object metalsCodeLens {

  def genInitOptions(
      compilerOptions: compilerOptions,
      icons: String,
      initializationSettings: js.Dynamic
  ): initializationOptions = {
    val defaults = initializationOptions(
      compilerOptions = compilerOptions,
      debuggingProvider = true,
      icons = icons,
      inputBoxProvider = true,
      quickPickProvider = true,
      runProvider = true,
      testExplorerProvider = false
    )
    js.Dynamic.global.Object
      .applyDynamic("assign")(js.Dynamic.literal(), defaults, initializationSettings)
      .asInstanceOf[initializationOptions]
  }

  /** Registers the client-side command invoked by CodeLens items provided by Metals over LSP.
    */
  def register(
      context: vscode.ExtensionContext,
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel
  ): Unit = {
    val runCodeLensF: Any => Any =
      params => reqCodeLens(client, output, params.asInstanceOf[js.Any], noDebug = true)
    // val debugCodeLensHandler: Any => Any =
    //   params => startCodeLensSession(client, output, params.asInstanceOf[js.Any], noDebug = false)

    val runCodeLens =
      vscode.commands.registerCommand(metalsServer.RunSessionCommand, runCodeLensF)

    context.pushDisposable(runCodeLens)
  }

  /** js copy all properties from params into the new object without mutating params
    */
  def shallowCopy(source: js.Any): js.Dynamic =
    js.Dynamic.global.Object
      .applyDynamic("assign")(js.Dynamic.literal(), source)
      .asInstanceOf[js.Dynamic]

  /** starts a CodeLens session for running or debugging
    */
  def reqCodeLens(
      client: vsLanguageClient.LanguageClient,
      output: vscode.OutputChannel,
      params: js.Any,
      noDebug: Boolean
  ): js.Promise[Unit] = {
    val codeLensParams =
      shallowCopy(params)
    codeLensParams.updateDynamic("noDebug")(noDebug)

    val debugParams = codeLensParams.asInstanceOf[metalsServer.DebugSessionParams]

    /* if noDebug is false, start the debug adapter directly */
    val session =
      if (!noDebug)
        metalsServer.DebugAdapterStartRequest.send(client, debugParams)
      else {
        // else, compile the target first before starting the debug adapter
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
              result.statusCode.toInt match {
                case 1 =>
                  metalsServer.DebugAdapterStartRequest.send(
                    client,
                    debugParams
                  )
                case x =>
                  val message = s"test CodeLens: err status $x."
                  output.appendLine(message)
                  vscode.window.showErrorMessage(message)
                  rejected[metalsServer.DebugSession](error(message))
              }

            }
        }
      }

    session.`then`[Unit] { debugSession =>
      if (debugSession == null || js.isUndefined(debugSession)) {
        rejected[Unit](error("no debug session from server."))
      } else {
        // successfully get a debug session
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
