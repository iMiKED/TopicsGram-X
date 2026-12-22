/* This file is a part of Telegram X. SPDX-License-Identifier: GPL-3.0-or-later */
package org.thunderdog.challegram.stage8;

import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.data.article.ArticleMediaFiles;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ThemeId;

import java.io.File;
import java.io.IOException;
import java.util.List;

import tgx.td.client.TdlibOptions;

import static org.thunderdog.challegram.stage8.SyntheticEnvironment.*;

final class ForkUpdateChecks {
  static void register (List<Stage8SyntheticInstrumentation.Case> cases) {
    cases.add(new Stage8SyntheticInstrumentation.Case("picker_empty_and_clip_data",
      env -> org.thunderdog.challegram.component.attach.PickerResultChecks.verify()));
    cases.add(new Stage8SyntheticInstrumentation.Case("article_attachment_policy", ForkUpdateChecks::attachments));
    cases.add(new Stage8SyntheticInstrumentation.Case("venue_empty_option", ForkUpdateChecks::venue));
  }

  private static void attachments (SyntheticEnvironment env) throws Exception {
    Context context = new ContextWrapper(env.configure(1f, false, ThemeId.BLUE)) {
      @Override public ContentResolver getContentResolver () {
        throw new AssertionError("Rejected attachment reached the resolver");
      }
    };
    require(!U.isInternalUri(Uri.parse("content://example.org/media/42")), "external provider");
    for (Uri input : new Uri[] {
      Uri.fromFile(new File(context.getFilesDir(), "synthetic/../sample.bin")),
      Uri.parse("content://" + Config.FILE_PROVIDER_AUTHORITY + "/unknown/sample"),
      Uri.parse("content://0@" + Config.FILE_PROVIDER_AUTHORITY + "/unknown/sample"),
      Uri.parse("https://example.org/not-an-attachment")
    }) {
      try {
        ArticleMediaFiles.importFile(context, 0, 0, input, null, 1024);
        throw new AssertionError("Internal or unsupported attachment accepted");
      } catch (IOException expected) {
        require("Invalid article attachment".equals(expected.getMessage()), "unexpected failure");
      }
    }
  }

  private static void venue (SyntheticEnvironment env) throws Exception {
    env.configure(1f, false, ThemeId.BLUE);
    Tdlib tdlib = allocate(Tdlib.class);
    TdlibOptions options = new TdlibOptions();
    set(tdlib, "options", options);
    set(tdlib, "instanceMode", Tdlib.Mode.NORMAL);
    String key = "venue_search_bot_username";
    options.handleUpdate(new TdApi.UpdateOption(key, new TdApi.OptionValueString("custom_bot")));
    require("custom_bot".equals(tdlib.getVenueSearchBotUsername()), "server override");
    options.handleUpdate(new TdApi.UpdateOption(key, new TdApi.OptionValueEmpty()));
    require("foursquare".equals(tdlib.getVenueSearchBotUsername()), "normal fallback");
    set(tdlib, "instanceMode", Tdlib.Mode.DEBUG);
    require(tdlib.getVenueSearchBotUsername().isEmpty(), "debug must not select a production bot");
  }
}
