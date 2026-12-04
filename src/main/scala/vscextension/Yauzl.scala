package vscextension

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.annotation.JSImport
import typings.vscode.mod as vscode
import typings.node.childProcessMod as childProcess
import typings.node.pathMod
import scala.scalajs.js.Promise
import jsUtils.*

@js.native
@JSImport("yauzl", JSImport.Namespace)
private object Yauzl extends js.Object {
  val open: js.Function3[
    String,
    js.Any,
    js.Function2[js.Any, js.Any, Unit],
    Unit
  ] = js.native
}
