package vscextension

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.concurrent.ExecutionContext.Implicits.global

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import projectInfo.*
import vscode.MessageOptions

object mStatusBar {
  def register(context: vscode.ExtensionContext, output: vscode.OutputChannel): Unit = {
    val item = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Right, 100)
    item.text = "mScala"
    item.tooltip = "Show the current sbt project and platform"
    item.command = ShowProjectInfoCommand
    item.show()

    val command = vscode.commands.registerCommand(
      ShowProjectInfoCommand,
      { _ =>
        currentProjectInfo(output).map { message =>
          if (message != "Project selection cancelled.") {

            val options = MessageOptions()
            options.detail = message
            // options.modal = true
            vscode.window.showInformationMessage("Scala project information", options, "Close")
          }
          message
        }.toJSPromise
      }
    )

    context.pushDisposables(item.asInstanceOf[vscode.Disposable], command)
  }
}
