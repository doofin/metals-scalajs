package vscextension

object MetalsParse {
  val DefaultServerVersion = "1.6.9"
  val DefaultJavaVersion = 25

  private val JavaVersionPattern =
    """(?i)(?:openjdk|java) version "(?:1\.)?\d+""".r
  private val ServerVersionPattern =
    """\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?""".r

  def javaMajorVersion(output: String): Option[Int] =
    JavaVersionPattern.findFirstMatchIn(output).flatMap { version =>
      val token = version.matched.split("\"").lastOption.getOrElse("")
      val digits = token.stripPrefix("1.").iterator.takeWhile(_.isDigit).mkString
      try Some(java.lang.Integer.parseInt(digits))
      catch {
        case _: NumberFormatException => None
      }
    }

  def requiredJavaVersion(value: String): Either[String, Int] =
    value.toIntOption
      .filter(_ >= DefaultJavaVersion)
      .toRight(
        s"metals.javaVersion must be an integer of at least $DefaultJavaVersion."
      )

  def metalsCoordinate(version: String): Either[String, String] =
    if (ServerVersionPattern.matches(version)) {
      Right(s"org.scalameta:metals_2.13:$version")
    } else {
      Left(s"Invalid pinned Metals server version: '$version'.")
    }
}
