package vscextension

import scala.scalajs.js
import scala.scalajs.js.annotation.JSExportTopLevel

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.*

object extensionMain {

  /** The main entry for the extension, called when activated first time.
    */
  @JSExportTopLevel("activate") // Exports the function to javascript so that VSCode can load it
  def activate(context: vscode.ExtensionContext): js.Promise[Unit] = {
    // showMessageAndLog("scala.js vscode extension is loaded")

    // register all commands
    commands.registerAllCommands(context)
    browsePackageFiles.register(context)

    scalaDocActions.register(context)

    MetalsClient.start(context)
  }

  @JSExportTopLevel("deactivate")
  def deactivate(): js.Promise[Unit] = MetalsClient.stop()
}
