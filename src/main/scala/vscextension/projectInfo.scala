package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*

/** Provides functionality to show the current sbt project and platform(js,jvm,native) in the status
  * bar.
  */
object projectInfo {
  val ShowProjectInfoCommand = "metalsMvp.showProjectInfo"

  private case class BuildTarget(name: String, platform: String, sources: Seq[String])

  def currentProjectInfo(output: vscode.OutputChannel): Future[String] =
    readTargets()
      .flatMap { targets =>
        val activePath = vscode.window.activeTextEditor.toOption.map(_.document.uri.path)
        val matchingTarget = activePath
          .flatMap(path =>
            targets
              .filter(target => target.sources.exists(isWithin(path, _)))
              .sortBy(target => -target.sources.filter(isWithin(path, _)).map(_.length).max)
              .headOption
          )

        val selection =
          matchingTarget match {
            case Some(target)              => Future.successful(Some(target))
            case None if targets.size == 1 => Future.successful(targets.headOption)
            case None if targets.isEmpty   =>
              Future.failed(new RuntimeException("No imported sbt/Bloop build targets were found."))
            case None => chooseTarget(targets)
          }

        selection.map {
          case Some(target) =>
            val message = s"Project: ${target.name} | Platform: ${target.platform}"
            vscode.window.showInformationMessage(message)
            message
          case None =>
            "Project selection cancelled."
        }
      }
      .recover { case failure =>
        val message = s"Could not read sbt project information: ${failureMessage(failure)}"
        output.appendLine(message)
        vscode.window.showErrorMessage(message)
        throw failure
      }

  private def chooseTarget(targets: Seq[BuildTarget]): Future[Option[BuildTarget]] = {
    val items = targets.zipWithIndex.map { case (target, index) =>
      js.Dynamic.literal(
        label = target.name,
        description = target.platform,
        targetIndex = index
      )
    }.toJSArray
    val selected =
      vscode.window
        .asInstanceOf[js.Dynamic]
        .applyDynamic("showQuickPick")(items)
        .asInstanceOf[js.Promise[js.Dynamic]]

    selected.toFuture.map { item =>
      if (item == null || js.isUndefined(item)) None
      else targets.lift(item.selectDynamic("targetIndex").asInstanceOf[Int])
    }
  }

  private def readTargets(): Future[Seq[BuildTarget]] = {
    val folders = vscode.workspace.workspaceFolders.toOption.toSeq.flatten
    Future
      .sequence(folders.map(readTargets))
      .map(_.flatten)
  }

  private def readTargets(folder: vscode.WorkspaceFolder): Future[Seq[BuildTarget]] = {
    val bloopFolder = vscode.Uri.joinPath(folder.uri, ".bloop")
    val entries =
      vscode.workspace.fs
        .readDirectory(bloopFolder)
        .asInstanceOf[js.Promise[js.Array[js.Array[js.Any]]]]
        .toFuture
        .recover {
          case failure if isFileNotFound(failure) =>
            js.Array[js.Array[js.Any]]()
        }

    entries.flatMap { files =>
      val configs = files.toSeq
        .map(entry => entry(0).asInstanceOf[String])
        .filter(name => name.endsWith(".json") && name != "bloop.settings.json")
      Future
        .sequence(configs.map(name => readTarget(vscode.Uri.joinPath(bloopFolder, name))))
        .map(_.flatten)
    }
  }

  private def readTarget(uri: vscode.Uri): Future[Option[BuildTarget]] =
    vscode.workspace.fs
      .readFile(uri)
      .asInstanceOf[js.Promise[js.typedarray.Uint8Array]]
      .toFuture
      .map { bytes =>
        val text =
          js.Dynamic
            .newInstance(js.Dynamic.global.TextDecoder)()
            .applyDynamic("decode")(bytes)
            .asInstanceOf[String]
        val project = js.Dynamic.global.JSON.parse(text).selectDynamic("project")
        if (project == null || js.isUndefined(project)) None
        else {
          val name = project.selectDynamic("name").asInstanceOf[String]
          val platform =
            project.selectDynamic("platform").selectDynamic("name").asInstanceOf[String]
          val sources =
            project.selectDynamic("sources").asInstanceOf[js.Array[String]].toSeq
          Some(BuildTarget(name, platform.toUpperCase, sources))
        }
      }

  private def isWithin(path: String, sourceRoot: String): Boolean =
    path == sourceRoot || path.startsWith(sourceRoot.stripSuffix("/") + "/")

  private def isFileNotFound(failure: Any): Boolean = {
    val code = failure.asInstanceOf[js.Dynamic].selectDynamic("code")
    !js.isUndefined(code) && code.asInstanceOf[String] == "FileNotFound"
  }
}
