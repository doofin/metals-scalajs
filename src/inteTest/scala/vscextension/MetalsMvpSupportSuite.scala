package vscextension

import scala.scalajs.js

import munit.FunSuite

class MetalsMvpSupportSuite extends FunSuite {
  test("parses current and legacy Java version output") {
    assertEquals(
      MetalsParse.javaMajorVersion("""openjdk version "25.0.5.1" 2026-11-17"""),
      Some(25)
    )
    assertEquals(
      MetalsParse.javaMajorVersion("""java version "1.8.0_402""""),
      Some(8)
    )
  }

  test("builds a pinned Scala 2.13 server coordinate") {
    assertEquals(
      MetalsParse.metalsCoordinate("1.6.9"),
      Right("org.scalameta:metals_2.13:1.6.9")
    )
    assert(MetalsParse.metalsCoordinate("1.6.9\n--offline").isLeft)
  }

  test("accepts supported Metals Java versions") {
    assertEquals(MetalsParse.requiredJavaVersion("17"), Right(17))
    assertEquals(MetalsParse.requiredJavaVersion("21"), Right(21))
    assertEquals(MetalsParse.requiredJavaVersion("25"), Right(25))
    assert(MetalsParse.requiredJavaVersion("16").isLeft)
  }

  test("merges configured Metals initialization settings") {
    val options = metalsCodeLens
      .genInitOptions(
        metalsServer.compilerOptions(
          completionCommand = "suggest",
          overrideDefFormat = "unicode",
          parameterHintsCommand = "hints"
        ),
        "vscode",
        js.Dynamic.literal(definitionIndexStrategy = "sources")
      )
      .asInstanceOf[js.Dynamic]

    assertEquals(
      options.selectDynamic("definitionIndexStrategy").asInstanceOf[String],
      "sources"
    )
    assertEquals(
      options.selectDynamic("testExplorerProvider").asInstanceOf[Boolean],
      false
    )
  }

  test("validates and trims Metals JVM server properties") {
    assertEquals(
      MetalsParse.serverProperties(
        Seq(" -Dmetals.statistics=all ", "-Xmx2G", "")
      ),
      Right(Seq("-Dmetals.statistics=all", "-Xmx2G"))
    )
    assert(MetalsParse.serverProperties(Seq("-Dproperty=value with spaces")).isLeft)
  }

  test("validates Metals icon styles") {
    assertEquals(MetalsParse.icons("vscode"), Right("vscode"))
    assert(MetalsParse.icons("invalid").isLeft)
  }
}
