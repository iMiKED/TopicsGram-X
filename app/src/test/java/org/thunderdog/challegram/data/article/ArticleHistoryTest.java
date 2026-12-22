/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.data.article;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class ArticleHistoryTest {
  private static ArticleDocument document (String value) {
    return new ArticleDocument(new TdApi.InputRichMessage(
      new TdApi.RichMessageSourceBlocks(new TdApi.InputPageBlock[] {
        new TdApi.InputPageBlockParagraph(new TdApi.RichTextPlain(value))
      }), false, true));
  }

  private static ArticleDocument sized (int size, char fill) {
    char[] text = new char[size - document("").serializedSize()];
    Arrays.fill(text, fill);
    ArticleDocument result = document(new String(text));
    assertEquals(size, result.serializedSize());
    return result;
  }

  @Test public void savingStillDetachesTheSnapshot () {
    ArticleDocument doc = document("Тема 🎞️");
    byte[] first = doc.save();
    assertEquals(first.length, doc.serializedSize());
    byte[] second = doc.save();
    first[0] ^= 1;
    assertArrayEquals(second, doc.save());
    assertFalse(Arrays.equals(first, second));
  }

  @Test public void duplicateDoesNotDiscardRedoAndBranchReclaimsBytes () {
    ArticleDocument a = sized(3 << 20, 'a');
    ArticleDocument b = sized(5 << 20, 'b');
    ArticleHistory history = new ArticleHistory(a);
    history.rememberSelection(7, 1, 2, 3);
    assertTrue(history.push(b));
    assertSame(a, history.undo());
    assertFalse(history.push(a));
    assertSame(b, history.redo());
    history.undo();
    assertTrue(history.push(sized(5 << 20, 'c')));
    assertFalse(history.canRedo());
    assertSame(a, history.undo());
    assertArrayEquals(new int[] {7, 1, 2, 3}, history.selection());
    history.redo();
    history.push(document("x"));
    history.undo();
    assertFalse(history.canUndo());
  }

  @Test public void onlyTheLastSixtyFourSnapshotsAreRetained () {
    ArticleHistory history = new ArticleHistory(document("0"));
    for (int i = 1; i <= 64; i++) {
      assertTrue(history.push(document(Integer.toString(i))));
    }
    for (int i = 63; i >= 1; i--) {
      assertEquals(document(Integer.toString(i)), history.undo());
    }
    assertFalse(history.canUndo());
  }
}
