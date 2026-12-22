package org.thunderdog.challegram.telegram;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.*;

public class TdlibNotificationPolicyTest {
  private static TdApi.ScopeNotificationSettings scope () {
    return new TdApi.ScopeNotificationSettings(0, 42, true, true, false, 12, true, false, false);
  }

  private static TdApi.ChatNotificationSettings inherit () {
    return new TdApi.ChatNotificationSettings(true, 13, true, 0, true, false, true, true,
      true, 0, true, false, true, true, true, true);
  }

  @Test public void linkedUnknownIsNotUnlinkedOrAnExplicitOff () {
    assertEquals(Boolean.TRUE, TdlibNotificationPolicy.previewDefault(false, 0L, null, scope()));
    assertNull(TdlibNotificationPolicy.previewDefault(false, null, null, scope()));
    assertNull(TdlibNotificationPolicy.previewDefault(false, 11L, null, scope()));
    assertEquals(Boolean.FALSE, TdlibNotificationPolicy.previewDefault(true, 0L, null, scope()));
    TdApi.ChatNotificationSettings community = inherit();
    assertEquals(Boolean.TRUE, TdlibNotificationPolicy.previewDefault(false, 11L, community, scope()));
    community.useDefaultShowPreview = false;
    assertEquals(Boolean.FALSE, TdlibNotificationPolicy.previewDefault(false, 11L, community, scope()));
    community.showPreview = true;
    assertEquals(Boolean.TRUE, TdlibNotificationPolicy.previewDefault(false, 11L, community, null));
    assertEquals(Boolean.FALSE, TdlibNotificationPolicy.previewDefault(true, 11L, community, scope()));
  }

  @Test public void defaultsArePerFieldAndDoNotModifyCategoryOrOtherChats () {
    TdApi.ScopeNotificationSettings scope = scope();
    TdApi.ChatNotificationSettings community = inherit();
    community.useDefaultMuteFor = false;
    community.useDefaultDisableMentionNotifications = false;
    TdApi.ScopeNotificationSettings merged = TdlibNotificationPolicy.defaults(scope, community);
    assertEquals(13, merged.muteFor);
    assertEquals(42, merged.soundId);
    assertTrue(merged.showPreview);
    assertTrue(merged.disableMentionNotifications);
    assertFalse(merged.disablePinnedMessageNotifications);
    assertEquals(0, scope.muteFor);
    assertFalse(scope.disableMentionNotifications);
    community.useDefaultSound = false;
    community.useDefaultShowPreview = false;
    community.useDefaultDisablePinnedMessageNotifications = false;
    merged = TdlibNotificationPolicy.defaults(scope, community);
    assertEquals(0, merged.soundId);
    assertFalse(merged.showPreview);
    assertTrue(merged.disablePinnedMessageNotifications);
    assertEquals(42, scope.soundId);
    assertTrue(scope.showPreview);
  }

  @Test public void newScopeAfterOfflineExpiryOnlyUnmutesInheritedChats () {
    TdApi.ScopeNotificationSettings old = scope();
    old.muteFor = 90;
    TdApi.ChatNotificationSettings community = inherit();
    assertEquals(90, TdlibNotificationPolicy.defaults(old, community).muteFor);
    assertEquals(0, TdlibNotificationPolicy.defaults(scope(), community).muteFor);
    community.useDefaultMuteFor = false;
    assertEquals(13, TdlibNotificationPolicy.defaults(scope(), community).muteFor);
  }

  @Test public void relinkUnlinkAndRestartDoNotRefreshTheWrongChatOrAccount () {
    TdlibNotificationPolicy first = new TdlibNotificationPolicy();
    TdlibNotificationPolicy second = new TdlibNotificationPolicy();
    assertNull(first.link(123));
    assertTrue(first.updateLink(123, 11));
    assertFalse(first.updateLink(123, 11));
    second.updateLink(123, 11);
    assertTrue(first.updateLink(123, 22));
    assertTrue(first.linkedChats(11).isEmpty());
    assertEquals(Collections.singletonList(123L), first.linkedChats(22));
    assertTrue(first.updateLink(123, 0));
    assertTrue(first.linkedChats(22).isEmpty());
    assertEquals(Long.valueOf(0), first.link(123));
    first.clear();
    assertNull(first.link(123));
    assertEquals(Collections.singletonList(123L), second.linkedChats(11));
  }

  @Test public void cacheHitNeedsNoUpdateAndMissStartsOnlyOneLookup () {
    TdlibNotificationPolicy policy = new TdlibNotificationPolicy();
    int[] reads = {0};
    TdlibNotificationPolicy.LinkSource cached = () -> {
      reads[0]++;
      return 11L;
    };
    assertEquals(Long.valueOf(11), policy.resolveLink(123, 1, cached));
    assertEquals(Long.valueOf(11), policy.resolveLink(123, 2, cached));
    assertEquals(1, reads[0]);
    assertNull(policy.resolveLink(456, 1, () -> null));
    assertNull(policy.resolveLink(456, 2, cached));
    assertEquals(1, reads[0]);
    policy.updateLink(456, 0);
    assertEquals(Long.valueOf(0), policy.resolveLink(456, 3, cached));
    assertEquals(1, reads[0]);
  }

  @Test public void lateLookupCannotUndoRelinkOrRestart () {
    TdlibNotificationPolicy policy = new TdlibNotificationPolicy();
    assertEquals(Long.valueOf(22), policy.resolveLink(123, 1, () -> {
      policy.updateLink(123, 22);
      return 11L;
    }));
    assertNull(policy.resolveLink(456, 2, () -> {
      policy.clear();
      return 11L;
    }));
    assertEquals(Long.valueOf(11), policy.resolveLink(123, 3, () -> 11L));
  }

  private static TdApi.CommunityFullInfo full (boolean show) {
    TdApi.CommunityFullInfo info = new TdApi.CommunityFullInfo();
    info.notificationSettings = inherit();
    info.notificationSettings.useDefaultShowPreview = false;
    info.notificationSettings.showPreview = show;
    return info;
  }

  @Test public void regainedAccessNeedsFreshPolicyAndAcceptsFurtherUpdates () {
    TdlibNotificationPolicy policy = new TdlibNotificationPolicy();
    TdApi.CommunityFullInfo allow = full(true), hide = full(false);
    TdApi.GetCommunityFullInfo stale = policy.beginRequest(11);
    assertNull(policy.beginRequest(11));
    policy.accessLost(11);
    assertNull(policy.settings(11, allow));
    TdApi.GetCommunityFullInfo current = policy.beginRequest(11);
    assertFalse(policy.finishRequest(stale, allow));
    assertTrue(policy.finishRequest(current, allow));
    assertTrue(policy.settings(11, hide).showPreview);
    policy.fullUpdated(11);
    assertFalse(policy.settings(11, hide).showPreview);
    policy.fullUpdated(11);
    assertTrue(policy.settings(11, allow).showPreview);
  }

  @Test public void restartAndFullUpdatesSupersedePendingQueries () {
    TdlibNotificationPolicy policy = new TdlibNotificationPolicy();
    TdApi.GetCommunityFullInfo beforeRestart = policy.beginRequest(11);
    policy.clear();
    TdApi.GetCommunityFullInfo current = policy.beginRequest(11);
    assertFalse(policy.finishRequest(beforeRestart, full(true)));
    assertNull(policy.settings(11, null));
    policy.fullUpdated(11);
    assertFalse(policy.finishRequest(current, full(false)));
    assertTrue(policy.settings(11, full(true)).showPreview);
  }
}
