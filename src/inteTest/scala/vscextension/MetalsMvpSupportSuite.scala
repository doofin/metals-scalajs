package vscextension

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

  test("requires the configured Java minimum to be at least 17") {
    assertEquals(MetalsParse.requiredJavaVersion("17"), Right(17))
    assertEquals(MetalsParse.requiredJavaVersion("25"), Right(25))
    assert(MetalsParse.requiredJavaVersion("11").isLeft)
    assert(MetalsParse.requiredJavaVersion("not-a-version").isLeft)
  }

  test("builds a pinned Scala 2.13 server coordinate") {
    assertEquals(
      MetalsParse.metalsCoordinate("1.6.9"),
      Right("org.scalameta:metals_2.13:1.6.9")
    )
    assert(MetalsParse.metalsCoordinate("1.6.9\n--offline").isLeft)
  }
}
