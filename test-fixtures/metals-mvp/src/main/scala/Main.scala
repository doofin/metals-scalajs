object Main {
  
  val v1 = "string1"
  val v2 = "string2"

  def greeting: String =
    "Hello from the Metals MVP fixture"

  def main(args: Array[String]): Unit = {
    println(greeting)
    println(v1)
  }

  object obj1 {}
  class cls1 {}
  def run = {
    new cls1()
  }

}
