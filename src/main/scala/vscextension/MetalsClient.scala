package vscextension

import scala.scalajs.js

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*
import scala.scalajs.js.Promise

/** Provides utilities for starting and stopping the Metals language server client, including
  * resolving the runtime environment and handling configuration.
  */
object MetalsClient {
  case class metalsConfig(
      metalsJavaHomePath: String,
      javaVersion: Int,
      serverVersion: String,
      serverProperties: Seq[String],
      icons: String,
      initializationSettings: js.Dynamic
  )

  def vsConfig2metals(cfg: vscode.WorkspaceConfiguration) = {
    val metalsJavaHomePath = getCfg(cfg, "metalsJavaHome", "")
    val serverVersion =
      getCfg(cfg, "serverVersion", MetalsParse.DefaultServerVersion)
    val javaVersionValue =
      getCfg(cfg, "javaVersion", MetalsParse.DefaultJavaVersion.toString)
    val serverPropertiesValue =
      cfg.get[js.Array[String]]("serverProperties", js.Array[String]()).toSeq
    val iconsValue = getCfg(cfg, "icons", "vscode")
    val initializationSettings =
      cfg.get[js.Dynamic]("initializationSettings", js.Dynamic.literal())
    (
      MetalsParse.requiredJavaVersion(javaVersionValue),
      MetalsParse.metalsCoordinate(serverVersion),
      MetalsParse.serverProperties(serverPropertiesValue),
      MetalsParse.icons(iconsValue)
    ) match {
      case (
            Right(javaVersionP),
            Right(serverVersionP),
            Right(serverProperties),
            Right(icons)
          ) =>
        metalsConfig(
          metalsJavaHomePath,
          javaVersionP,
          serverVersionP,
          serverProperties,
          icons,
          initializationSettings
        )
      case x =>
        throw new Exception(s"Failed to parse Metals configuration: $x")
    }
  }

  def start(context: vscode.ExtensionContext): js.Promise[Unit] = {
    val output = vscode.window.createOutputChannel("Metals")
    context.pushDisposable(output.asInstanceOf[vscode.Disposable])
    output.appendLine("Starting Metals Scala.js .")
    codeFormatter.initialize(output)

    val cfg = vscode.workspace.getConfiguration("metals")

    val parsedCfg = vsConfig2metals(cfg)

    val metalsRuntime = metalsEnv.resolveMetalsRuntime(
      parsedCfg.metalsJavaHomePath,
      parsedCfg.javaVersion,
      parsedCfg.serverVersion,
      output
    )

    val langClientP: Promise[Unit] =
      metalsRuntime.`then` { runtime =>
        MetalsLanguageClient.start(
          context,
          output,
          parsedCfg.serverVersion,
          runtime,
          parsedCfg.serverProperties,
          parsedCfg.icons,
          parsedCfg.initializationSettings
        )
      }

    langClientP.`catch`[Unit] { (failure: Any) =>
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
  private def getCfg(
      configuration: vscode.WorkspaceConfiguration,
      key: String,
      defaultValue: String
  ): String = configuration.get[String](key, defaultValue)
}
