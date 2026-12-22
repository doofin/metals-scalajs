package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*

object browsePackageFiles {
  val BrowsePackageFilesCommand = "metalsMvp.browsePackageFiles"
  private val packageClause =
    """^\s*package\s+((?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*)(?:\.(?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*))*)""".r

  def register(context: vscode.ExtensionContext): Unit = {
    val command = vscode.commands.registerCommand(
      BrowsePackageFilesCommand,
      { _ => browse().toJSPromise }
    )
    context.pushDisposable(command)
  }

  def definitionFallback(
      document: vscode.TextDocument,
      position: vscode.Position
  ): js.Promise[js.Any] =
    packagePathAt(document, position) match {
      case Some(packagePath) =>
        packageFolder(document, packagePath) match {
          case Some(directory) =>
            readScalaFiles(directory)
              .flatMap { files =>
                selectFile(files, s"Files in package ${packagePath.replace('/', '.')}")
              }
              .map {
                case Some(uri) =>
                  new vscode.Location(uri, new vscode.Position(0, 0)).asInstanceOf[js.Any]
                case None => null.asInstanceOf[js.Any]
              }
              .recoverWith { case failure => reportDirectoryError(failure) }
              .toJSPromise
          case None => js.Promise.resolve(null.asInstanceOf[js.Any])
        }
      case None => js.Promise.resolve(null.asInstanceOf[js.Any])
    }

  private def browse(): Future[Unit] =
    vscode.window.activeTextEditor.toOption match {
      case Some(editor) if editor.document.languageId == "scala" =>
        val directory = vscode.Uri.joinPath(editor.document.uri, "..")
        readScalaFiles(directory)
          .flatMap { entries =>
            selectFile(entries, s"Scala files in ${directory.path}")
              .flatMap {
                case Some(uri) =>
                  vscode.workspace
                    .openTextDocument(uri)
                    .toFuture
                    .flatMap(vscode.window.showTextDocument(_).toFuture)
                    .map(_ => ())
                case None => Future.successful(())
              }
          }
          .recoverWith { case failure =>
            reportDirectoryError(failure)
          }
      case Some(_) =>
        vscode.window
          .showErrorMessage("Browse package files is available for Scala files.")
          .toFuture
          .map(_ => ())
      case None =>
        vscode.window
          .showErrorMessage("Open a Scala file before browsing package files.")
          .toFuture
          .map(_ => ())
    }

  private def packagePathAt(
      document: vscode.TextDocument,
      position: vscode.Position
  ): Option[String] = {
    val line = document.lineAt(position.line).text
    packageClause.findFirstMatchIn(line).flatMap { matched =>
      val pathStart = matched.start(1)
      val pathEnd = matched.end(1)
      val cursor = position.character.toInt
      Option.when(cursor >= pathStart && cursor <= pathEnd) {
        matched
          .group(1)
          .split("\\.")
          .iterator
          .map(_.stripPrefix("`").stripSuffix("`"))
          .mkString("/")
      }
    }
  }

  private def packageFolder(
      document: vscode.TextDocument,
      packagePath: String
  ): Option[vscode.Uri] = {
    val directory = vscode.Uri.joinPath(document.uri, "..")
    val directoryPath = directory.path.stripSuffix("/")
    Option.when(directoryPath.endsWith(s"/$packagePath"))(directory)
  }

  private def readScalaFiles(directory: vscode.Uri): Future[Seq[vscode.Uri]] =
    vscode.workspace.fs
      .readDirectory(directory)
      .asInstanceOf[js.Promise[js.Array[js.Array[js.Any]]]]
      .toFuture
      .map { entries =>
        entries.iterator
          .flatMap { entry =>
            val name = entry(0).asInstanceOf[String]
            val fileType = entry(1).asInstanceOf[Double].toInt
            Option.when(name.endsWith(".scala") && (fileType & 1) != 0)(
              vscode.Uri.joinPath(directory, name)
            )
          }
          .toSeq
          .sortBy(_.path)
      }

  private def reportDirectoryError(failure: Throwable): Future[Nothing] = {
    val message = s"Could not list package files: ${failureMessage(failure)}"
    vscode.window.showErrorMessage(message).toFuture.flatMap(_ => Future.failed(failure))
  }

  private def selectFile(files: Seq[vscode.Uri], placeholder: String): Future[Option[vscode.Uri]] =
    if (files.isEmpty) {
      vscode.window
        .showInformationMessage("No Scala files found in this package folder.")
        .toFuture
        .map(_ => None)
    } else {
      val items = js.Array[vscode.QuickPickItem]()
      files.sortBy(_.path).foreach { uri =>
        val name = uri.path.split("/").lastOption.getOrElse(uri.path)
        items.push(
          js.Dynamic
            .literal(label = name, description = uri.path, targetUri = uri)
            .asInstanceOf[vscode.QuickPickItem]
        )
      }

      val selected =
        vscode.window
          .asInstanceOf[js.Dynamic]
          .applyDynamic("showQuickPick")(
            items,
            js.Dynamic.literal(placeHolder = placeholder)
          )
          .asInstanceOf[js.Promise[js.UndefOr[js.Dynamic]]]

      selected.toFuture.flatMap {
        _.toOption match {
          case Some(item) =>
            val uri = item.selectDynamic("targetUri").asInstanceOf[vscode.Uri]
            Future.successful(Some(uri))
          case None => Future.successful(None)
        }
      }
    }
}
