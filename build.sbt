import scala.sys.process.*
import org.scalajs.linker.interface.{ModuleKind, ModuleInitializer, ModuleSplitStyle}

val mScalaVersion = "3.3.9"
val munitVersion = "1.0.4"
val extOutdir = "out" // output directory for the extension
resolvers += "jitpack" at "https://jitpack.io"
val npmDeps = Seq(
  "@types/vscode" -> "1.96.0",
  "@types/node" -> "16.11.7",
  "@types/node-fetch" -> "2.5.12",
  "@types/yauzl" -> "3.4.0",
  "@vscode/prompt-tsx" -> "0.3.0-alpha.18",
  "yauzl" -> "3.4.0",
  "vscode-languageclient" -> "9.0.1"
)

lazy val launchVSCode = taskKey[Unit]("launch VS Code")
lazy val prepareExtension = taskKey[Unit]("prepare extension")
lazy val packageVsix = taskKey[Unit]("package the extension as a vsix")
lazy val installVsix = taskKey[Unit]("package and install the extension in VS Code")

// pure scala code without vscode api
lazy val scalaPure = project
  .in(file("src/main/scala-pure"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    moduleName := "scala-pure",
    organization := "com.ecofunctor",
    scalaVersion := mScalaVersion,
    Test / unmanagedSourceDirectories := Seq(
      baseDirectory.value.getParentFile.getParentFile / "test"
    ),
    scalacOptions ++= Seq("-Wunused:all"),
    libraryDependencies += "org.scalameta" %%% "munit" % munitVersion % Test
  )

// the library project
lazy val root: Project = project
  .in(file("."))
  .dependsOn(scalaPure)
  .aggregate(scalaPure)
  .enablePlugins(
    ScalaJSPlugin,
    ScalaJSBundlerPlugin,
    ScalablyTypedConverterPlugin
  )
  .settings(
    moduleName := "vsc-demo",
    organization := "com.ecofunctor",
    scalaVersion := mScalaVersion,
    libraryDependencies ++= Seq(
      "org.scalameta" %%% "munit" % "1.0.4" % Test,
      "com.github.doofin" % "vscode-scalajs-hello" % "-SNAPSHOT"
      // "com.ecofunctor" %%% "vsc" % "0.1.0-SNAPSHOT"
    ),

    scalacOptions ++= Seq(
      "-Wunused:all" // warn unused imports and vars
    ),
    // VS Code host tests run via npm; pure Scala tests run in scalaPure.
    Test / test := {},
    Compile / npmDependencies ++= npmDeps,

    stIgnore ++= List(),
    packageVsix := {
      prepareExtension.value
      val base = baseDirectory.value
      val output = base / extOutdir
      val log = streams.value.log
      val command = Seq("npx", "--yes", "vsce", "package")
      val exitCode = Process(command, output).!(log)
      if (exitCode != 0) {
        sys.error(s"Command failed ($exitCode): ${command.mkString(" ")}")
      }
    },
    installVsix := {
      packageVsix.value
      val base = baseDirectory.value
      val output = base / extOutdir
      val vsixFileName =
        Process(
          Seq(
            "node",
            "-p",
            "require('./package.json').name + '-' + require('./package.json').version + '.vsix'"
          ),
          base
        ).!!.trim
      val vsix = output / vsixFileName
      if (!vsix.isFile)
        sys.error(s"Expected the VSIX package at ${vsix.getAbsolutePath}")

      val command = Seq("code", "--install-extension", vsix.getAbsolutePath)
      val exitCode = Process(command, base).!(streams.value.log)
      if (exitCode != 0)
        sys.error(s"Command failed ($exitCode): ${command.mkString(" ")}")
    },
    prepareExtension := prepareExtensionTask().value,
    launchVSCode := openVSCodeTask().value
  )

lazy val integrationTest = project
  .in(file("integrationTest"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(root)
  .settings(
    moduleName := "vsc-integration-test",
    scalaVersion := mScalaVersion,
    libraryDependencies ++= Seq(
      "com.ecofunctor" %%% "vsc" % "0.1.0-SNAPSHOT"
    ),
    Compile / sourceDirectory := baseDirectory.value.getParentFile / "src" / "inteTest",
    Compile / mainClass := Some("vscextension.IntegrationTestMain"),
    scalaJSUseMainModuleInitializer := true,
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.CommonJSModule)),
    Compile / fastOptJS / artifactPath :=
      baseDirectory.value.getParentFile / extOutdir / "test" / "extension.test.js",
    libraryDependencies += "org.scalameta" %%% "munit" % "1.0.4"
  )

def prepareExtensionTask(): Def.Initialize[Task[Unit]] =
  Def.task[Unit] {
    val extensionBundle = (Compile / fastOptJS).value.data
    val base = baseDirectory.value
    val log = streams.value.log
    val output = base / extOutdir

    IO.createDirectory(output / "server")
    IO.createDirectory(output / "test")
    IO.copyFile(base / "package.json", output / "package.json")
    IO.copyFile(base / "language-configuration.json", output / "language-configuration.json")
    IO.copyFile(extensionBundle, output / "extension.js")
    val sourceMap = file(extensionBundle.getPath + ".map")
    if (sourceMap.exists) {
      IO.copyFile(sourceMap, output / "extension.js.map")
    }
    IO.copyFile(base / "src" / "res" / "server.js", output / "server" / "server.js")
    mLog(s"[prepareExtension] Copied server.js to dir: ${output.getAbsolutePath}")

    def run(command: Seq[String]): Unit = {
      val exitCode = Process(command, base).!(log)
      if (exitCode != 0) sys.error(s"Command failed ($exitCode): ${command.mkString(" ")}")
    }

    run(Seq("npm", "pkg", "set", "main=./extension", "--prefix", output.getAbsolutePath))
    run(
      Seq(
        "npm",
        "install",
        "--prefix",
        output.getAbsolutePath,
        "--no-audit",
        "--no-fund"
      )
    )
  }

def openVSCodeTask(openVscode: Boolean = true): Def.Initialize[Task[Unit]] =
  Def
    .task[Unit] {
      val base = (ThisProject / baseDirectory).value
      val log = (ThisProject / streams).value.log

      val path = base.getCanonicalPath

      val flags = Seq(
        "--disable-extensions",
        "--extensionDevelopmentPath",
        path,
        "test-fixtures/metals-mvp" // open this folder when launching VSCode
      )
      val params = flags.mkString(" ")
      mLog(s"VSCode launch params: ${params}")
      // launch vscode
      if (openVscode) {
        mLog("[opening] vscode")
        s"code ${params}" ! log
      }
      ()
    }

def mLog(message: String): Unit = println(s"\u001b[32m[vsc scala] ${message}\u001b[0m")

addCommandAlias("compile", ";fastOptJS")
addCommandAlias("dev", "~fastOptJS")
addCommandAlias("fix", ";scalafixEnable;scalafixAll;")
addCommandAlias("p", "publishLocal")
addCommandAlias("pkg", "packageVsix")
addCommandAlias("i", "installVsix")
addCommandAlias("open", ";fastOptJS;prepareExtension;launchVSCode")

/* lazy val installDependencies = Def.task[Unit] {
  val base = (ThisProject / baseDirectory).value
  val log = (ThisProject / streams).value.log
  if (!(base / "node_module").exists) {
    val pb =
      new java.lang.ProcessBuilder("npm", "install")
        .directory(base)
        .redirectErrorStream(true)

    pb ! log
  }
} */
