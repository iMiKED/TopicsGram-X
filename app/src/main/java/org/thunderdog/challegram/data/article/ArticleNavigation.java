/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.data.article;

import org.drinkless.tdlib.TdApi;
import java.util.ArrayList;
import java.util.WeakHashMap;

/** Opens only the enclosing details on a display copy, keeping the saved document unchanged. */
public final class ArticleNavigation {
  private ArticleNavigation () { }

  // The parser is rebuilt after every details click. Retain the same visual
  // wrapper for that display copy only; never put it in the serialized tree.
  private static final WeakHashMap<TdApi.PageBlockExpandableBlockQuote, TdApi.PageBlockDetails> quoteRows = new WeakHashMap<>();

  public static synchronized TdApi.PageBlockDetails quoteDetails (TdApi.PageBlockExpandableBlockQuote quote) {
    if (quote.blocks == null || quote.blocks.length == 0 ||
        quote.blocks.length == 1 && quote.blocks[0] instanceof TdApi.PageBlockParagraph) return null;
    TdApi.PageBlockDetails details = quoteRows.get(quote);
    if (details == null) {
      TdApi.PageBlockBlockQuote body = new TdApi.PageBlockBlockQuote(quote.blocks, quote.credit);
      details = new TdApi.PageBlockDetails(new TdApi.RichTextPlain(""), new TdApi.PageBlock[] {body}, false);
      quoteRows.put(quote, details);
    }
    return details;
  }

  public static boolean revealAnchor (TdApi.RichMessage display, String name) {
    if (name == null) return false;
    ArrayList<TdApi.PageBlockDetails> parents = new ArrayList<>();
    ArrayList<Integer> depths = new ArrayList<>();
    boolean[] found = {false};
    ArticleCodec.visit(display, (value, depth) -> {
      if (found[0]) return;
      while (!depths.isEmpty() && depths.get(depths.size() - 1) >= depth) {
        depths.remove(depths.size() - 1); parents.remove(parents.size() - 1);
      }
      TdApi.PageBlockDetails details = value instanceof TdApi.PageBlockDetails ? (TdApi.PageBlockDetails) value :
        value instanceof TdApi.PageBlockExpandableBlockQuote ? quoteDetails((TdApi.PageBlockExpandableBlockQuote) value) : null;
      if (details != null) {
        parents.add(details); depths.add(depth);
      }
      String anchor = value instanceof TdApi.PageBlockAnchor ? ((TdApi.PageBlockAnchor) value).name : value instanceof TdApi.RichTextAnchor ? ((TdApi.RichTextAnchor) value).name : null;
      if (name.equals(anchor)) {
        found[0] = true;
        for (TdApi.PageBlockDetails parent : parents) parent.isOpen = true;
      }
    });
    return found[0];
  }
}
