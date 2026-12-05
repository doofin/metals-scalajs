package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import jsUtils.*

object codeFormatter {
  private val defaultScalaFmtConfig = """version = "3.11.5"
runner.dialect = scala3
maxColumn = 100
runner.dialectOverride.allowSignificantIndentation = false
runner.dialectOverride.allowQuietSyntax = true
"""

  def initialize(output: vscode.OutputChannel): Unit =
    vscode.workspace.workspaceFolders.toOption.foreach(
      _.foreach(folder => ensureConfig(folder, output))
    )

  private def ensureConfig(
      folder: vscode.WorkspaceFolder,
      output: vscode.OutputChannel
  ): Unit = {
    val configUri = vscode.Uri.joinPath(folder.uri, ".scalafmt.conf")
    val check = vscode.workspace.fs.stat(configUri).asInstanceOf[js.Promise[js.Any]]
    check
      .`then`[Unit](_ => ())
      .`catch`[Unit] { failure =>
        if (isFileNotFound(failure)) createConfig(configUri, folder, output)
        else {
          reportFailure(folder, failure, output)
          js.Promise.resolve(())
        }
      }
    ()
  }

  private def createConfig(
      configUri: vscode.Uri,
      folder: vscode.WorkspaceFolder,
      output: vscode.OutputChannel
  ): js.Promise[Unit] = {
    val encoder = js.Dynamic.newInstance(js.Dynamic.global.TextEncoder)()
    val content =
      encoder.applyDynamic("encode")(defaultScalaFmtConfig).asInstanceOf[js.typedarray.Uint8Array]
    vscode.workspace.fs
      .writeFile(configUri, content)
      .asInstanceOf[js.Promise[Unit]]
      .`then`[Unit] { _ =>
        output.appendLine(s"Created default Scalafmt configuration in ${folder.uri.fsPath}.")
      }
      .`catch`[Unit] { failure =>
        reportFailure(folder, failure, output)
        ()
      }
  }

  private def isFileNotFound(failure: Any): Boolean = {
    val code = failure.asInstanceOf[js.Dynamic].selectDynamic("code")
    !js.isUndefined(code) && code.asInstanceOf[String] == "FileNotFound"
  }

  private def reportFailure(
      folder: vscode.WorkspaceFolder,
      failure: Any,
      output: vscode.OutputChannel
  ): Unit = {
    val message =
      s"Could not initialize Scalafmt configuration in ${folder.uri.fsPath}: ${failureMessage(failure)}"
    output.appendLine(message)
    vscode.window.showErrorMessage(message)
  }

}
