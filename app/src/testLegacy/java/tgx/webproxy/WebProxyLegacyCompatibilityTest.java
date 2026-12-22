/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 22/12/2026
 */
package tgx.webproxy;

import android.content.Intent;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@me.vkryl.annotation.MadeByLLM(value = "gpt-5", id = "webproxy-legacy-compat")
public class WebProxyLegacyCompatibilityTest {
  private static Class<?> chromeClass (String name) throws ClassNotFoundException {
    return Class.forName("tgx.webproxy.WebProxyCarrier$" + name, false, WebProxyLegacyCompatibilityTest.class.getClassLoader());
  }

  private static void assertNoSignatureType (Class<?> owner, Class<?> forbidden) {
    // Include private Kotlin helpers, but not methods inherited from the host Android SDK.
    for (Method method : owner.getDeclaredMethods()) {
      if (method.getReturnType() == forbidden || Arrays.asList(method.getParameterTypes()).contains(forbidden)) {
        fail("Legacy signature references " + forbidden.getName() + ": " + method);
      }
    }
  }

  @Test
  public void legacyChromeDoesNotExposeFileChooserParams () throws ClassNotFoundException {
    assertNoSignatureType(chromeClass("Chrome"), WebChromeClient.FileChooserParams.class);
  }

  @Test
  public void legacyChromeDoesNotExposePermissionRequest () throws ClassNotFoundException {
    assertNoSignatureType(chromeClass("Chrome"), PermissionRequest.class);
  }

  @Test
  public void carriersDoNotExposeNetworkCapabilities () {
    assertNoSignatureType(WebProxyCarriers.class, NetworkCapabilities.class);
  }

  private static void assertOverride (Class<?> owner, Class<?> result, String name, Class<?>... parameters) throws NoSuchMethodException {
    Method method = owner.getDeclaredMethod(name, parameters);
    int modifiers = method.getModifiers();
    assertTrue(method.toString(), Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers));
    assertSame(method.toString(), result, method.getReturnType());
  }

  @Test
  public void chromeApi21DeclaresBothOverrides () throws ReflectiveOperationException {
    Class<?> chrome = chromeClass("Chrome");
    Class<?> api21 = chromeClass("ChromeApi21");
    assertTrue(WebChromeClient.class.isAssignableFrom(chrome));
    assertSame(chrome, api21.getSuperclass());
    assertOverride(api21, boolean.class, "onShowFileChooser", WebView.class, ValueCallback.class, WebChromeClient.FileChooserParams.class);
    assertOverride(api21, void.class, "onPermissionRequest", PermissionRequest.class);
  }

  private static WebChromeClient api21Client () throws ReflectiveOperationException {
    Constructor<?> constructor = chromeClass("ChromeApi21").getDeclaredConstructor();
    constructor.setAccessible(true);
    return (WebChromeClient) constructor.newInstance();
  }

  @Test
  public void proxyDeniesPermissionRequests () throws ReflectiveOperationException {
    int[] denied = {0};
    api21Client().onPermissionRequest(new PermissionRequest() {
      @Override public Uri getOrigin () { return Uri.EMPTY; }
      @Override public String[] getResources () { return new String[]{RESOURCE_AUDIO_CAPTURE}; }
      @Override public void grant (String[] resources) { fail("Unexpected permission grant"); }
      @Override public void deny () { denied[0]++; }
    });
    assertEquals(1, denied[0]);
  }

  @Test
  public void proxyCancelsFileChooserExactlyOnce () throws ReflectiveOperationException {
    int[] replies = {0};
    WebChromeClient.FileChooserParams params = new WebChromeClient.FileChooserParams() {
      @Override public Intent createIntent () { throw new AssertionError("Unexpected file picker"); }
      @Override public String[] getAcceptTypes () { return new String[0]; }
      @Override public String getFilenameHint () { return null; }
      @Override public int getMode () { return MODE_OPEN; }
      @Override public CharSequence getTitle () { return null; }
      @Override public boolean isCaptureEnabled () { return false; }
    };
    assertTrue(api21Client().onShowFileChooser(new WebView(null), files -> {
      assertNull(files);
      replies[0]++;
    }, params));
    assertEquals(1, replies[0]);
  }
}
