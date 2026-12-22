/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.player;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class RoundVideoLateDecoderCallbackTest {
  @Test public void delayedErrorAndStopCannotAffectNextPlaybackOrReplay () {
    RoundVideoPlaybackGeneration playback = new RoundVideoPlaybackGeneration();
    List<String> events = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      playback.start();
      Runnable oldError = playback.forCurrent(() -> events.add("error A"));
      Runnable oldStop = playback.forCurrent(() -> events.add("stop A"));
      playback.start();
      oldError.run();
      oldStop.run();
    }
    assertTrue(events.isEmpty());
    playback.forCurrent(() -> events.add("stop B")).run();
    assertEquals("stop B", events.get(0));
  }

  @Test public void failedPlaybackCanStillExplainItsOwnStop () {
    RoundVideoPlaybackGeneration playback = new RoundVideoPlaybackGeneration();
    playback.start();
    List<String> events = new ArrayList<>();
    Runnable explain = playback.forCurrent(() -> events.add("exceeded format"));
    playback.forCurrent(() -> events.add("stop")).run();
    explain.run();
    assertArrayEquals(new String[]{"stop", "exceeded format"}, events.toArray());
  }
}
