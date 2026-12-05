package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*

object MetalsClient {
  def start(context: vscode.ExtensionContext): js.Promise[Unit] = {
    val output = vscode.window.createOutputChannel("Metals")
    context.pushDisposable(output.asInstanceOf[vscode.Disposable])
    output.appendLine("Starting Metals Scala.js MVP.")
    codeFormatter.initialize(output)

    val configuration = vscode.workspace.getConfiguration("metals")
    val serverVersion =
      getVsConfigStr(configuration, "serverVersion", MetalsParse.DefaultServerVersion)
    val javaVersionValue =
      getVsConfigStr(configuration, "javaVersion", MetalsParse.DefaultJavaVersion.toString)

    val startup =
      (
        MetalsParse.requiredJavaVersion(javaVersionValue),
        MetalsParse.metalsCoordinate(serverVersion)
      ) match {
        case (Right(requiredJavaVersion), Right(coordinate)) =>
          chain(
            MetalsRuntimeResolver.resolve(
              getVsConfigStr(configuration, "metalsJavaHome", ""),
              requiredJavaVersion,
              coordinate,
              output
            )
          ) { runtime =>
            MetalsLanguageClient.start(context, output, serverVersion, runtime)
          }
        case (Left(message), _) =>
          rejected[Unit](error(message))
        case (_, Left(message)) =>
          rejected[Unit](error(message))
      }

    startup.`catch`[Unit] { (failure: Any) =>
      val message = failureMessage(failure)
      output.appendLine(s"Metals startup failed: $message")
      output.show()
      vscode.window.showErrorMessage(s"Metals could not start: $message")
      MetalsLanguageClient.stop().`then`[Unit] { _ =>
        rejected[Unit](failure.asInstanceOf[js.Any])
      }
    }
  }

  def stop(): js.Promise[Unit] = MetalsLanguageClient.stop()

  /** Reads a string value from the given configuration, returning the default value if the key is
    * not present.
    *
    * @param configuration
    * @param key
    * @param defaultValue
    * @return
    */
  private def getVsConfigStr(
      configuration: vscode.WorkspaceConfiguration,
      key: String,
      defaultValue: String
  ): String = configuration.get[String](key, defaultValue)
}
