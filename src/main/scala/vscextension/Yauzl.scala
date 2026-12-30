package vscextension

import scala.scalajs.js
import scala.scalajs.js.annotation.JSImport

/** Yauzl library is used for unzipping files in Node.js environment.
  */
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
