/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.stage8;

import android.content.Context;
import android.view.View;

import org.thunderdog.challegram.MainActivity;
import org.thunderdog.challegram.navigation.ForumNavigationContainer;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.NavigationController;
import org.thunderdog.challegram.navigation.RootLayout;
import org.thunderdog.challegram.theme.ThemeId;

import java.util.List;

import static org.thunderdog.challegram.stage8.SyntheticEnvironment.*;

/** Exercise the real activity API without starting an account, media player or network. */
final class NavigationOverlayChecks {
  static void register (List<Stage8SyntheticInstrumentation.Case> cases) {
    cases.add(new Stage8SyntheticInstrumentation.Case("round_video_overlay_owner", NavigationOverlayChecks::check));
  }

  private static void check (SyntheticEnvironment env) throws Exception {
    Context context = env.configure(1f, false, ThemeId.BLUE);
    MainActivity activity = allocate(MainActivity.class);
    NavigationController navigation = new NavigationController(context);
    RootLayout inner = new RootLayout(context);
    ForumNavigationContainer outer = new ForumNavigationContainer(context, navigation, inner);
    HeaderView header = new HeaderView(context);
    View sibling = new View(context);
    inner.addView(sibling);
    inner.addView(header);
    set(navigation, "rootView", inner);
    set(navigation, "headerView", header);
    set(navigation, "wrap", outer);
    set(activity, "navigation", navigation);
    try {
      for (int i = 0; i < 3; i++) {
        View video = new View(context);
        activity.addToNavigation(video);
        require(video.getParent() == inner && inner.indexOfChild(video) == inner.indexOfChild(header) - 1,
          "video must be immediately below the header");
        outer.removeView(video); // Negative control: the previous implementation.
        require(video.getParent() == inner, "fixture did not reproduce the original leak");
        activity.removeFromNavigation(video);
        require(video.getParent() == null, "video still attached after close");
        activity.removeFromNavigation(video);
        require(inner.getParent() == outer && inner.getChildCount() == 2 &&
          inner.getChildAt(0) == sibling && inner.getChildAt(1) == header, "unrelated children changed");
      }
    } finally {
      outer.destroy();
    }
  }
}
