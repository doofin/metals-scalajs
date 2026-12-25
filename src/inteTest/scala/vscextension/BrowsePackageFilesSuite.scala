package vscextension

import munit.FunSuite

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
}
