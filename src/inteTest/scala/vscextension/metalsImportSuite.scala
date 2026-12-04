package vscextension
import scala.scalajs.js

import typings.vscode.mod as vscode
import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.inteTestUtils.*
import com.ecofunctor.vsc.inteTestUtils.MochaTest.*
import IntegrationTestMain.thisExtension

object metalsImportSuite {
  def suite1() =
    suite("Metals imports integration suite") { () =>
      test("Metals MVP imports fixture1") { () =>
        thisExtension.get
          .activate()
          .`then`((_: js.Any) =>
            vscode.commands
              .executeCommand[js.Array[String]]("metalsMvp.importBuild")
              .`then`({ buildTargets =>
                consoleLog(s"Metals build targets: ${buildTargets.mkString(", ")}")

                assert(
                  buildTargets.length > 0,
                  "Metals did not return any build targets for the fixture"
                )
              })
          )
          .asInstanceOf[js.Thenable[Unit]]
      }

    }

}
