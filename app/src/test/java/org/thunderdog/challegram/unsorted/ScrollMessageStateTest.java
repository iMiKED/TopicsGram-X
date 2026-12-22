/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.unsorted;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;
import org.thunderdog.challegram.unsorted.Settings.MessageState;

import java.lang.reflect.Method;

import static org.junit.Assert.*;

public class ScrollMessageStateTest {
  @Test public void expandedQuoteAndReturnStackSurviveAcknowledgement () throws Exception {
    // Exercise the actual on-disk codec without opening Settings or an account database.
    Method encode = MessageState.class.getDeclaredMethod("toByteArray", MessageState[].class);
    Method replace = MessageState.class.getDeclaredMethod("replaceMessageId", byte[].class, long.class, long.class);
    Method decode = MessageState.class.getDeclaredMethod("fromByteArray", byte[].class);
    encode.setAccessible(true);
    replace.setAccessible(true);
    decode.setAccessible(true);
    TdApi.MessageTopic topic = new TdApi.MessageTopicForum(17);
    MessageState pending = new MessageState(-42L, 7, -13, new int[] {3, MessageState.BLOCK_ON}, new int[] {-20, 32, 52});
    MessageState other = new MessageState(43L, 1, 0, null, null);
    for (String field : new String[] {"_states", "_stack_states"}) {
      String key = ScrollStateKey.key(field, 2, -100, topic);
      assertEquals(field, ScrollStateKey.field(key, 2, -100));
      byte[] original = (byte[]) encode.invoke(null, (Object) new MessageState[] {pending, other});
      byte[] changed = (byte[]) replace.invoke(null, original, -42L, 1000L);
      assertNotNull(changed);
      assertEquals(field, ScrollStateKey.field(key, 2, -100, topic));
      assertNull(ScrollStateKey.field(key, 2, -100, null));
      MessageState[] restored = (MessageState[]) decode.invoke(null, changed);
      assertNull(MessageState.find(restored, -42L));
      assertNotNull(MessageState.find(restored, 43L));
      MessageState sent = MessageState.find(restored, 1000L);
      assertNotNull(sent);
      assertEquals(pending.editDate, sent.editDate);
      assertEquals(pending.offsetPixels, sent.offsetPixels);
      assertArrayEquals(pending.blocks, sent.blocks);
      assertArrayEquals(pending.resize, sent.resize);
      assertNull(replace.invoke(null, changed, -42L, 2000L));
    }
  }
}
