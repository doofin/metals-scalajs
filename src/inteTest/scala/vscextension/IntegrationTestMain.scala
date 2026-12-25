package vscextension

import munit.FunSuite

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import typings.vscode.mod as vscode

import com.ecofunctor.vsc.inteTestUtils.MochaTest.*

/** The main entry for integration test, via Mocha framework. Munit tests are also supported but
  * require additional setup
  */
object IntegrationTestMain {
  // VS Code identifies the extension as publisher.name
  val extensionId = "doofin.metals-scalajs"
  val thisExtension =
    vscode.extensions.getExtension[js.Any](extensionId)

  def main(args: Array[String]): Unit = {
    suite("Integration Tests1") { () =>
      test("dummy test") { () => js.Promise.resolve(()) }
    }

    commandsTest1.test1()
    metalsImportSuite.suite1()
    scalaDocActionsTest.registerSuite()
    codeFormatterTest.formatterSuite()
    codeLensTest.lensSuite1()
    workspaceStatusTest.workspaceStatusSuite()
    scalaCommentTest.commentSuite()

    // integration tests for Munit. put your Munit test suites here
    Seq(
      new MetalsMvpSupportSuite,
      new BrowsePackageFilesSuite
    ).foreach(execMunitTests)
  }

  /** Executes the given Munit test suite within a Mocha suite.
    *
    * @param munitSuite
    */
  def execMunitTests(munitSuite: FunSuite): Unit = {
    suite("Munit extension integration") { () =>
      munitSuite.munitTests().foreach { t =>
        test(t.name) { () =>
          t.body().map(_ => ()).toJSPromise
        }
      }
    }
  }

}
