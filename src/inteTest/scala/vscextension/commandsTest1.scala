package vscextension
import scala.scalajs.js

import typings.vscode.mod as vscode
import com.ecofunctor.vsc.facade.vscodeUtils.*
import com.ecofunctor.vsc.inteTestUtils.*
import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

import IntegrationTestMain.thisExtension

/** The main entry for integration test, via Mocha framework. Munit tests are also supported but
  * require additional setup
  */
object commandsTest1 {
  def test1(): Unit = {
    suite("mocha scala.js integration suite") { () =>
      test("mocha test 1: hello world command exists") { () =>
        thisExtension.get
          .activate()
          .`then`((_: js.Any) =>
            vscode.commands
              .getCommands()
              .`then`((commands: js.Array[String]) => {
                consoleLog(
                  s"Hello World command registered: ${commands.contains("extension.helloWorld")}"
                )
                assert(
                  commands.contains("extension.helloWorld"),
                  "Hello World command was not registered"
                )
                println("Test completed for example test 2 with print statement")
              })
          )
          .asInstanceOf[js.Thenable[Unit]]
      }

      test("Metals MVP imports the fixture build") { () =>
        thisExtension.get.activate().`then`((_: js.Any) =>
          vscode.commands
            .executeCommand[js.Any]("metalsMvp.importBuild")
            .`then`((result: js.Any) => {
              val buildTargets = result.asInstanceOf[js.Array[String]]
              assert(
                buildTargets.length > 0,
                "Metals did not return any build targets for the fixture"
              )
            })
        ).asInstanceOf[js.Thenable[Unit]]
      }
    }

  }

}
