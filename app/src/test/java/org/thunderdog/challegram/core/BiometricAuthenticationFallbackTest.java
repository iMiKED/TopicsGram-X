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
 * File created on 07/11/2026
 */
package org.thunderdog.challegram.core;

import android.os.Build;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.os.CancellationSignal;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@me.vkryl.annotation.MadeByLLM(value = "gpt-5", id = "biometric-api-contract")
public class BiometricAuthenticationFallbackTest {
  private static final long TIMESTAMP_SENTINEL = 123456789L;

  private Field pendingSignal;
  private Field lastTimestamp;
  private Object originalSignal;
  private long originalTimestamp;

  @Before
  public void requireHostFallbackBranch () throws Exception {
    // AGP's mockable jar supplies 0, not Android 16/21 or a working biometric service.
    assertEquals(0, Build.VERSION.SDK_INT);
    pendingSignal = BiometricAuthentication.class.getDeclaredField("pendingSignal");
    pendingSignal.setAccessible(true);
    originalSignal = pendingSignal.get(null);
    lastTimestamp = BiometricAuthentication.class.getDeclaredField("lastTimestamp");
    lastTimestamp.setAccessible(true);
    originalTimestamp = lastTimestamp.getLong(null);
    assertNull(originalSignal);
    lastTimestamp.setLong(null, TIMESTAMP_SENTINEL);
  }

  @After
  public void restoreState () throws Exception {
    if (pendingSignal != null) {
      pendingSignal.set(null, originalSignal);
    }
    if (lastTimestamp != null) {
      lastTimestamp.setLong(null, originalTimestamp);
    }
  }

  @Test
  public void pre23QueriesFailClosedWithoutApplicationContext () throws Exception {
    // No AppContext.init(), prompt or Android service is supplied by this test.
    for (boolean onlyEnrolled : new boolean[] {false, true}) {
      assertFalse(BiometricAuthentication.isStrongAvailable(onlyEnrolled));
      assertEquals(
        BiometricAuthentication.Availability.UNAVAILABLE,
        BiometricAuthentication.getAvailability(onlyEnrolled)
      );
    }
    assertFalse(BiometricAuthentication.isAvailable());
    assertTrue(BiometricAuthentication.isMissingEnrolledData(false));
    assertTrue(BiometricAuthentication.isMissingEnrolledData(true));
    assertNull(pendingSignal.get(null));
    assertEquals(TIMESTAMP_SENTINEL, lastTimestamp.getLong(null));
  }

  @Test
  public void pre23UsesFingerprintLabel () {
    assertTrue(BiometricAuthentication.ONLY_FINGERPRINT);
  }

  @Test
  public void canceledOwnerIgnoresLateResultsAndNotifiesOnce () throws Exception {
    CancellationSignal owner = new CancellationSignal();
    pendingSignal.set(null, owner);
    RecordingCallback callback = new RecordingCallback();
    BiometricPrompt.AuthenticationCallback prompt = prompt(callback, true, owner);
    AtomicInteger cancellationCount = new AtomicInteger();
    owner.setOnCancelListener(cancellationCount::incrementAndGet);
    owner.cancel();
    owner.cancel();
    prompt.onAuthenticationFailed();
    prompt.onAuthenticationError(1, "late error");
    prompt.onAuthenticationSucceeded(result(BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC));
    assertTrue(owner.isCanceled());
    assertEquals(1, cancellationCount.get());
    assertEquals(0, callback.successes);
    assertEquals(0, callback.errors);
    assertEquals(TIMESTAMP_SENTINEL, lastTimestamp.getLong(null));
  }

