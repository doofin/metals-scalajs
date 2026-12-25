package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

import jsUtils.*
import typings.node.pathMod

/** Provides functionality to browse Scala package files, Mainly for go to definition for package
  * clauses.
  */
object browsePackageFiles {
  @js.native
  trait pkgQuickPickItem extends vscode.QuickPickItem {
    val targetUri: vscode.Uri = js.native
  }
  object pkgQuickPickItem {
    /* js.Dynamic
            .literal(label = name, description = uri.path, targetUri = uri) */
    def apply(label: String, description: String, targetUri: vscode.Uri): pkgQuickPickItem =
      js.Dynamic
        .literal(
          label = label,
          description = description,
          targetUri = targetUri
        )
        .asInstanceOf[pkgQuickPickItem]
  }

  private val packageClause =
    """^\s*package\s+((?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*)(?:\.(?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*))*)""".r
  private val importClause =
    """^\s*import\s+((?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*)(?:\.(?:`[^`]+`|[A-Za-z_$][A-Za-z0-9_$]*))*)""".r

  def register(context: vscode.ExtensionContext): Unit = {
    val command = vscode.commands.registerCommand(
      metalsCmds.BrowsePackageFilesCommand,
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
        packageFiles(document, packagePath)
          .flatMap(files => selectFile(files, s"Files in package ${packagePath.replace('/', '.')}"))
          .map {
            case Some(uri) =>
              new vscode.Location(uri, new vscode.Position(0, 0)).asInstanceOf[js.Any]
            case None => null.asInstanceOf[js.Any]
          }
          .recoverWith { case failure => reportDirectoryError(failure) }
          .toJSPromise
      case None => js.Promise.resolve(null.asInstanceOf[js.Any])
    }

  /** Opens a file picker to browse Scala files in the specified directory. Returns a Future that
    * completes when the browsing action is done.
    */
  def browse(directory: vscode.Uri) = {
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
  }

  /** Opens a file picker to browse Scala files in the current package directory. Returns a Future
    * that completes when the browsing action is done.
    */
  def browse(): Future[Unit] =
    vscode.window.activeTextEditor.toOption match {
      case Some(editor) if editor.document.languageId == "scala" =>
        val directory = vscode.Uri.joinPath(editor.document.uri, "..")
        browse(directory)
      case _ =>
        vscode.window
          .showErrorMessage("Open a Scala file before browsing package files.")
          .toFuture
          .map(_ => ())
    }

  private def packagePathAt(
      document: vscode.TextDocument,
      position: vscode.Position
  ): Option[String] =
    packagePathAt(document.lineAt(position.line).text, position.character.toInt)

  private[vscextension] def packagePathAt(line: String, cursor: Int): Option[String] = {
    packageClause
      .findFirstMatchIn(line)
      .flatMap { matched =>
        Option.when(cursor >= matched.start(1) && cursor <= matched.end(1))(
          pathSegments(matched.group(1)).mkString("/")
        )
      }
      .orElse(
        importClause.findFirstMatchIn(line).flatMap { matched =>
          val pathStart = matched.start(1)
          val cursorInPath = cursor - pathStart
          val rawSegments = matched.group(1).split("\\.")
          val selectedIndex = rawSegments.indices.find { index =>
            cursorInPath <= rawSegments.take(index + 1).iterator.map(_.length).sum + index
          }
          Option.when(
            cursor >= pathStart && cursor <= matched.end(1) && selectedIndex.nonEmpty
          ) {
            rawSegments
              .take(selectedIndex.get + 1)
              .iterator
              .map(stripBackticks)
              .mkString("/")
          }
        }
      )
  }

  private def pathSegments(path: String): Seq[String] =
    path.split("\\.").iterator.map(stripBackticks).toSeq

  private def stripBackticks(segment: String): String =
    segment.stripPrefix("`").stripSuffix("`")

  private[vscextension] def packageFiles(
      document: vscode.TextDocument,
      packagePath: String
  ): Future[Seq[vscode.Uri]] =
    packageFiles(
      document,
      packagePath,
      vscode.workspace.workspaceFolders.toOption.toSeq.flatten.map(_.uri)
    )

  private[vscextension] def packageFiles(
      document: vscode.TextDocument,
      packagePath: String,
      workspaceRoots: Seq[vscode.Uri]
  ): Future[Seq[vscode.Uri]] = {
    val localFolder = packageFolder(document, packagePath).toSeq
    val dependencyRoots =
      workspaceRoots.map(root => vscode.Uri.joinPath(root, ".metals", "readonly", "dependencies"))
    val localFiles = Future.traverse(localFolder)(readScalaFilesIfPresent)
    val dependencyFiles = Future.traverse(dependencyRoots)(dependencyPackageFiles(_, packagePath))
    for {
      fromLocal <- localFiles
      fromDependencies <- dependencyFiles
    } yield (fromLocal.flatten ++ fromDependencies.flatten).distinctBy(_.path).sortBy(_.path)
  }

  private def dependencyPackageFiles(
      dependencies: vscode.Uri,
      packagePath: String
  ): Future[Seq[vscode.Uri]] =
    readDirectoryIfPresent(dependencies).flatMap { entries =>
      val packageSegments = pathSegments(packagePath)
      val packageDirectories = entries
        .filter(_._2 == vscode.FileType.Directory)
        .map(entry =>
          vscode.Uri.joinPath(vscode.Uri.joinPath(dependencies, entry._1), packageSegments*)
        )
      Future.traverse(packageDirectories)(readScalaFilesIfPresent).map(_.flatten)
    }

  private def readScalaFilesIfPresent(directory: vscode.Uri): Future[Seq[vscode.Uri]] =
    readScalaFiles(directory).recoverWith { failure =>
      if (isFileNotFound(failure)) Future.successful(Seq.empty)
      else Future.failed(failure)
    }

  private def readDirectoryIfPresent(
      directory: vscode.Uri
  ): Future[Seq[(String, vscode.FileType)]] =
    vscode.workspace.fs
      .readDirectory(directory)
      .toFuture
      .map(_.iterator.map(entry => (entry._1, entry._2)).toSeq)
      .recoverWith { failure =>
        if (isFileNotFound(failure)) Future.successful(Seq.empty)
        else Future.failed(failure)
      }

  private def isFileNotFound(failure: Any): Boolean = {
    val outer = failure.asInstanceOf[js.Dynamic]
    val exception = outer.selectDynamic("exception")
    val error =
      if (exception == null || js.isUndefined(exception)) outer
      else exception.asInstanceOf[js.Dynamic]
    val missingNames = Set("FileNotFound", "EntryNotFound")
    def isMissing(value: js.Any): Boolean =
      value != null && !js.isUndefined(value) && missingNames.contains(value.asInstanceOf[String])
    val failureText = failure.toString
    isMissing(error.selectDynamic("code")) ||
    isMissing(error.selectDynamic("name")) ||
    failureText.contains("EntryNotFound (FileSystemError)") ||
    failureText.contains("FileNotFound (FileSystemError)") ||
    failureText.contains("ENOENT:")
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
      .toFuture
      .map { entries =>
        entries.iterator
          .flatMap { entry =>
            val name = entry._1
            Option.when(name.endsWith(".scala") && entry._2 == vscode.FileType.File)(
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

  /** converts an absolute URI to a relative path with respect to the workspace folder
    */
  def toRelativePath(
      uri: vscode.Uri
  ): String = {
    val workspaceFolder: vscode.WorkspaceFolder = vscode.workspace.getWorkspaceFolder(uri).get

    val rootPath = workspaceFolder.uri.fsPath
    val rel = pathMod.relative(rootPath, uri.fsPath)
    rel.replace("\\", "/")
  }

  private def selectFile(files: Seq[vscode.Uri], placeholder: String): Future[Option[vscode.Uri]] =
    if (files.isEmpty) {
      vscode.window
        .showInformationMessage("No Scala files found in this package folder.")
        .toFuture
        .map(_ => None)
    } else {
      val items =
        files.sortBy(_.path).map { uri =>
          val name =
            uri.path.split("/").lastOption.getOrElse(uri.path)

          pkgQuickPickItem(label = name, description = toRelativePath(uri), targetUri = uri)
        }

      val quickPick = vscode.window.createQuickPick[vscode.QuickPickItem]()
      quickPick.items = items.map(_.asInstanceOf[vscode.QuickPickItem]).toJSArray
      quickPick.placeholder = placeholder
      quickPick.matchOnDescription = true

      new js.Promise[js.UndefOr[vscode.Uri]]((resolve, _) => {
        var completed = false
        def complete(result: js.UndefOr[vscode.Uri]): Unit =
          if (!completed) {
            completed = true
            quickPick.dispose()
            resolve(result)
          }

        quickPick.onDidAccept { _ =>
          val selected = quickPick.selectedItems
          if (selected.length > 0) {
            val uri = selected(0)
              .asInstanceOf[pkgQuickPickItem]
              .targetUri

            complete(uri)
          } else complete(js.undefined.asInstanceOf[js.UndefOr[vscode.Uri]])
        }
        quickPick.onDidHide { _ =>
          complete(js.undefined.asInstanceOf[js.UndefOr[vscode.Uri]])
        }
        quickPick.show()
      }).toFuture.map(_.toOption)
    }
}
