package org.thunderdog.challegram.telegram;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;

/** A content target, independent of the action's reply target and its read scope. */
final class TdlibNotificationRoute {
  final long chatId;
  final long messageId;
  final TdApi.MessageTopic topic;

  TdlibNotificationRoute (long chatId, long messageId, @Nullable TdApi.MessageTopic topic) {
    this.chatId = chatId;
    this.messageId = messageId;
    this.topic = topic;
  }

  interface LocalChatId {
    long resolve (long chatId);
  }

  interface IntentFactory<T> {
    @Nullable T create (int notificationId, int accountId, long localChatId, long messageId,
                        @Nullable TdApi.MessageTopic topic);
  }

  <T> @Nullable T contentIntent (int notificationId, int accountId, LocalChatId ids, IntentFactory<T> factory) {
    long localChatId = chatId == 0 ? 0 : ids.resolve(chatId);
    if (chatId != 0 && localChatId == 0) {
      return null;
    }
    return factory.create(notificationId, accountId, localChatId, messageId, topic);
  }

  static boolean matchesReply (long chatId, long messageId, @Nullable TdApi.Message message, boolean knownNonForum) {
    if (message == null || message.chatId != chatId || message.id != messageId) {
      return false;
    }
    if (message.topicId instanceof TdApi.MessageTopicForum) {
      return ((TdApi.MessageTopicForum) message.topicId).forumTopicId > 0;
    }
    return knownNonForum && message.topicId == null;
  }

  static @Nullable int[] mentionTopics (long chatId, long[] messageIds, @Nullable TdApi.Message[] messages) {
    if (messageIds.length == 0 || messages == null || messages.length != messageIds.length) {
      return null;
    }
    int[] topics = new int[messages.length];
    for (int i = 0; i < messages.length; i++) {
      if (!matchesReply(chatId, messageIds[i], messages[i], false)) {
        return null;
      }
      topics[i] = ((TdApi.MessageTopicForum) messages[i].topicId).forumTopicId;
    }
    return topics;
  }

  static final class Summary {
    private long chatId;
    private boolean multipleChats;
    private boolean ambiguousTopic;
    private TdApi.MessageTopicForum topic;

    void include (long chatId, @Nullable TdApi.Message message) {
      multipleChats |= this.chatId != 0 && this.chatId != chatId;
      this.chatId = chatId;
      if (message == null || message.chatId != chatId ||
        !(message.topicId instanceof TdApi.MessageTopicForum)) {
        ambiguousTopic = true;
        return;
      }
      TdApi.MessageTopicForum next = (TdApi.MessageTopicForum) message.topicId;
      ambiguousTopic |= next.forumTopicId <= 0 || topic != null && topic.forumTopicId != next.forumTopicId;
      topic = next;
    }

    long singleChatId () {
      return multipleChats ? 0 : chatId;
    }

    TdlibNotificationRoute target (long messageId, boolean isForum) {
      if (singleChatId() == 0) {
        return new TdlibNotificationRoute(0, 0, null);
      }
      // A message anchor can resolve a topic on its own. Drop both on mixed/unknown forums.
      if (ambiguousTopic && (isForum || topic != null)) {
        return new TdlibNotificationRoute(chatId, 0, null);
      }
      return new TdlibNotificationRoute(chatId, messageId, topic);
    }
  }
}
