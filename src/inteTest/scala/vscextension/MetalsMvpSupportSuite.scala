package vscextension

import munit.FunSuite

class MetalsMvpSupportSuite extends FunSuite {
  test("parses current and legacy Java version output") {
    assertEquals(
      MetalsMvpSupport.javaMajorVersion("""openjdk version "25.0.5.1" 2026-11-17"""),
      Some(25)
    )
    assertEquals(
      MetalsMvpSupport.javaMajorVersion("""java version "1.8.0_402""""),
      Some(8)
    )
  }

  test("requires the configured Java minimum to be at least 17") {
    assertEquals(MetalsMvpSupport.requiredJavaVersion("17"), Right(17))
    assertEquals(MetalsMvpSupport.requiredJavaVersion("25"), Right(25))
    assert(MetalsMvpSupport.requiredJavaVersion("11").isLeft)
    assert(MetalsMvpSupport.requiredJavaVersion("not-a-version").isLeft)
  }

  test("builds a pinned Scala 2.13 server coordinate") {
    assertEquals(
      MetalsMvpSupport.metalsCoordinate("1.6.9"),
      Right("org.scalameta:metals_2.13:1.6.9")
    )
    assert(MetalsMvpSupport.metalsCoordinate("1.6.9\n--offline").isLeft)
  }
}