  @Test
  public void replacementReceivesOnlyItsOwnResultAndStrength () throws Exception {
    for (boolean strong : new boolean[] {false, true}) {
      RecordingCallback callback = new RecordingCallback();
      CancellationSignal old = new CancellationSignal();
      pendingSignal.set(null, old);
      BiometricPrompt.AuthenticationCallback stale = prompt(callback, !strong, old);
      CancellationSignal current = new CancellationSignal();
      pendingSignal.set(null, current);
      BiometricPrompt.AuthenticationCallback active = prompt(callback, strong, current);

      // Even if the old prompt finished without an explicit cancel, it lost ownership.
      stale.onAuthenticationSucceeded(result(BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC));
      stale.onAuthenticationFailed();
      old.cancel();
      assertSame(current, pendingSignal.get(null));
      assertFalse(current.isCanceled());
      assertEquals(0, callback.errors);
      assertEquals(0, callback.successes);
      active.onAuthenticationFailed();
      assertEquals(1, callback.errors);
      assertFalse(callback.fatal);
      active.onAuthenticationSucceeded(result(BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC));
      assertEquals(1, callback.successes);
      assertEquals(strong, callback.strong);
    }
  }

  @Test
  public void credentialAndUnknownResultsNeverUnlock () throws Exception {
    for (int type : new int[] {BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL,
      BiometricPrompt.AUTHENTICATION_RESULT_TYPE_UNKNOWN}) {
      CancellationSignal owner = new CancellationSignal();
      pendingSignal.set(null, owner);
      RecordingCallback callback = new RecordingCallback();
      prompt(callback, true, owner).onAuthenticationSucceeded(result(type));
      assertEquals(0, callback.successes);
      assertEquals(1, callback.errors);
      assertTrue(callback.fatal);
    }
  }

  private static final class RecordingCallback implements BiometricAuthentication.Callback {
    int successes, errors;
    boolean strong, fatal;

    @Override public void onAuthenticated (boolean strong) {
      successes++;
      this.strong = strong;
    }

    @Override public void onAuthenticationError (CharSequence message, boolean isFatal) {
      errors++;
      fatal = isFatal;
    }
  }

  private static BiometricPrompt.AuthenticationCallback prompt (RecordingCallback callback, boolean strong, CancellationSignal signal) throws Exception {
    Constructor<?> constructor = Class.forName(BiometricAuthentication.class.getName() + "$BiometricsCallback")
      .getDeclaredConstructor(BiometricAuthentication.Callback.class, boolean.class, CancellationSignal.class, Runnable.class);
    constructor.setAccessible(true);
    return (BiometricPrompt.AuthenticationCallback) constructor.newInstance(callback, strong, signal, (Runnable) () -> { });
  }

  private static BiometricPrompt.AuthenticationResult result (int type) throws Exception {
    // The same constructor is package-private in AndroidX 1.1.0 and public in 1.4.0.
    Constructor<BiometricPrompt.AuthenticationResult> constructor = BiometricPrompt.AuthenticationResult.class
      .getDeclaredConstructor(BiometricPrompt.CryptoObject.class, int.class);
    constructor.setAccessible(true);
    return constructor.newInstance(null, type);
  }

  @Test
  public void successfulStatusIsAvailableWithOrWithoutEnrollmentFilter () throws Exception {
    assertTrue(isAvailable(BiometricManager.BIOMETRIC_SUCCESS, false));
    assertTrue(isAvailable(BiometricManager.BIOMETRIC_SUCCESS, true));
  }

  @Test
  public void missingEnrollmentOnlyPassesHardwareAvailabilityQuery () throws Exception {
    assertTrue(isAvailable(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, false));
    assertFalse(isAvailable(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, true));
  }

  @Test
  public void errorsAndUnknownStatusesNeverBecomeAvailable () throws Exception {
    int[] statuses = {
      BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
      BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
      BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
      BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
      BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
      Integer.MIN_VALUE,
      Integer.MAX_VALUE
    };
    for (int status : statuses) {
      assertFalse(isAvailable(status, false));
      assertFalse(isAvailable(status, true));
    }
  }

  private static boolean isAvailable (int status, boolean onlyEnrolled) throws Exception {
    Method method = BiometricAuthentication.class.getDeclaredMethod(
      "isAvailable",
      int.class,
      boolean.class
    );
    method.setAccessible(true);
    return (boolean) method.invoke(null, status, onlyEnrolled);
  }
}
