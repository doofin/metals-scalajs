package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*
import projectInfo.*
import jsUtils.*

object mStatusBar {
  def register(context: vscode.ExtensionContext, output: vscode.OutputChannel): Unit = {
    val item = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Right, 100)
    item.text = "mScala"
    item.tooltip = "Show the current sbt project and platform"
    item.command = ShowProjectInfoCommand
    item.show()
    context.pushDisposable(item.asInstanceOf[vscode.Disposable])

    // register the command to show project info
    val command = vscode.commands.registerCommand(
      ShowProjectInfoCommand,
      { _ =>
        // panel.reveal()
        currentProjectInfo(output).toJSPromise
      }
    )

    context.pushDisposable(command.asInstanceOf[vscode.Disposable])
  }
}
