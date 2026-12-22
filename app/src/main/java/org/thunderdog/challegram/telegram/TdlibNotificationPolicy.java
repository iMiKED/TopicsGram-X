package org.thunderdog.challegram.telegram;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per TDLib instance. Null means the link is unknown, zero means confirmed unlinked. */
final class TdlibNotificationPolicy {
  private final Map<Long, Long> links = new HashMap<>();
  private static final class Lookup {
    final long started;
    Lookup (long started) {
      this.started = started;
    }
  }

  private final Map<Long, Lookup> lookups = new HashMap<>();
  private final Map<Long, TdApi.GetCommunityFullInfo> requests = new HashMap<>();
  // Only for a query with no matching update, or null until fresh data after access loss.
  private final Map<Long, TdApi.ChatNotificationSettings> overrides = new HashMap<>();

  synchronized void clear () {
    links.clear();
    lookups.clear();
    requests.clear();
    overrides.clear();
  }

  interface LinkSource {
    @Nullable Long read ();
  }

  @Nullable Long resolveLink (long chatId, long now, LinkSource source) {
    // The cache getters themselves enqueue a request on a miss. Throttle failed lookups
    // until another notification needs this chat; never hold our lock across TDLib calls.
    final Lookup ticket = new Lookup(now);
    synchronized (this) {
      Lookup previous = lookups.get(chatId);
      if (links.containsKey(chatId) || previous != null && now - previous.started < 30_000L) {
        return links.get(chatId);
      }
      lookups.put(chatId, ticket);
    }
    Long cached = source.read();
    synchronized (this) {
      if (cached != null && lookups.get(chatId) == ticket) {
        updateLink(chatId, cached);
      }
      return links.get(chatId);
    }
  }

  synchronized void accessLost (long id) {
    requests.remove(id);
    overrides.put(id, null);
  }

  synchronized void fullUpdated (long id) {
    requests.remove(id);
    overrides.remove(id);
  }

  synchronized @Nullable TdApi.ChatNotificationSettings settings (long id, @Nullable TdApi.CommunityFullInfo cached) {
    return overrides.containsKey(id) ? overrides.get(id) : cached != null ? cached.notificationSettings : null;
  }

  synchronized @Nullable TdApi.GetCommunityFullInfo beginRequest (long id) {
    if (requests.containsKey(id) || overrides.get(id) != null) {
      return null;
    }
    TdApi.GetCommunityFullInfo request = new TdApi.GetCommunityFullInfo(id);
    requests.put(id, request);
    return request;
  }

  synchronized boolean finishRequest (TdApi.GetCommunityFullInfo request, TdApi.Object result) {
    long id = request.communityId;
    if (requests.get(id) != request) {
      return false;
    }
    requests.remove(id);
    if (!(result instanceof TdApi.CommunityFullInfo)) {
      return false;
    }
    overrides.put(id, ((TdApi.CommunityFullInfo) result).notificationSettings);
    return true;
  }

  synchronized boolean updateLink (long chatId, long communityId) {
    lookups.remove(chatId);
    Long previous = links.put(chatId, communityId);
    return previous == null || previous != communityId;
  }

  synchronized @Nullable Long link (long chatId) {
    return links.get(chatId);
  }

  synchronized List<Long> linkedChats (long communityId) {
    List<Long> result = new ArrayList<>();
    for (Map.Entry<Long, Long> entry : links.entrySet()) {
      if (entry.getValue() == communityId) {
        result.add(entry.getKey());
      }
    }
    return result;
  }

  /** Null is a privacy hold, not a user-selected "off" default. */
  static @Nullable Boolean previewDefault (boolean secret, @Nullable Long link,
                                           @Nullable TdApi.ChatNotificationSettings community,
                                           @Nullable TdApi.ScopeNotificationSettings scope) {
    if (secret) {
      return false;
    }
    if (link == null || link != 0 && community == null) {
      return null;
    }
    if (link != 0 && !community.useDefaultShowPreview) {
      return community.showPreview;
    }
    return scope != null ? scope.showPreview : null;
  }

  /** Overlay cloud defaults on a copy. Never write these back to a category or Android channel. */
  static @Nullable TdApi.ScopeNotificationSettings defaults (
    @Nullable TdApi.ScopeNotificationSettings scope, @Nullable TdApi.ChatNotificationSettings community
  ) {
    if (scope == null || community == null) {
      return scope;
    }
    return new TdApi.ScopeNotificationSettings(
      community.useDefaultMuteFor ? scope.muteFor : community.muteFor,
      community.useDefaultSound ? scope.soundId : community.soundId,
      community.useDefaultShowPreview ? scope.showPreview : community.showPreview,
      community.useDefaultMuteStories && scope.useDefaultMuteStories,
      community.useDefaultMuteStories ? scope.muteStories : community.muteStories,
      community.useDefaultStorySound ? scope.storySoundId : community.storySoundId,
      community.useDefaultShowStoryPoster ? scope.showStoryPoster : community.showStoryPoster,
      community.useDefaultDisablePinnedMessageNotifications ?
        scope.disablePinnedMessageNotifications : community.disablePinnedMessageNotifications,
      community.useDefaultDisableMentionNotifications ?
        scope.disableMentionNotifications : community.disableMentionNotifications
    );
  }
}
