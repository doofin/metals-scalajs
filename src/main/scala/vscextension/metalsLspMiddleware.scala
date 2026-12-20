package vscextension
import scala.scalajs.js
import scala.scalajs.js.Promise

import typings.vscode.mod as vscode
import typings.vscodeLanguageclient.libCommonClientMod.Middleware
import vscode.SymbolKind

import com.ecofunctor.vsc.lspMiddleware.*

/** Middleware that filters document symbols to include declarations supported by Scaladoc
  * generation.
  */
object metalsLspMiddleware {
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

  /** the middleware that filters document symbols based on the criteria defined in the `filter`
    * method.
    *
    * @return
    */
  def filterSymbolMiddleware(): Middleware = {
    val middleware = Middleware()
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
    middleware.documentSymbolsSetup(filtered)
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
