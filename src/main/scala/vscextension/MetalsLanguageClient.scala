package vscextension

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import vscextension.metalsEnv.MetalsRuntime
import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.pushDisposable

import metalsServer.*

object MetalsLanguageClient {
  private var activeClient: Option[vsLanguageClient.LanguageClient] = None

  @js.native
  private trait MetalsInputBoxParams extends js.Object {
    val value: js.UndefOr[String] = js.native
    val prompt: js.UndefOr[String] = js.native
    val placeholder: js.UndefOr[String] = js.native
    val password: js.UndefOr[Boolean] = js.native
    val ignoreFocusOut: js.UndefOr[Boolean] = js.native
  }

  private def handleInputBox(options: MetalsInputBoxParams) = {
    val inputBox = vscode.window.createInputBox()
    inputBox.value = options.value.getOrElse("")
    inputBox.prompt = options.prompt
    inputBox.placeholder = options.placeholder
    inputBox.ignoreFocusOut = options.ignoreFocusOut.getOrElse(false)

    // create a promise that resolves when the input box is completed
    new js.Promise[js.Any]((resolve, _) => {
      var completed = false
      def complete(result: js.Any): Unit =
        if (!completed) {
          completed = true
          inputBox.dispose()
          resolve(result)
        }

      inputBox.onDidAccept { _ =>
        val inputValue = inputBox.value
        complete(
          if (inputValue.trim.nonEmpty)
            js.Dynamic.literal(value = inputValue)
          else
            js.Dynamic.literal(cancelled = true)
        )
      }
      inputBox.onDidHide { _ =>
        complete(js.Dynamic.literal(cancelled = true))
      }
      inputBox.show()
    })
  }

  @js.native
  private trait MetalsQuickPickItem extends vscode.QuickPickItem {
    val id: String = js.native
  }

  @js.native
  private trait MetalsQuickPickParams extends js.Object {
    val items: js.Array[MetalsQuickPickItem] = js.native
    val matchOnDescription: js.UndefOr[Boolean] = js.native
    val matchOnDetail: js.UndefOr[Boolean] = js.native
    val placeHolder: js.UndefOr[String] = js.native
    val ignoreFocusOut: js.UndefOr[Boolean] = js.native
  }

  private def handleQuickPick(options: MetalsQuickPickParams): js.Promise[js.Any] = {
    val quickPick = vscode.window.createQuickPick[MetalsQuickPickItem]()
    quickPick.items = options.items
    quickPick.placeholder = options.placeHolder
    quickPick.matchOnDescription = options.matchOnDescription.getOrElse(false)
    quickPick.matchOnDetail = options.matchOnDetail.getOrElse(false)
    quickPick.ignoreFocusOut = options.ignoreFocusOut.getOrElse(false)

    new js.Promise[js.Any]((resolve, _) => {
      var completed = false
      def complete(result: js.Any): Unit =
        if (!completed) {
          completed = true
          quickPick.dispose()
          resolve(result)
        }

      quickPick.onDidAccept { _ =>
        val selected = quickPick.selectedItems
        if (selected.length > 0)
          complete(js.Dynamic.literal(itemId = selected(0).id))
        else
          complete(js.Dynamic.literal(cancelled = true))
      }
      quickPick.onDidHide { _ =>
        complete(js.Dynamic.literal(cancelled = true))
      }
      quickPick.show()
    })
  }

  def start(
      context: vscode.ExtensionContext,
      output: vscode.OutputChannel,
      serverVersion: String,
      runtime: MetalsRuntime,
      serverProperties: Seq[String],
      icons: String,
      initializationSettings: js.Dynamic
  ): js.Promise[Unit] = {
    val serverArgs = runtime.requiredVmOptions.toSeq ++ Seq(
      "-Xss4m",
      "-Xms100m",
      "-Dmetals.client=vscode"
    ) ++ serverProperties ++ Seq(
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
        initializationOptions = metalsCodeLens.genInitOptions(
          metalsServer.compilerOptions(
            completionCommand = "editor.action.triggerSuggest",
            overrideDefFormat = "unicode",
            parameterHintsCommand = "editor.action.triggerParameterHints"
          ),
          icons,
          initializationSettings
        ),
        middleware = metalsLspMiddleware.mMiddleware(() => activeClient)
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

      context.pushDisposable(
        client.onRequest(
          metalsServer.MetalsInputBoxRequest,
          params => handleInputBox(params.asInstanceOf[MetalsInputBoxParams])
        )
      )

      val quickPickHandler: js.Function1[js.Any, js.Any] = params => {
        handleQuickPick(params.asInstanceOf[MetalsQuickPickParams])
      }
      context.pushDisposable(
        client.onRequest(metalsServer.MetalsQuickPickRequest, quickPickHandler)
      )

      // register the Metals CodeLens for main and test
      metalsCodeLens.register(context, client, output)
      mStatusBar.register(
        context,
        output,
        serverVersion.split(":").lastOption.getOrElse(serverVersion)
      )

      val importBuildHandler: Any => Any = (_: Any) => {
        output.appendLine("Requesting Metals to import the build.")
        BuildImportRequest
          .send(client)
          .`then`[js.Any] { _ =>
            output.appendLine("Metals build import request completed.")
            BuildConnectRequest.send(client)
          }
          .`then`[js.Array[String]] { _ =>
            output.appendLine("Metals build connection request completed.")
            ListBuildTargetsRequest.send(client)
          }
          .`then`[js.Array[String]] { targets =>
            output.appendLine("Metals build import completed.")
            targets
          }
      }
      val importBuild =
        vscode.commands.registerCommand(metalsCmds.ImportBuild, importBuildHandler)
      context.pushDisposable(importBuild)

      val recompileWorkspace =
        vscode.commands.registerCommand(
          metalsCmds.RecompileWorkspaceCommand,
          (_: Any) => CompileCleanRequest.send(client)
        )
      context.pushDisposable(recompileWorkspace)

      val resetWorkspace =
        vscode.commands.registerCommand(
          metalsCmds.ResetWorkspaceCommand,
          (_: Any) => ResetWorkspaceRequest.send(client)
        )
      context.pushDisposable(resetWorkspace)

      val newScalaFileHandler: Any => Any = directory =>
        metalsServer.NewScalaFileRequest.send(
          client,
          if (directory == null || js.isUndefined(directory.asInstanceOf[js.Any])) None
          else Some(directory.asInstanceOf[vscode.Uri].toString)
        )
      val newScalaFile =
        vscode.commands.registerCommand(metalsServer.CreateNewScalaFileCommand, newScalaFileHandler)
      context.pushDisposable(newScalaFile)
      ()
    }
  }

  def stop(): js.Promise[Unit] = {
    val client = activeClient
    activeClient = None
    client.fold(js.Promise.resolve(()))(_.stop())
  }
}
