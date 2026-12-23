package vscextension
import scala.scalajs.js
import scala.scalajs.js.Promise

import typings.vscode.mod as vscode
import typings.vscodeLanguageclient.libCommonClientMod.Middleware
import vscode.SymbolKind

import com.ecofunctor.vsc.lspMiddleware.*
import com.ecofunctor.vsc.facade.vsLanguageClient

/** Middleware that filters document symbols to include declarations supported by Scaladoc
  * generation.
  */
object metalsLspMiddleware {

  /** the middleware that filters document symbols and provides hover and definition handlingmethod.
    *
    * @param getClient
    *   the active language client. this is needed since the middleware exists before the client is
    *   fully initialized.
    * @return
    */
  def mMiddleware(
      getClient: () => Option[vsLanguageClient.LanguageClient]
  ): Middleware = {
    val middleware = Middleware()
    val langClient = getClient()

    updateMiddleware(middleware, "provideHover", hoverMiddle(langClient))
    updateMiddleware(middleware, "provideDefinition", getPkgDefinition())

    middleware.documentSymbolsSetup(docSymbolProvider())
  }

  def filter(symbol: vscode.DocumentSymbol): Boolean = {
    val kind = symbol.kind
    kind == SymbolKind.Method || kind == SymbolKind.Function ||
    kind == SymbolKind.Constructor || kind == SymbolKind.Class ||
    kind == SymbolKind.Interface || kind == SymbolKind.Struct ||
    kind == SymbolKind.Enum || kind == SymbolKind.Module ||
    kind == SymbolKind.Namespace || kind == SymbolKind.Object
  }

  /** recursively filters the given array of document symbols, keeping only those that match the
    * criteria defined in the `filter` method.
    *
    * @param symbols
    * @return
    */
  private def filterSymbols(
      symbols: js.Array[vscode.DocumentSymbol]
  ): js.Array[vscode.DocumentSymbol] = {
    val filtered = js.Array[vscode.DocumentSymbol]()
    symbols.iterator.foreach { symbol =>
      val children =
        if (symbol.children == null || js.isUndefined(symbol.children))
          js.Array[vscode.DocumentSymbol]()
        else filterSymbols(symbol.children)

      if (filter(symbol)) {
        symbol.children = children
        filtered.push(symbol)
      } else {
        children.iterator.foreach(filtered.push(_))
      }
    }
    filtered
  }

  /** Provides the hover middleware function that handles hover requests.
    */
  def hoverMiddle(langClient: Option[vsLanguageClient.LanguageClient]) = {
    val provideHoverF: js.Function4[
      vscode.TextDocument,
      vscode.Position,
      vscode.CancellationToken,
      js.Any,
      js.Any
    ] = (document, position, token, next) =>
      langClient match {
        case Some(client) =>
          val codeToProtocol = client.code2ProtocolConverter.asInstanceOf[js.Dynamic]
          val activeRange =
            vscode.window.activeTextEditor.toOption
              .filter(_.selection.contains(position))
              .map(editor =>
                codeToProtocol
                  .applyDynamic("asRange")(editor.selection)
                  .asInstanceOf[js.Any]
              )
              .getOrElse(js.undefined.asInstanceOf[js.Any])
          val params = metalsServer.HoverParams(
            textDocument = codeToProtocol
              .applyDynamic("asTextDocumentIdentifier")(document)
              .asInstanceOf[metalsServer.TextDocumentIdentifier],
            position = codeToProtocol
              .applyDynamic("asPosition")(position)
              .asInstanceOf[metalsServer.Position],
            range = activeRange
          )
          metalsServer.HoverRequest
            .send(client, params, token)
            .`then`[js.Any](
              result =>
                client.protocol2CodeConverter
                  .asInstanceOf[js.Dynamic]
                  .applyDynamic("asHover")(result.asInstanceOf[js.Any])
                  .asInstanceOf[js.Any],
              (_: Any) => null.asInstanceOf[js.Any]
            )
        case None =>
          next
            .asInstanceOf[
              js.Function3[vscode.TextDocument, vscode.Position, vscode.CancellationToken, js.Any]
            ](document, position, token)
            .asInstanceOf[js.Any]
      }
    provideHoverF
  }

  /** when a package definition is requested, this provides a fallback to browse package files.
    */
  def getPkgDefinition() = {
    val definitionFallback: js.Function4[
      vscode.TextDocument,
      vscode.Position,
      vscode.CancellationToken,
      js.Function3[vscode.TextDocument, vscode.Position, vscode.CancellationToken, js.Any],
      js.Any
    ] = (document, position, token, nextF) => {
      val original = nextF(document, position, token)
      Promise.resolve(original).`then`[js.Any] { result =>
        // pass it if the result already contains a definition, else fall back to browsing package files
        val hasDefinition =
          result != null && !js.isUndefined(result) &&
            (!js.Dynamic.global.Array.isArray(result).asInstanceOf[Boolean] ||
              result.asInstanceOf[js.Array[js.Any]].length > 0)
        if (hasDefinition)
          result
        else {
          vscode.window.showInformationMessage("no definition found, browsing package files...")
          browsePackageFiles.definitionFallback(document, position)
        }
      }
    }
    definitionFallback
  }

  def docSymbolProvider() = {
    val filtered: documentSymbolProviderT = (document, token, next) => {
      // must be cast to js function. typings for next is wrong previously
      val nextF =
        next.asInstanceOf[
          js.Function2[vscode.TextDocument, vscode.CancellationToken, providerF]
        ]
      val result = nextF(document, token)

      Promise
        .resolve(result.asInstanceOf[js.Array[vscode.DocumentSymbol]])
        .`then` { symbols =>
          if (symbols == null || js.isUndefined(symbols))
            symbols
          else
            filterSymbols(symbols)
        }
        .asInstanceOf[providerF]
    }
    filtered
  }

  def updateMiddleware(middleware: Middleware, field: String, value: js.Any): Unit = {
    middleware.asInstanceOf[js.Dynamic].updateDynamic(field)(value)
  }

  /** the vscode.DocumentSymbol structure is a tree, where each symbol can have child symbols.
    *
    * @param symbols
    * @return
    */
  def flattenSymbols(symbols: js.Array[vscode.DocumentSymbol]): Set[vscode.DocumentSymbol] = {
    val names = scala.collection.mutable.Set.empty[vscode.DocumentSymbol]

    def collectNames(symbol: vscode.DocumentSymbol): Unit = {
      names += symbol
      if (symbol.children != null && !js.isUndefined(symbol.children)) {
        symbol.children.iterator.foreach(collectNames)
      }
    }
    symbols.iterator.foreach(collectNames)
    names.toSet
  }

}
