package org.thunderdog.challegram.telegram;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class KeyboardSendQueueTest {
  // Exercise the real slot ordering without a client or Android preparing-hint notifications.
  private final TdlibSendQueue queue = new TdlibSendQueue(null);
  private static final long CHAT = -100;

  @Test
  public void textInAnotherTopicWaitsForGifInTheSameChatOnly () {
    List<String> sent = new ArrayList<>();
    TdlibSendQueue.Slot gif = queue.reserve(CHAT, false);
    queue.send(CHAT, () -> sent.add("text in B"));
    queue.send(CHAT - 1, () -> sent.add("other chat"));
    TdlibSendQueue otherAccount = new TdlibSendQueue(null);
    otherAccount.send(CHAT, () -> sent.add("other account"));
    assertEquals(Arrays.asList("other chat", "other account"), sent);
    Runnable[] uploaded = new Runnable[1];
    queue.complete(gif, onSent -> {
      sent.add("gif in A");
      uploaded[0] = onSent;
    });
    assertTrue(queue.isWaiting(CHAT));
    assertEquals(Arrays.asList("other chat", "other account", "gif in A"), sent);
    uploaded[0].run();
    uploaded[0].run(); // A late timeout after the upload must not dispatch the text twice.
    assertEquals(Arrays.asList("other chat", "other account", "gif in A", "text in B"), sent);
    assertFalse(queue.isWaiting(CHAT));
  }

  @Test
  public void cancelledReadAndLateEncodingCannotSendOrBlockNextSlot () {
    TdlibSendQueue.Slot slow = queue.reserve(CHAT, false);
    TdlibSendQueue.Slot ready = queue.reserve(CHAT, false);
    List<String> sent = new ArrayList<>();
    queue.complete(ready, onSent -> {
      sent.add("next");
      onSent.run();
    });
    assertTrue(sent.isEmpty());
    queue.cancel(slow);
    queue.complete(slow, onSent -> fail("cancelled insertion"));
    queue.cancel(slow);
    assertEquals(Collections.singletonList("next"), sent);
    assertFalse(queue.isWaiting(CHAT));
  }

  @Test
  public void cancellingMultipleInsertionsReleasesTheFollowingTextOnce () {
    TdlibSendQueue.Slot first = queue.reserve(CHAT, false);
    TdlibSendQueue.Slot second = queue.reserve(CHAT, false);
    List<String> sent = new ArrayList<>();
    queue.send(CHAT, () -> sent.add("text"));
    queue.cancel(second);
    assertTrue(sent.isEmpty());
    queue.cancel(first);
    queue.cancel(second);
    assertEquals(Collections.singletonList("text"), sent);
    assertFalse(queue.isWaiting(CHAT));
  }
}
