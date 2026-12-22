/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.player;

/** Accessed on the player UI thread. Replaying the same message is a new playback too. */
final class RoundVideoPlaybackGeneration {
  private long generation;

  void start () {
    generation++;
  }

  Runnable forCurrent (Runnable action) {
    long expected = generation;
    return () -> {
      if (expected == generation) {
        action.run();
      }
    };
  }
}
