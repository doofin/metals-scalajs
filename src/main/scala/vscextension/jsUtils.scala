package vscextension

import scala.scalajs.js

/** Utility functions for working with JavaScript promises and errors in Metals MVP.
  */
object jsUtils {
  def error(message: String): js.Any =
    js.Dynamic.newInstance(js.Dynamic.global.Error)(message)

  def rejected[A](reason: js.Any): js.Promise[A] =
    new js.Promise[A]((_, reject) => reject(reason))

  def hasError(value: js.Any): Boolean =
    value != null && !js.isUndefined(value)

  def failureMessage(failure: Any): String = {
    val message = failure.asInstanceOf[js.Dynamic].selectDynamic("message")
    if (js.isUndefined(message) || message == null) failure.toString
    else message.asInstanceOf[String]
  }
}
