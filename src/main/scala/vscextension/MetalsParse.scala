package vscextension

object MetalsParse {
  val DefaultServerVersion = "1.6.9"
  val DefaultJavaVersion = 25
  private val SupportedJavaVersions = Set(17, 21, 25)

  private val JavaVersionPattern =
    """(?i)(?:openjdk|java) version "(?:1\.)?\d+""".r
  private val ServerVersionPattern =
    """\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?""".r
  private val JvmOptionPattern =
    """^-(X[a-zA-Z0-9:]+|D[a-zA-Z0-9._-]+(=[^\s]*)?|XX:[+-]?[a-zA-Z0-9]+(=[a-zA-Z0-9.,]+)?|agentlib:[a-zA-Z0-9]+(=[^\s]*)?|agentpath:[^\s]+(=[^\s]*)?|[a-zA-Z0-9]+)$""".r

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
      .filter(SupportedJavaVersions.contains)
      .toRight(
        s"metals.javaVersion must be one of: ${SupportedJavaVersions.toSeq.sorted.mkString(", ")}."
      )

  def metalsCoordinate(version: String): Either[String, String] =
    if (ServerVersionPattern.matches(version)) {
      Right(s"org.scalameta:metals_2.13:$version")
    } else {
      Left(s"Invalid pinned Metals server version: '$version'.")
    }

  def serverProperties(values: Seq[String]): Either[String, Seq[String]] = {
    val properties = values.iterator
      .map(value => Option(value).fold("")(_.trim))
      .filter(_.nonEmpty)
      .toSeq
    val invalidCount = properties.count(value => !JvmOptionPattern.matches(value))
    if (invalidCount == 0) Right(properties)
    else
      Left(
        s"metals.serverProperties contains $invalidCount invalid JVM option(s). " +
          "Each item must be a single valid JVM option."
      )
  }

  def icons(value: String): Either[String, String] =
    Option(value)
      .filter(Set("vscode", "octicons", "atom", "unicode"))
      .toRight("metals.icons must be one of: vscode, octicons, atom, unicode.")
}
