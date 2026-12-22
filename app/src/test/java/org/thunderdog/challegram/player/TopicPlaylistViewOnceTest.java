/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.player;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;

import static org.junit.Assert.*;

public class TopicPlaylistViewOnceTest {
  @Test public void restrictAutoplayToOrdinaryMessagesInTheRequestedTopic () {
    TdApi.MessageTopicForum selected = new TdApi.MessageTopicForum(23);
    TdApi.Message message = new TdApi.Message();
    message.chatId = 42;
    message.topicId = new TdApi.MessageTopicForum(23);
    assertFalse(PlaylistScope.accepts(42, selected, null));
    assertTrue(PlaylistScope.accepts(42, selected, message));
    assertFalse(PlaylistScope.accepts(43, selected, message));
    assertFalse(PlaylistScope.accepts(42, new TdApi.MessageTopicForum(24), message));
    message.selfDestructType = new TdApi.MessageSelfDestructTypeImmediately();
    assertFalse(PlaylistScope.accepts(42, selected, message));
    message.topicId = null;
    assertFalse(PlaylistScope.accepts(42, null, message));
    message.selfDestructType = null;
    assertTrue(PlaylistScope.accepts(42, null, message));
  }
}
