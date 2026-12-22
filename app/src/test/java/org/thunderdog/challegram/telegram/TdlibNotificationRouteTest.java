package org.thunderdog.challegram.telegram;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class TdlibNotificationRouteTest {
  private static TdApi.Message message (long chatId, long id, int topicId) {
    TdApi.Message result = new TdApi.Message();
    result.chatId = chatId;
    result.id = id;
    result.topicId = topicId == 0 ? null : new TdApi.MessageTopicForum(topicId);
    return result;
  }

  private static final class FakeActivities implements TdlibNotificationRoute.IntentFactory<String> {
    final Map<String, TdlibNotificationRoute> posted = new HashMap<>();

    @Override public String create (int notificationId, int accountId, long localChatId,
                                    long messageId, TdApi.MessageTopic topic) {
      // Like Intent.filterEquals, this key deliberately ignores extras.
      String key = notificationId + ":" + accountId + ":" + localChatId;
      posted.put(key, new TdlibNotificationRoute(localChatId, messageId, topic));
      return key;
    }
  }

  @Test public void concurrentTopicsAndAccountsOnlyUpdateTheSameNotification () {
    FakeActivities tokens = new FakeActivities();
    TdlibNotificationRoute a = new TdlibNotificationRoute(99, 123, new TdApi.MessageTopicForum(7));
    TdlibNotificationRoute b = new TdlibNotificationRoute(99, 456, new TdApi.MessageTopicForum(8));
    String first = a.contentIntent(11, 0, id -> 1, tokens);
    String second = b.contentIntent(12, 0, id -> 1, tokens);
    String other = b.contentIntent(11, 1, id -> 1, tokens);
    assertEquals(7, ((TdApi.MessageTopicForum) tokens.posted.get(first).topic).forumTopicId);
    assertEquals(8, ((TdApi.MessageTopicForum) tokens.posted.get(second).topic).forumTopicId);
    assertEquals(second, a.contentIntent(12, 0, id -> 1, tokens));
    assertEquals(3, tokens.posted.size());
    assertEquals(123, tokens.posted.get(second).messageId);
    assertEquals(456, tokens.posted.get(other).messageId);
    assertEquals(7, ((TdApi.MessageTopicForum) tokens.posted.get(second).topic).forumTopicId);
  }

  @Test public void singleChatMixedOrUnknownTopicsDoNotLeakAnAnchor () {
    TdlibNotificationRoute.Summary summary = new TdlibNotificationRoute.Summary();
    summary.include(99, message(99, 123, 7));
    summary.include(99, message(99, 456, 7));
    assertEquals(7, ((TdApi.MessageTopicForum) summary.target(456, true).topic).forumTopicId);
    assertEquals(456, summary.target(456, true).messageId);
    summary.include(99, message(99, 789, 8));
    assertEquals(99, summary.target(789, true).chatId);
    assertNull(summary.target(789, true).topic);
    assertEquals(0, summary.target(789, true).messageId);

    summary = new TdlibNotificationRoute.Summary();
    summary.include(99, null);
    summary.include(99, message(99, 123, 7));
    assertNull(summary.target(123, true).topic);
    assertEquals(0, summary.target(123, true).messageId);
  }

  @Test public void multiChatOpensAccountMainWithoutLookingUpZero () {
    TdlibNotificationRoute.Summary summary = new TdlibNotificationRoute.Summary();
    summary.include(99, message(99, 123, 7));
    summary.include(88, message(88, 456, 7));
    summary.include(99, message(99, 789, 7));
    TdlibNotificationRoute route = summary.target(789, true);
    assertNull(route.topic);
    assertEquals(0, route.messageId);
    assertEquals("12:2:0", route.contentIntent(12, 2, id -> {
      throw new AssertionError("Unexpected local chat lookup");
    }, new FakeActivities()));
  }

  @Test public void refusedTokenAndMissingLocalIdNeverFallBackToMain () {
    TdlibNotificationRoute route = new TdlibNotificationRoute(99, 123, null);
    assertNull(route.contentIntent(12, 0, id -> 1, (n, a, l, m, t) -> null));
    FakeActivities tokens = new FakeActivities();
    assertNull(route.contentIntent(12, 0, id -> 0, tokens));
    assertTrue(tokens.posted.isEmpty());
  }

  @Test public void coldMentionReadDoesNotBorrowTheLatestTopic () {
    long[] ids = {123, 456};
    TdApi.Message[] messages = {message(99, 123, 7), message(99, 456, 1)};
    assertArrayEquals(new int[] {7, 1}, TdlibNotificationRoute.mentionTopics(99, ids, messages));
    assertNull(TdlibNotificationRoute.mentionTopics(88, ids, messages));
    assertNull(TdlibNotificationRoute.mentionTopics(99, new long[] {456, 123}, messages));
    messages[0] = null;
    assertNull(TdlibNotificationRoute.mentionTopics(99, ids, messages));
    messages[0] = message(99, 123, 0);
    assertNull(TdlibNotificationRoute.mentionTopics(99, ids, messages));
  }

  @Test public void pushLookupRequiresExactMessageAndRealForumTopicIncludingGeneral () {
    assertTrue(TdlibNotificationRoute.matchesReply(99, 123, message(99, 123, 7), false));
    assertTrue(TdlibNotificationRoute.matchesReply(99, 123, message(99, 123, 1), false));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, message(99, 123, -1), false));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, message(88, 123, 7), false));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, message(99, 456, 7), false));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, null, false));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, null, true));
    assertFalse(TdlibNotificationRoute.matchesReply(99, 123, message(99, 123, 0), false));
    assertTrue(TdlibNotificationRoute.matchesReply(99, 123, message(99, 123, 0), true));
  }
}
