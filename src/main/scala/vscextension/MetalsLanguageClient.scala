package vscextension

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import vscextension.metalsEnvironment.MetalsRuntime
import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.pushDisposable

import metalsServer.*

object MetalsLanguageClient {
  private var activeClient: Option[vsLanguageClient.LanguageClient] = None

  def start(
      context: vscode.ExtensionContext,
      output: vscode.OutputChannel,
      serverVersion: String,
      runtime: MetalsRuntime
  ): js.Promise[Unit] = {
    val serverArgs = runtime.requiredVmOptions.toSeq ++ Seq(
      "-Xss4m",
      "-Xms100m",
      "-Dmetals.client=vscode",
      "-classpath",
      runtime.classpath,
      "scala.meta.metals.Main"
    )

    val executable = js.Dynamic
      .literal(
        command = runtime.java,
        args = serverArgs.toJSArray,
        options = js.Dynamic.literal(env = js.Dynamic.global.process.env)
      )
      .asInstanceOf[vsLanguageClient.Executable]

    val serverOptions = vsLanguageClient.ServerOptions(executable, executable)

    val documentSelector = js.Array(
      vsLanguageClient.DocumentFilter("file", "scala"),
      vsLanguageClient.DocumentFilter("file", "java")
    )
    val clientOptions = vsLanguageClient
      .LanguageClientOptions(
        documentSelector = documentSelector,
        outputChannel = output,
        initializationOptions = metalsCodeLens.initializationOptions(
          js.Dynamic.literal(
            completionCommand = "editor.action.triggerSuggest",
            overrideDefFormat = "unicode",
            parameterHintsCommand = "editor.action.triggerParameterHints"
          )
        ),
        middleware = vscextension.metalsLspMiddleware.filterSymbolMiddleware(() => activeClient)
      )

    clientOptions
      .asInstanceOf[js.Dynamic]
      .updateDynamic("synchronize")(
        js.Dynamic.literal(configurationSection = "metals")
      )
    clientOptions
      .asInstanceOf[js.Dynamic]
      .updateDynamic("markdown")(js.Dynamic.literal(isTrusted = true))

    val client =
      new vsLanguageClient.LanguageClient(
        "metals",
        "Metals",
        serverOptions,
        clientOptions
      )
    activeClient = Some(client)
    output.appendLine(s"Launching Metals $serverVersion.")
    client.start().`then`[Unit] { _ =>
      output.appendLine(s"Metals $serverVersion initialized.")

      // register the Metals CodeLens for main and test
      metalsCodeLens.register(context, client, output)
      mStatusBar.register(context, output)

      val importBuildHandler: Any => Any = (_: Any) => {
        output.appendLine("Requesting Metals to import the build.")
        client
          .sendRequest[js.Any](
            "workspace/executeCommand",
            js.Dynamic.literal(command = BuildImportCommand)
          )
          .`then`[js.Any] { _ =>
            output.appendLine("Metals build import request completed.")
            client.sendRequest[js.Any](
              "workspace/executeCommand",
              js.Dynamic.literal(command = BuildConnectCommand)
            )
          }
          .`then`[js.Any] { _ =>
            output.appendLine("Metals build connection request completed.")
            client.sendRequest[js.Any](
              "workspace/executeCommand",
              js.Dynamic.literal(command = ListBuildTargetsCommand)
            )
          }
          .`then`[js.Any] { targets =>
            output.appendLine("Metals build import completed.")
            targets
          }
      }
      val importBuild =
        vscode.commands.registerCommand("metalsMvp.importBuild", importBuildHandler)
      context.pushDisposable(importBuild.asInstanceOf[vscode.Disposable])
      ()
    }
  }

  def stop(): js.Promise[Unit] = {
    val client = activeClient
    activeClient = None
    client.fold(js.Promise.resolve(()))(_.stop())
  }
}
