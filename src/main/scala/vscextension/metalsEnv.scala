package vscextension

import typings.node.childProcessMod as childProcess
import typings.node.pathMod
import typings.node.processMod as process
import typings.vscode.mod as vscode

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.Promise

import jsUtils.*

/** Provides utilities for resolving the Metals runtime environment, including the Java runtime,
  * classpath, and required JVM options.
  */
object metalsEnv {
  final case class ProcessOutput(stdout: String, stderr: String)

  final case class MetalsRuntime(
      java: String,
      classpath: String,
      requiredVmOptions: js.Array[String]
  )
  private val RequiredVmOptionsPath =
    "META-INF/metals-required-vm-options.txt"

  /** resolves the Metals runtime environment, including the Java runtime, classpath, and required
    * JVM options.
    */
  def resolveMetalsRuntime(
      javaHome: String,
      javaVersion: Int,
      metalsVersion: String,
      output: vscode.OutputChannel
  ): js.Promise[MetalsRuntime] =
    resolveJava(javaHome, javaVersion, output).`then`[MetalsRuntime] { java =>
      fetchMetals(metalsVersion, output).`then`[MetalsRuntime] { classpath =>
        readRequiredVmOptions(classpath).`then`[MetalsRuntime] { vmOptions =>
          MetalsRuntime(java, classpath, vmOptions)
        }
      }
    }

  /** Resolves the Java runtime to use based on the configured home, environment variables, and
    * required version.
    *
    * @param configuredHome
    *   The Java home configured in the extension settings.
    * @param requiredVersion
    *   The required major version of Java.
    * @param output
    *   The VS Code output channel for logging.
    * @return
    *   The path of the Java executable.
    */
  private def resolveJava(
      configuredHome: String,
      requiredVersion: Int,
      output: vscode.OutputChannel
  ): js.Promise[String] = {
    val environmentHomeValue =
      js.Dynamic.global.process.env.selectDynamic("JAVA_HOME")

    val environmentHome =
      if (js.isUndefined(environmentHomeValue) || environmentHomeValue == null) ""
      else environmentHomeValue.asInstanceOf[String]
    val homes = Seq(configuredHome, environmentHome).filter(_.trim.nonEmpty).distinct
    val javaExecutable =
      if (process.platform.asInstanceOf[String] == "win32") "java.exe"
      else "java"

    val candidates =
      homes.map(home => pathMod.join(home, "bin", javaExecutable)) :+ "java"

    def tryCandidate(index: Int): js.Promise[String] = {
      if (index >= candidates.length) {
        rejected[String](
          error(
            s"No Java runtime >= $requiredVersion was found. " +
              "Set JAVA_HOME or metals.metalsJavaHome to a compatible JDK."
          )
        )
      } else {
        val candidate = candidates(index)
        runProcess(candidate, Seq("-version"))
          .`then`[String] { result =>
            val versionText = s"${result.stdout}\n${result.stderr}"
            MetalsParse.javaMajorVersion(versionText) match {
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

  /** Fetches the Metals dependency for the given coordinate using Coursier.
    *
    * @param metalsVersion
    *   The Metals version (e.g., "org.scalameta:metals_2.13:1.6.9").
    * @param output
    *   The VS Code output channel for logging.
    * @return
    */
  private def fetchMetals(
      metalsVersion: String,
      output: vscode.OutputChannel
  ): js.Promise[String] = {
    val args = Seq(
      "fetch",
      "-p",
      "--ttl",
      "Inf",
      metalsVersion,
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

    /** Fetches the Metals dependency using the specified command (either "cs" or "coursier").
      *
      * @param command
      * @return
      */
    def fetchWith(command: String): js.Promise[String] =
      runProcess(command, args).`then`[String] { result =>
        val classpath = result.stdout.trim
        if (classpath.isEmpty) {
          rejected[String](error("Coursier returned an empty Metals classpath."))
        } else {
          output.appendLine(s"Resolved Metals dependency: $metalsVersion.")
          js.Promise.resolve(classpath)
        }
      }

    output.appendLine(s"Resolving Metals dependency: $metalsVersion.")

    val fetch =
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

    val defaultMetalsVersion =
      s"org.scalameta:metals_2.13:${MetalsParse.DefaultServerVersion}"
    if (metalsVersion == defaultMetalsVersion) fetch
    else
      val requestedVersion = metalsVersion.stripPrefix("org.scalameta:metals_2.13:")
      vscode.window
        .withProgress(
          vscode.ProgressOptions(vscode.ProgressLocation.Notification)
            .setTitle(s"Downloading Metals $requestedVersion"),
          (_, _) => fetch.asInstanceOf[typings.std.PromiseLike[String]]
        )
        .asInstanceOf[js.Promise[String]]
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

  /** Runs an external process with the specified command and arguments, returning a promise with
    * the process output.
    *
    * @param command
    *   The command to run (e.g., "java", "cs", "coursier").
    * @param args
    *   The arguments to pass to the command.
    * @return
    *   A promise that resolves with the process output.
    */
  def runProcess(
      command: String,
      args: Seq[String]
  ): js.Promise[ProcessOutput] =
    new js.Promise[ProcessOutput]((resolve, reject) => {

      childProcess.execFile(
        command,
        args.toJSArray,
        { (processError, stdout, stderr) =>
          if (hasError(processError)) {
            val details = Option(stderr)
              .filter(_.trim.nonEmpty)
              .getOrElse(failureMessage(processError))
            reject(error(s"$command ${args.mkString(" ")} failed: ${details.trim}"))
          } else {
            resolve(ProcessOutput(stdout, stderr))
          }
        }
      )
    })
}
