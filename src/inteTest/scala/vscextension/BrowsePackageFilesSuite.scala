package vscextension

import scala.concurrent.ExecutionContext.Implicits.global

import munit.FunSuite

import typings.vscode.mod as vscode

class BrowsePackageFilesSuite extends FunSuite {
  test("package clause resolves to its package path") {
    val line = "package typings.vscode.mod"
    assertEquals(
      browsePackageFiles.packagePathAt(line, line.indexOf("mod")),
      Some("typings/vscode/mod")
    )
  }

  test("import resolves the package prefix at the cursor") {
    val line = "import typings.vscode.mod as vscode"
    assertEquals(
      browsePackageFiles.packagePathAt(line, line.indexOf("mod") + 1),
      Some("typings/vscode/mod")
    )
  }

  test("unrelated lines do not resolve to a package path") {
    assertEquals(browsePackageFiles.packagePathAt("val value = 1", 5), None)
  }

  test("cached typings.vscode.mod source files are available as package picker candidates") {
    val extensionUri = IntegrationTestMain.thisExtension.get.extensionUri
    val documentUri = vscode.Uri.joinPath(
      extensionUri,
      "src",
      "main",
      "scala",
      "vscextension",
      "browsePackageFiles.scala"
    )
    val packageFolder = vscode.Uri.joinPath(
      extensionUri,
      ".metals/readonly/dependencies/vscode_sjs1_3-sources.jar/typings/vscode/mod"
    )

    vscode.workspace.openTextDocument(documentUri).toFuture.flatMap { document =>
      browsePackageFiles
        .packageFiles(document, "typings/vscode/mod", Seq(extensionUri))
        .map { candidates =>
          assert(
            candidates.exists(uri =>
              uri.path.startsWith(packageFolder.path.stripSuffix("/") + "/") &&
                uri.path.endsWith(".scala")
            ),
            s"No package picker candidates found under ${packageFolder.path}"
          )
        }
    }
  }
}
