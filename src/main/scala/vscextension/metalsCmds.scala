package vscextension

/** VS Code commands for the Metals extension. Shall be in sync with the commands defined in
  * package.json
  */
object metalsCmds {
  val prefix = "metalsScala."
  val ImportBuild = prefix + "importBuild"
  val ShowProjectInfoCommand = prefix + "showProjectInfo"
  val BrowsePackageFilesCommand = prefix + "browsePackageFiles"
  val RecompileWorkspaceCommand = "metals.compile-clean"
  val ResetWorkspaceCommand = "metals.reset-workspace"
}
