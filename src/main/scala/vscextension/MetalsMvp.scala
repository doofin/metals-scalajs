package vscextension

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.annotation.JSImport

import typings.vscode.mod as vscode
import typings.node.childProcessMod as childProcess
import typings.node.pathMod
// import typings.yauzl.mod as yauzl

import com.ecofunctor.vsc.facade.vsLanguageClient
import com.ecofunctor.vsc.facade.vscodeUtils.*
import vscode.Disposable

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

private final case class ProcessOutput(stdout: String, stderr: String)
private final case class MetalsRuntime(java: String, classpath: String)

object MetalsMvp {
  private val RequiredVmOptionsPath = "META-INF/metals-required-vm-options.txt"
  private var activeClient: Option[vsLanguageClient.LanguageClient] = None

  def start(context: vscode.ExtensionContext): js.Promise[Unit] = {
    val output = vscode.window.createOutputChannel("Metals")
    context.pushDisposable(output.asInstanceOf[vscode.Disposable])
    output.appendLine("Starting Metals Scala.js MVP.")

    val configuration = vscode.workspace.getConfiguration("metals")
    val serverVersion =
      readString(configuration, "serverVersion", MetalsMvpSupport.DefaultServerVersion)
    val javaVersionValue =
      readString(configuration, "javaVersion", MetalsMvpSupport.DefaultJavaVersion.toString)

    val startup =
      (
        MetalsMvpSupport.requiredJavaVersion(javaVersionValue),
        MetalsMvpSupport.metalsCoordinate(serverVersion)
      ) match {
        case (Right(requiredJavaVersion), Right(coordinate)) =>
          chain[String, Unit](
            resolveJava(
              readString(configuration, "metalsJavaHome", ""),
              requiredJavaVersion,
              output
            )
          ) { java =>
            chain[String, Unit](fetchMetals(coordinate, output)) { classpath =>
              chain[js.Array[String], Unit](readRequiredVmOptions(classpath)) { vmOptions =>
                startClient(context, output, serverVersion, java, classpath, vmOptions)
              }
            }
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
      activeClient.foreach(_.stop())
      activeClient = None
      rejected[Unit](failure.asInstanceOf[js.Any])
    }
  }

  def stop(): js.Promise[Unit] = {
    val client = activeClient
    activeClient = None
    client.fold(js.Promise.resolve(()))(_.stop())
  }

  private def readString(
      configuration: vscode.WorkspaceConfiguration,
      key: String,
      defaultValue: String
  ): String = configuration.get[String](key, defaultValue)

  private def resolveJava(
      configuredHome: String,
      requiredVersion: Int,
      output: vscode.OutputChannel
  ): js.Promise[String] = {
    val environment = js.Dynamic.global.process.env
    val environmentHomeValue = environment.selectDynamic("JAVA_HOME")
    val environmentHome =
      if (js.isUndefined(environmentHomeValue) || environmentHomeValue == null) ""
      else environmentHomeValue.asInstanceOf[String]
    val homes = Seq(configuredHome, environmentHome).filter(_.trim.nonEmpty).distinct
    val javaExecutable =
      if (js.Dynamic.global.process.platform.asInstanceOf[String] == "win32") "java.exe"
      else "java"
    val candidates =
      homes.map(home => pathMod.join(home, "bin", javaExecutable)) :+ "java"

    def tryCandidate(index: Int): js.Promise[String] = {
      if (index >= candidates.length) {
        rejected[String](
          error(
            s"No Java runtime at least version $requiredVersion was found. " +
              "Set JAVA_HOME or metals.metalsJavaHome to a compatible JDK."
          )
        )
      } else {
        val candidate = candidates(index)
        runProcess(candidate, Seq("-version"))
          .`then`[String] { result =>
            val versionText = s"${result.stdout}\n${result.stderr}"
            MetalsMvpSupport.javaMajorVersion(versionText) match {
              case Some(version) if version >= requiredVersion =>
                output.appendLine(s"Using Java $version at $candidate.")
                js.Promise.resolve(candidate)
              case Some(version) =>
                rejected[String](
                  error(
                    s"Java $version at $candidate is older than the required version $requiredVersion."
                  )
                )
              case None =>
                rejected[String](
                  error(s"Could not determine the Java version at $candidate.")
                )
            }
          }
          .`catch`[String] { (failure: Any) =>
            output.appendLine(
              s"Java candidate '${candidate}' is unavailable: ${failureMessage(failure)}"
            )
            tryCandidate(index + 1)
          }
      }
    }

    tryCandidate(0)
  }

  private def fetchMetals(
      coordinate: String,
      output: vscode.OutputChannel
  ): js.Promise[String] = {
    val args = Seq(
      "fetch",
      "-p",
      "--ttl",
      "Inf",
      coordinate,
      "-r",
      "bintray:scalacenter/releases",
      "-r",
      "sonatype:public",
      "-r",
      "sonatype:snapshots",
      "-r",
      "https://central.sonatype.com/repository/maven-snapshots/",
      "-p"
    )

    def fetchWith(command: String): js.Promise[String] =
      runProcess(command, args).`then`[String] { result =>
        val classpath = result.stdout.trim
        if (classpath.isEmpty) {
          rejected[String](error("Coursier returned an empty Metals classpath."))
        } else {
          output.appendLine(s"Resolved Metals dependency: $coordinate.")
          js.Promise.resolve(classpath)
        }
      }

    output.appendLine(s"Resolving Metals dependency: $coordinate.")
    fetchWith("cs").`catch`[String] { (csFailure: Any) =>
      output.appendLine(
        s"Could not run 'cs'; trying 'coursier': ${failureMessage(csFailure)}"
      )
      fetchWith("coursier").`catch`[String] { (coursierFailure: Any) =>
        rejected[String](
          error(
            s"Could not resolve Metals with Coursier. 'cs': ${failureMessage(csFailure)}; " +
              s"'coursier': ${failureMessage(coursierFailure)}"
          )
        )
      }
    }
  }

  private def readRequiredVmOptions(
      classpath: String
  ): js.Promise[js.Array[String]] = {
    val separator =
      if (js.Dynamic.global.process.platform.asInstanceOf[String] == "win32") ";"
      else ":"
    val firstJar = classpath.split(separator).headOption.getOrElse("")
    if (!firstJar.endsWith(".jar")) {
      rejected[js.Array[String]](
        error("The first entry in the Metals classpath is not a JAR.")
      )
    } else {
      new js.Promise[js.Array[String]]((resolve, reject) => {
        val openCallback: js.Function2[js.Any, js.Any, Unit] = (openError, zipFile) => {
          if (hasError(openError)) {
            reject(openError)
          } else if (zipFile == null || js.isUndefined(zipFile)) {
            resolve(js.Array[String]())
          } else {
            val zip = zipFile.asInstanceOf[js.Dynamic]
            var completed = false

            def finish(options: js.Array[String]): Unit =
              if (!completed) {
                completed = true
                zip.close()
                resolve(options)
              }

            def fail(failure: js.Any): Unit =
              if (!completed) {
                completed = true
                zip.close()
                reject(failure)
              }

            val entryCallback: js.Function1[js.Dynamic, Unit] = entry => {
              val fileName = entry.selectDynamic("fileName").asInstanceOf[String]
              if (fileName != RequiredVmOptionsPath) {
                zip.readEntry()
              } else {
                val streamCallback: js.Function2[js.Any, js.Any, Unit] =
                  (streamError, stream) => {
                    if (hasError(streamError)) {
                      fail(streamError)
                    } else if (stream == null || js.isUndefined(stream)) {
                      finish(js.Array[String]())
                    } else {
                      val chunks = js.Array[js.Any]()
                      val dataCallback: js.Function1[js.Any, Unit] = chunk => {
                        chunks.push(chunk)
                        ()
                      }
                      val endCallback: js.Function0[Unit] = () => {
                        val buffer =
                          js.Dynamic.global.Buffer.concat(chunks).asInstanceOf[js.Dynamic]
                        val text =
                          buffer.applyDynamic("toString")("utf8").asInstanceOf[String]
                        val options = text
                          .split("\\r?\\n")
                          .iterator
                          .map(_.trim)
                          .filter(line => line.nonEmpty && !line.startsWith("#"))
                          .toSeq
                          .toJSArray
                        finish(options)
                      }
                      val streamErrorCallback: js.Function1[js.Any, Unit] =
                        ((failure: js.Any) => {
                          fail(failure)
                          ()
                        }): js.Function1[js.Any, Unit]
                      val readable = stream.asInstanceOf[js.Dynamic]
                      readable.on("data", dataCallback)
                      readable.on("end", endCallback)
                      readable.on("error", streamErrorCallback)
                    }
                  }
                zip.openReadStream(entry, streamCallback)
              }
            }
            val endCallback: js.Function0[Unit] = () => finish(js.Array[String]())
            val zipErrorCallback: js.Function1[js.Any, Unit] =
              ((failure: js.Any) => {
                fail(failure)
                ()
              }): js.Function1[js.Any, Unit]
            zip.on("entry", entryCallback)
            zip.on("end", endCallback)
            zip.on("error", zipErrorCallback)
            zip.readEntry()
          }
        }
        Yauzl.open(firstJar, js.Dynamic.literal(lazyEntries = true), openCallback)
      })
    }
  }

  private def startClient(
      context: vscode.ExtensionContext,
      output: vscode.OutputChannel,
      serverVersion: String,
      java: String,
      classpath: String,
      requiredVmOptions: js.Array[String]
  ): js.Promise[Unit] = {
    val serverArgs = js.Array[String]()
    requiredVmOptions.foreach { option =>
      serverArgs.push(option)
      ()
    }
    serverArgs.push("-Xss4m")
    serverArgs.push("-Xms100m")
    serverArgs.push("-Dmetals.client=vscode")
    serverArgs.push("-classpath")
    serverArgs.push(classpath)
    serverArgs.push("scala.meta.metals.Main")

    val executable = js.Dynamic
      .literal(
        command = java,
        args = serverArgs,
        options = js.Dynamic.literal(env = js.Dynamic.global.process.env)
      )
      .asInstanceOf[vsLanguageClient.Executable]
    val serverOptions = vsLanguageClient.ServerOptions(executable, executable)
    val documentSelector = js.Array(
      vsLanguageClient.DocumentFilter("file", "scala"),
      vsLanguageClient.DocumentFilter("file", "java")
    )
    val clientOptions = vsLanguageClient
      .LanguageClientOptions(
        documentSelector = documentSelector,
        outputChannel = output,
        initializationOptions = js.Dynamic.literal(
          compilerOptions = js.Dynamic.literal(
            completionCommand = "editor.action.triggerSuggest",
            overrideDefFormat = "unicode",
            parameterHintsCommand = "editor.action.triggerParameterHints"
          )
        )
      )
      .asInstanceOf[js.Dynamic]
    clientOptions.updateDynamic("synchronize")(
      js.Dynamic.literal(configurationSection = "metals")
    )
    val client =
      new vsLanguageClient.LanguageClient(
        "metals",
        "Metals",
        serverOptions,
        clientOptions.asInstanceOf[vsLanguageClient.LanguageClientOptions]
      )
    activeClient = Some(client)
    context.pushDisposable(client.asInstanceOf[vscode.Disposable])
    output.appendLine(s"Launching Metals $serverVersion.")
    client.start().`then`[Unit] { _ =>
      output.appendLine(s"Metals $serverVersion initialized.")
      val importBuildHandler: Any => Any = (_: Any) => {
        output.appendLine("Requesting Metals to import the build.")
        client
          .sendRequest[js.Any](
            "workspace/executeCommand",
            js.Dynamic.literal(command = "build-import")
          )
          .`then`[js.Any] { _ =>
            client.sendRequest[js.Any](
              "workspace/executeCommand",
              js.Dynamic.literal(command = "build-connect")
            )
          }
          .`then`[js.Any] { _ =>
            client.sendRequest[js.Any](
              "workspace/executeCommand",
              js.Dynamic.literal(command = "list-build-targets")
            )
          }
          .`then`[js.Any] { targets =>
            output.appendLine("Metals build import completed.")
            targets
          }
      }
      val importBuild = vscode.commands.registerCommand(
        "metalsMvp.importBuild",
        importBuildHandler
      )
      context.pushDisposable(importBuild)
      ()
    }
  }

  private def runProcess(
      command: String,
      args: Seq[String]
  ): js.Promise[ProcessOutput] =
    new js.Promise[ProcessOutput]((resolve, reject) => {
      val callback: js.Function3[js.Any, String, String, Unit] =
        (processError, stdout, stderr) => {
          if (hasError(processError)) {
            val details = Option(stderr)
              .filter(_.trim.nonEmpty)
              .getOrElse(
                failureMessage(processError)
              )
            reject(error(s"$command ${args.mkString(" ")} failed: ${details.trim}"))
          } else {
            resolve(ProcessOutput(Option(stdout).getOrElse(""), Option(stderr).getOrElse("")))
          }
        }

      childProcess.execFile(command, args.toJSArray, callback)
    })

  private def chain[A, B](
      promise: js.Promise[A]
  )(next: A => js.Promise[B]): js.Promise[B] = {
    val callback: js.Function1[A, js.Any] =
      value => next(value).asInstanceOf[js.Any]
    promise
      .asInstanceOf[js.Dynamic]
      .applyDynamic("then")(callback)
      .asInstanceOf[js.Promise[B]]
  }

  private def hasError(value: js.Any): Boolean =
    value != null && !js.isUndefined(value)

  private def error(message: String): js.Any =
    js.Dynamic.newInstance(js.Dynamic.global.Error)(message)

  private def rejected[A](reason: js.Any): js.Promise[A] =
    new js.Promise[A]((_, reject) => reject(reason))

  private def failureMessage(failure: Any): String = {
    val message = failure.asInstanceOf[js.Dynamic].selectDynamic("message")
    if (js.isUndefined(message) || message == null) failure.toString
    else message.asInstanceOf[String]
  }
}
