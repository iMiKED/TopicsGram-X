package org.thunderdog.challegram.telegram;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;
import org.thunderdog.challegram.telegram.TdlibUi.ChatOpenParameters;
import org.thunderdog.challegram.ui.MessagesController;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import me.vkryl.core.lambda.RunnableData;

import static org.junit.Assert.*;

public class TdlibNotificationCallBackTest {
  private static void dispatch (ChatOpenParameters params) {
    RunnableData<MessagesController> call = params.takeCallBack();
    if (call != null) {
      call.runWithData(null);
    }
  }

  @Test public void oldForumRouteCannotCreateACall () {
    // 1826 integer fields in order: cp_options, cp_topicId_constructor, cp_topicId_forumTopicId.
    // These are the saved values, not an Android Parcel or values from today's writer.
    ByteBuffer legacy = ByteBuffer.wrap(new byte[] {
      0, 0, 0x1e, 0, 0x7e, 0x54, 0x16, (byte) 0xf0, 0, 0, 0, 7
    });
    int options = legacy.getInt();
    assertEquals(TdApi.MessageTopicForum.CONSTRUCTOR, legacy.getInt());
    ChatOpenParameters restored = ChatOpenParameters.restoredRoute(options, new TdApi.MessageTopicForum(legacy.getInt()));
    assertEquals(1 << 9, new ChatOpenParameters().forumMessages().options);
    assertEquals(0x1e00, restored.options);
    assertEquals(7, ((TdApi.MessageTopicForum) restored.messageTopicId).forumTopicId);
    assertNull(restored.takeCallBack());
    assertNull(ChatOpenParameters.restoredRoute(1 << 9, null).takeCallBack());
    assertNull(ChatOpenParameters.restoredRoute(1 << 13, null).takeCallBack());
    assertEquals(0, ChatOpenParameters.restoredRoute(1 << 4, null).options);
  }

  @Test public void onlyALiveCallBackDispatchesAndOnlyOnce () {
    AtomicInteger calls = new AtomicInteger();
    ChatOpenParameters live = new ChatOpenParameters().startCall(controller -> calls.incrementAndGet());
    assertEquals(0, live.options);
    dispatch(ChatOpenParameters.restoredRoute(0x1e00, new TdApi.MessageTopicForum(7)));
    dispatch(ChatOpenParameters.restoredRoute(live.options, live.messageTopicId));
    assertEquals(0, calls.get());
    dispatch(live);
    dispatch(live);
    assertEquals(1, calls.get());
  }
}
