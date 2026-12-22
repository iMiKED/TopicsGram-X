/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.component.attach;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;

import static org.thunderdog.challegram.component.attach.MediaBottomFilesController.pickedUris;
import static org.thunderdog.challegram.stage8.SyntheticEnvironment.require;

public final class PickerResultChecks {
  private PickerResultChecks () { }

  public static void verify () {
    require(pickedUris(null).isEmpty(), "null picker success");
    require(pickedUris(new Intent()).isEmpty(), "empty picker success");
    Uri first = Uri.parse("content://example.org/items/1");
    Uri second = Uri.parse("content://example.org/items/2");
    ClipData clip = ClipData.newRawUri("synthetic", first);
    clip.addItem(new ClipData.Item("no URI"));
    clip.addItem(new ClipData.Item(second));
    clip.addItem(new ClipData.Item(first));
    Intent data = new Intent();
    data.setClipData(clip);
    require(new ArrayList<>(pickedUris(data)).equals(Arrays.asList(first, second)), "clip only");
    data.setData(second);
    require(new ArrayList<>(pickedUris(data)).equals(Arrays.asList(second, first)), "selection order");
  }
}
