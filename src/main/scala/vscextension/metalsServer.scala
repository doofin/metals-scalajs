package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vsLanguageClient

object metalsServer {
  // Commands supported by the Metals server, not VS Code commands
  val RunSessionCommand = "metals-run-session-start"
  val DebugSessionCommand = "metals-debug-session-start"
  val CompileTargetCommand = "compile-target"
  val DebugAdapterStartCommand = "debug-adapter-start"
  val BuildImportCommand = "build-import"
  val BuildConnectCommand = "build-connect"
  val ListBuildTargetsCommand = "list-build-targets"
  val CompileCleanCommand = "compile-clean"
  val ResetWorkspaceCommand = "reset-workspace"
  val NewScalaFileCommand = "new-scala-file"
  val CreateNewScalaFileCommand = "metalsScala.newScalaFile"
  val MetalsInputBoxRequest = "metals/inputBox"
  val MetalsQuickPickRequest = "metals/quickPick"

  // below types should match the server side InitializationOptions.scala

  @js.native
  trait initializationOptions extends js.Object {
    val compilerOptions: compilerOptions = js.native
    val debuggingProvider: Boolean = js.native
    val icons: String = js.native
    val inputBoxProvider: Boolean = js.native
    val quickPickProvider: Boolean = js.native
    val runProvider: Boolean = js.native
    val testExplorerProvider: Boolean = js.native
  }

  /** metals initialization options
    *
    * @param compilerOptions
    *   the compiler options for Metals
    * @param debuggingProvider
    *   enables server-side code lens provider
    * @param runProvider
    *   whether run is enabled
    * @param testExplorerProvider
    *   Test Explorer is separate from the run/test CodeLens provider.
    */
  object initializationOptions {
    def apply(
        compilerOptions: compilerOptions,
        debuggingProvider: Boolean,
        icons: String,
        inputBoxProvider: Boolean,
        quickPickProvider: Boolean,
        runProvider: Boolean,
        testExplorerProvider: Boolean
    ): initializationOptions =
      js.Dynamic
        .literal(
          compilerOptions = compilerOptions,
          debuggingProvider = debuggingProvider,
          icons = icons,
          inputBoxProvider = inputBoxProvider,
          quickPickProvider = quickPickProvider,
          runProvider = runProvider,
          testExplorerProvider = testExplorerProvider
        )
        .asInstanceOf[initializationOptions]
  }

  @js.native
  trait compilerOptions extends js.Object {
    val completionCommand: String = js.native
    val overrideDefFormat: String = js.native
    val parameterHintsCommand: String = js.native
  }

  object compilerOptions {
    def apply(
        completionCommand: String,
        overrideDefFormat: String,
        parameterHintsCommand: String
    ): compilerOptions =
      js.Dynamic
        .literal(
          completionCommand = completionCommand,
          overrideDefFormat = overrideDefFormat,
          parameterHintsCommand = parameterHintsCommand
        )
        .asInstanceOf[compilerOptions]
  }

  final case class HoverParams(
      textDocument: TextDocumentIdentifier,
      position: Position,
      range: js.Any
  )

  @js.native
  trait TextDocumentIdentifier extends js.Object {
    val uri: String = js.native
  }

  @js.native
  trait Position extends js.Object {
    val line: Int = js.native
    val character: Int = js.native
  }

  @js.native
  trait HoverResponse extends js.Object {
    val contents: js.Any = js.native
    val range: js.Any = js.native
  }

  @js.native
  trait BuildTargetIdentifier extends js.Object {
    val uri: String = js.native
  }

  @js.native
  trait DebugSessionParams extends js.Object {
    val dataKind: String = js.native
    val data: js.Any = js.native
    val targets: js.Array[BuildTargetIdentifier] = js.native
    val noDebug: Boolean = js.native
  }

  @js.native
  trait CompileTargetResult extends js.Object {
    val statusCode: Double = js.native
  }

  @js.native
  trait DebugSession extends js.Object {
    val uri: String = js.native
    val name: String = js.native
  }

  final case class TypedRequest[Params, Result](
      method: String,
      encodeParams: Params => js.Any
  ) {
    def send(client: vsLanguageClient.LanguageClient, params: Params): js.Promise[Result] =
      client.sendRequest[Result](method, encodeParams(params))

    def send(
        client: vsLanguageClient.LanguageClient,
        params: Params,
        token: vscode.CancellationToken
    ): js.Promise[Result] =
      client.sendRequest[Result](method, encodeParams(params), token)
  }

  final case class CommandRequest[Argument, Result](
      command: String,
      encodeArgument: Argument => js.Any
  ) {
    def send(client: vsLanguageClient.LanguageClient, argument: Argument): js.Promise[Result] =
      client.sendRequest[Result](
        "workspace/executeCommand",
        js.Dynamic.literal(
          command = command,
          arguments = js.Array(encodeArgument(argument))
        )
      )
  }

  final case class CommandRequest0[Result](command: String) {
    def send(client: vsLanguageClient.LanguageClient): js.Promise[Result] =
      client.sendRequest[Result](
        "workspace/executeCommand",
        js.Dynamic.literal(command = command)
      )
  }

  val HoverRequest = TypedRequest[HoverParams, HoverResponse](
    "textDocument/hover",
    params =>
      js.Dynamic.literal(
        textDocument = params.textDocument,
        position = params.position,
        range = params.range
      )
  )

  val CompileTargetRequest =
    CommandRequest[BuildTargetIdentifier, CompileTargetResult](
      CompileTargetCommand,
      _.asInstanceOf[js.Any]
    )

  val DebugAdapterStartRequest =
    CommandRequest[DebugSessionParams, DebugSession](
      DebugAdapterStartCommand,
      _.asInstanceOf[js.Any]
    )

  val BuildImportRequest = CommandRequest0[js.Any](BuildImportCommand)
  val BuildConnectRequest = CommandRequest0[js.Any](BuildConnectCommand)
  val ListBuildTargetsRequest = CommandRequest0[js.Array[String]](ListBuildTargetsCommand)
  val CompileCleanRequest = CommandRequest0[js.Any](CompileCleanCommand)
  val ResetWorkspaceRequest = CommandRequest0[js.Any](ResetWorkspaceCommand)
  val NewScalaFileRequest =
    CommandRequest[Option[String], js.Any](
      NewScalaFileCommand,
      _.fold(js.undefined.asInstanceOf[js.Any])(_.asInstanceOf[js.Any])
    )
}
