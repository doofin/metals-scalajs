package vscextension

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*

import typings.vscode.mod as vscode

import com.ecofunctor.vsc.facade.vscodeUtils.*

object scalaDocActions {
  private val actionTitle = "Generate brief Scaladoc"

  def register(context: vscode.ExtensionContext): Unit = {
    val provideCodeActions: js.Function4[
      vscode.TextDocument,
      vscode.Selection,
      vscode.CodeActionContext,
      vscode.CancellationToken,
      js.Promise[js.Array[vscode.CodeAction]]
    ] = (document, range, _, _) =>
      vscode.commands
        .executeCommand[js.Array[vscode.DocumentSymbol]](
          "vscode.executeDocumentSymbolProvider",
          document.uri
        )
        .toFuture
        .map { symbols =>
          symbolAt(symbols, range.start) match {
            case Some(symbol) if !hasDocAbove(document, declarationLine(symbol)) =>
              js.Array(createDocAction(document, symbol))
            case _ => js.Array()
          }
        }
        .toJSPromise

    val provider = js.Dynamic
      .literal(provideCodeActions = provideCodeActions)
      .asInstanceOf[vscode.CodeActionProvider[vscode.CodeAction]]

    val registration = vscode.languages.registerCodeActionsProvider(
      selector = "scala",
      provider = provider,
      metadata = vscode
        .CodeActionProviderMetadata()
        .setProvidedCodeActionKinds(js.Array(vscode.CodeActionKind.Refactor))
    )
    context.pushDisposable(registration)
  }

  private val documentableKinds = Set(
    vscode.SymbolKind.Method,
    vscode.SymbolKind.Function,
    vscode.SymbolKind.Constructor,
    vscode.SymbolKind.Class,
    vscode.SymbolKind.Interface,
    vscode.SymbolKind.Struct,
    vscode.SymbolKind.Enum,
    vscode.SymbolKind.Module,
    vscode.SymbolKind.Namespace,
    vscode.SymbolKind.Object
  ).map(_.asInstanceOf[Double].toInt)

  private def symbolAt(
      symbols: js.Array[vscode.DocumentSymbol],
      position: vscode.Position
  ): Option[vscode.DocumentSymbol] =
    flattenSymbols(symbols)
      .filter { symbol =>
        val symbolRange = symbol.range
        documentableKinds.contains(symbol.kind.asInstanceOf[Double].toInt) &&
        position.line.toInt >= symbolRange.start.line.toInt &&
        position.line.toInt <= symbolRange.end.line.toInt
      }
      .sortBy(symbol => symbol.range.end.line.toInt - symbol.range.start.line.toInt)
      .headOption

  private def flattenSymbols(symbols: js.Array[vscode.DocumentSymbol]): Seq[vscode.DocumentSymbol] =
    symbols.iterator.toSeq.flatMap { symbol =>
      val children = symbol.children
      val nested =
        if (js.Dynamic.global.Array.isArray(children).asInstanceOf[Boolean])
          flattenSymbols(children)
        else Seq.empty
      symbol +: nested
    }

  private def declarationLine(symbol: vscode.DocumentSymbol): Int = {
    val selectionRange = symbol.selectionRange
    if (js.typeOf(selectionRange) != "undefined") selectionRange.start.line.toInt
    else symbol.range.start.line.toInt
  }

  private def hasDocAbove(document: vscode.TextDocument, line: Int): Boolean =
    (line - 1 to 0 by -1).iterator
      .map(index => document.lineAt(index).text.trim)
      .find(_.nonEmpty)
      .exists(text => text.startsWith("///") || text.endsWith("*/"))

  private def createDocAction(
      document: vscode.TextDocument,
      symbol: vscode.DocumentSymbol
  ): vscode.CodeAction = {
    val line = declarationLine(symbol)
    val lineText = document.lineAt(line).text
    val indentation = lineText.takeWhile(character => character == ' ' || character == '\t')
    val newline = if (document.getText().contains("\r\n")) "\r\n" else "\n"
    val docstring = s"$indentation/**$newline$indentation * $newline$indentation */$newline"
    val edit = new vscode.WorkspaceEdit()
    edit.insert(document.uri, new vscode.Position(line, 0), docstring)

    val action = new vscode.CodeAction(actionTitle, vscode.CodeActionKind.Refactor)
    action.edit = edit
    action
  }
}
