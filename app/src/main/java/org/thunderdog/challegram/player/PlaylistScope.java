/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.player;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.data.TD;

import tgx.td.Td;

/** Both history pages and live additions must stay in the same autoplay scope. */
final class PlaylistScope {
  private PlaylistScope () { }

  static boolean accepts (long chatId, @Nullable TdApi.MessageTopic topic, @Nullable TdApi.Message message) {
    return message != null && message.chatId == chatId && Td.matchesTopic(message.topicId, topic) &&
      !TD.isSelfDestructTypeImmediately(message);
  }
}
