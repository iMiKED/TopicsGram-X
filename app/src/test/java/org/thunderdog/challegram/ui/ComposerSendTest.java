package org.thunderdog.challegram.ui;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;
import org.thunderdog.challegram.ui.MessagesController.AttachmentBatch;
import org.thunderdog.challegram.ui.MessagesController.SendScope;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ComposerSendTest {
  @Test
  public void queuedTextDiceAndAllCannotClearAnotherDraft () {
    Object epoch = new Object();
    SendScope topic = new SendScope(epoch, 10, false, false);
    assertTrue(topic.clearCloudDraft(false));
    assertFalse(topic.clearCloudDraft(true));
    for (boolean queued : new boolean[] {false, true}) {
      assertFalse(new SendScope(epoch, 10, true, false).clearCloudDraft(queued));
      assertFalse(new SendScope(epoch, 10, false, true).clearCloudDraft(queued));
    }
  }

  @Test
  public void switchingAwayAndBackOrRetypingTheSameTextInvalidatesCleanup () {
    Object epoch = new Object();
    SendScope original = new SendScope(epoch, 0, true, false);
    assertTrue(original.matches(epoch, 0));
    assertFalse(original.matches(new Object(), 0));
    assertFalse(original.matches(epoch, 2));
  }

  @Test
  public void wholeChatDoesNotBroadcastInARepliedThread () {
    TdApi.MessageTopic thread = new TdApi.MessageTopicThread(37);
    assertNull(SendScope.typingTopic(null, thread, null));
    assertNull(SendScope.typingTopic(null, new TdApi.MessageTopicSavedMessages(37), null));
    assertSame(thread, SendScope.typingTopic(thread, null, null));
    TdApi.MessageTopic direct = new TdApi.MessageTopicDirectMessages(37);
    assertSame(direct, SendScope.typingTopic(null, direct, null));
  }

  @Test
  public void allUsesGeneralOrTheRepliedForumButAnExplicitTopicWins () {
    TdApi.MessageTopic general = new TdApi.MessageTopicForum(1);
    TdApi.MessageTopic topic = new TdApi.MessageTopicForum(37);
    assertSame(general, SendScope.typingTopic(null, null, general));
    assertSame(topic, SendScope.typingTopic(null, topic, general));
    assertSame(general, SendScope.typingTopic(general, topic, null));
  }

  @Test
  public void documentsBeforeMusicAndNewAttachmentsSurvivePartialFailure () {
    List<String> documents = new ArrayList<>(Arrays.asList("a", "b"));
    AttachmentBatch<String> batch = new AttachmentBatch<>(documents, Collections.singletonList("song"));
    documents.add("new");
    batch.record(true);
    batch.record(true);
    // The following music request failed, so it has no Message result.
    assertFalse(batch.sentCaption());
    assertEquals(Arrays.asList("song", "new"), batch.remaining(Arrays.asList("song", "a", "b", "new")));
    assertEquals(Collections.singletonList("song"), batch.remaining(batch.ordered));
  }

  @Test
  public void nullAlbumEntryDoesNotShiftCaptionOrRemoveAReplacement () {
    Object first = new Object(), missing = new Object(), last = new Object(), replacement = new Object();
    AttachmentBatch<Object> batch = new AttachmentBatch<>(
      Arrays.asList(first, missing, last), Collections.emptyList());
    batch.record(true);
    batch.record(false);
    batch.record(true);
    assertTrue(batch.sentCaption());
    assertEquals(Arrays.asList(replacement, missing),
      batch.remaining(Arrays.asList(replacement, missing, last)));
  }

  @Test
  public void refusedReadRestoresTheSnapshotAndKeepsCaption () {
    List<String> music = new ArrayList<>(Arrays.asList("one", "two"));
    AttachmentBatch<String> batch = new AttachmentBatch<>(Collections.emptyList(), music);
    music.clear();
    assertEquals(Arrays.asList("one", "two"), batch.remaining(batch.ordered));
    assertFalse(batch.sentCaption());
  }
}
