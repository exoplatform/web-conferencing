/*
 * Copyright (C) 2026 eXo Platform SAS.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.exoplatform.webconferencing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.web.security.codec.AbstractCodec;
import org.exoplatform.web.security.codec.CodecInitializer;

/**
 * A secret is the configured one when it is usable, otherwise a random one
 * stored encrypted in the global settings, the same for every node, resolved in
 * the background.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InstallationSecretServiceTest {

  private static final String       NAME     = "a.secret.name";

  private static final String       KEY      = InstallationSecretService.SETTING_KEY_PREFIX + NAME;

  private static final String       ENCODED  = "encoded:";

  private static final String       OWN      = "an-own-value-of-at-least-32-characters";

  private static final String       REFUSED  = "a-refused-value-of-at-least-32-characters";

  private static final String       STORED   = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);

  private static final long         WAIT     = 5;

  private final Map<String, String> store    = new ConcurrentHashMap<>();

  @Mock
  private ExoContainerContext       containerContext;

  @Mock
  private ExoContainer              container;

  @Mock
  private SettingService            settingService;

  @Mock
  private CodecInitializer          codecInitializer;

  @Mock
  private AbstractCodec             codec;

  private InstallationSecretService service;

  private ListAppender<ILoggingEvent> logs;

  private Level                     previousLevel;

  @BeforeEach
  void setUp() throws Exception {
    when(containerContext.getContainer()).thenReturn(container);
    when(codecInitializer.getCodec()).thenReturn(codec);
    when(codec.encode(anyString())).thenAnswer(invocation -> ENCODED + invocation.getArgument(0));
    when(codec.decode(anyString())).thenAnswer(invocation -> {
      String value = invocation.getArgument(0);
      if (!value.startsWith(ENCODED)) {
        throw new IllegalStateException("not encoded with this key");
      }
      return value.substring(ENCODED.length());
    });
    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> read(invocation.getArgument(2)));
    when(settingService.setIfAbsent(any(Context.class), any(Scope.class), anyString(), any()))
        .thenAnswer(invocation -> store.putIfAbsent(invocation.getArgument(2),
                                                    invocation.<SettingValue<String>> getArgument(3).getValue()) == null);
    logs = new ListAppender<>();
    logs.list = new CopyOnWriteArrayList<>();
    logs.start();
    logger().addAppender(logs);
    previousLevel = logger().getLevel();
    logger().setLevel(Level.INFO);
    service = new InstallationSecretService(containerContext, settingService, codecInitializer, 20);
    service.start();
  }

  @AfterEach
  void tearDown() {
    service.stop();
    logger().detachAppender(logs);
    logger().setLevel(previousLevel);
  }

  private static Logger logger() {
    return (Logger) LoggerFactory.getLogger(InstallationSecretService.class);
  }

  @Test
  void aUsableConfiguredValueIsReadyAtOnce() {
    assertEquals(OWN, service.prepare(NAME, OWN, sha256(REFUSED)).get());
    verifyNoInteractions(settingService);
  }

  @Test
  void aUsableConfiguredValueIsGivenWithoutTheWhiteSpaceAroundIt() {
    assertEquals(OWN, service.prepare(NAME, "  " + OWN + " \t", sha256(REFUSED)).get());
  }

  @Test
  void anUnsetValueIsReplacedByAStoredRandomOne() {
    assertStoredRandomSecret(resolved(null));
    assertEquals(List.of("The secret of " + NAME + " is generated and stored"), infos());
  }

  @Test
  void aBlankValueIsReplacedByAStoredRandomOne() {
    assertStoredRandomSecret(resolved("  "));
  }

  @Test
  void anUnresolvedVariableIsReplacedByAStoredRandomOne() {
    assertStoredRandomSecret(resolved("${a.secret.name.of.at.least.32.characters}"));
  }

  @Test
  void aShortValueIsReplacedByAStoredRandomOne() {
    assertStoredRandomSecret(resolved("a-short-value"));
    assertEquals(List.of("The secret of " + NAME + " is generated and stored"), infos());
  }

  @Test
  void anUnusableValueIsReplacedByTheStoredOneWhichIsSaidToBeRead() {
    store.put(KEY, ENCODED + STORED);

    assertEquals(STORED, resolved("a-short-value"));
    assertEquals(List.of("The secret of " + NAME + " is read from the database"), infos());
  }

  @Test
  void aValueWithARefusedHashIsReplacedByAStoredRandomOne() {
    assertStoredRandomSecret(service.prepare(NAME, " " + REFUSED + " ", sha256(REFUSED)).get(WAIT, TimeUnit.SECONDS));
  }

  @Test
  void eachSecretNameHasItsOwnStoredValue() {
    String first = service.prepare("first", null).get(WAIT, TimeUnit.SECONDS);
    String second = service.prepare("second", null).get(WAIT, TimeUnit.SECONDS);

    assertNotEquals(first, second);
    assertEquals(2, store.size());
    assertEquals(first, service.prepare("first", null).get(WAIT, TimeUnit.SECONDS));
  }

  @Test
  void aStoredValueIsUsedAndNotStoredAgain() {
    store.put(KEY, ENCODED + STORED);

    assertEquals(STORED, resolved(null));
    verify(settingService, never()).setIfAbsent(any(), any(), any(), any());
    assertEquals(List.of("The secret of " + NAME + " is read from the database"), infos());
  }

  @Test
  void theValueAnotherNodeStoredFirstIsUsed() {
    when(settingService.setIfAbsent(any(Context.class), any(Scope.class), anyString(), any())).thenAnswer(invocation -> {
      store.put(KEY, ENCODED + STORED);
      return false;
    });

    assertEquals(STORED, resolved(null));
    assertEquals(List.of("The secret of " + NAME + " is read from the database"), infos());
  }

  @Test
  void aFailedAttemptIsTriedAgain() {
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"))
        .thenAnswer(invocation -> read(invocation.getArgument(2)));

    assertStoredRandomSecret(resolved(null));
    assertEquals(List.of("The secret of " + NAME + " is generated and stored"), infos());
  }

  @Test
  void aStoredValueReadAfterAFailedAttemptIsSaidToBeRead() {
    store.put(KEY, ENCODED + STORED);
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"))
        .thenAnswer(invocation -> read(invocation.getArgument(2)));

    assertEquals(STORED, resolved(null));
    assertEquals(List.of("The secret of " + NAME + " is read from the database"), infos());
  }

  @Test
  void theAttemptsEndWhenTheServiceStops() throws Exception {
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"));
    service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000).atLeast(2)).get(any(), any(), any());

    service.stop();
    Thread.sleep(100);
    org.mockito.Mockito.clearInvocations(settingService);

    verify(settingService, after(100).times(0)).get(any(), any(), any());
  }

  @Test
  void readingAPreparedSecretNeverWaits() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> {
      release.await(WAIT, TimeUnit.SECONDS);
      return SettingValue.create(ENCODED + STORED);
    });
    InstallationSecret secret = service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000)).get(any(), any(), any());

    long start = System.nanoTime();
    assertNull(secret.get());
    assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(1));
    assertNull(secret.get(50, TimeUnit.MILLISECONDS));
    release.countDown();
    assertEquals(STORED, secret.get(WAIT, TimeUnit.SECONDS));
  }

  @Test
  void aStoredValueThatIsNot32BytesIsNotUsedNorReplaced() {
    store.put(KEY, ENCODED + Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[31]));

    assertNotResolved();
  }

  @Test
  void anUndecodableStoredValueIsNotReplaced() {
    store.put(KEY, "unreadable");

    assertNotResolved();
  }

  @Test
  void aStoreThatCannotBeReadIsNotWritten() {
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"));

    assertNotResolved();
  }

  @Test
  void aBlankStoredValueIsNotUsedNorReplaced() {
    store.put(KEY, "  ");

    InstallationSecret secret = service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000).atLeast(4)).get(any(), any(), any());

    assertNull(secret.get(100, TimeUnit.MILLISECONDS));
    assertEquals("  ", store.get(KEY));
  }

  @Test
  void aFailedStoreIsTriedAgain() {
    when(settingService.setIfAbsent(any(Context.class), any(Scope.class), anyString(), any()))
        .thenThrow(new IllegalStateException("read only"))
        .thenAnswer(invocation -> store.putIfAbsent(invocation.getArgument(2),
                                                    invocation.<SettingValue<String>> getArgument(3).getValue()) == null);

    assertStoredRandomSecret(resolved(null));
  }

  @Test
  void aStopDuringAnAttemptEndsItQuietly() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch interrupted = new CountDownLatch(1);
    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> {
      reading.countDown();
      try {
        new CountDownLatch(1).await(WAIT, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        interrupted.countDown();
        throw new IllegalStateException("interrupted", e);
      }
      return null;
    });
    InstallationSecret secret = service.prepare(NAME, null);
    assertTrue(reading.await(WAIT, TimeUnit.SECONDS));

    service.stop();

    assertTrue(interrupted.await(WAIT, TimeUnit.SECONDS));
    Thread.sleep(100);
    assertNull(secret.get());
    assertTrue(errors().isEmpty());
    verify(settingService, times(1)).get(any(), any(), any());
  }

  @Test
  void aFailureIsLoggedOnceWithWhatToDo() {
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"));

    service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000).atLeast(4)).get(any(), any(), any());

    assertEquals(1, errors().size());
    assertTrue(errors().get(0)
                       .endsWith("or set " + NAME + " to a random value of at least 32 characters, the same on every node"));
  }

  @Test
  void aFailureIsLoggedAgainWhenItsCauseChanges() {
    when(settingService.get(any(Context.class), any(Scope.class), anyString()))
        .thenThrow(new IllegalStateException("no database"))
        .thenThrow(new IllegalStateException("no database"))
        .thenThrow(new IllegalStateException("another cause"));

    service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000).atLeast(5)).get(any(), any(), any());

    assertEquals(2, errors().size());
  }

  private List<String> errors() {
    return messages(Level.ERROR);
  }

  private List<String> infos() {
    return messages(Level.INFO);
  }

  private List<String> messages(Level level) {
    return List.copyOf(logs.list)
               .stream()
               .filter(event -> event.getLevel() == level)
               .map(ILoggingEvent::getFormattedMessage)
               .toList();
  }

  @Test
  void anAttemptAskedBeforeTheStartWaitsForIt() throws Exception {
    notStartedService();
    InstallationSecret secret = service.prepare(NAME, null);

    Thread.sleep(100);
    verifyNoInteractions(settingService);
    assertNull(secret.get());

    service.start();
    assertStoredRandomSecret(secret.get(WAIT, TimeUnit.SECONDS));
  }

  @Test
  void everySecretAskedBeforeTheStartIsResolved() {
    notStartedService();
    InstallationSecret first = service.prepare("first", null);
    InstallationSecret second = service.prepare("second", null);

    service.start();

    assertNotNull(first.get(WAIT, TimeUnit.SECONDS));
    assertNotNull(second.get(WAIT, TimeUnit.SECONDS));
  }

  private void notStartedService() {
    service.stop();
    service = new InstallationSecretService(containerContext, settingService, codecInitializer, 20);
  }

  @Test
  void theCurrentContainerIsRestored() throws Exception {
    ExoContainer previous = mock(ExoContainer.class);
    ExoContainerContext.setCurrentContainer(previous);
    try {
      service.resolve(NAME, new AtomicBoolean());

      assertSame(previous, ExoContainerContext.getCurrentContainerIfPresent());
    } finally {
      ExoContainerContext.setCurrentContainer(null);
    }
  }

  @Test
  void aConfiguredValueIsOwnOnlyWhenSetResolvedLongEnoughAndNotRefused() {
    assertTrue(InstallationSecretService.isOwnSecret(OWN, sha256(REFUSED)));
    assertTrue(InstallationSecretService.isOwnSecret("a".repeat(32)));
    assertFalse(InstallationSecretService.isOwnSecret("a".repeat(31)));
    assertFalse(InstallationSecretService.isOwnSecret(" " + "a".repeat(31) + " "));
    assertFalse(InstallationSecretService.isOwnSecret(null));
    assertFalse(InstallationSecretService.isOwnSecret(""));
    assertFalse(InstallationSecretService.isOwnSecret("${a.secret.name.of.at.least.32.characters}"));
    assertFalse(InstallationSecretService.isOwnSecret(REFUSED, sha256(OWN), sha256(REFUSED)));
  }

  private String resolved(String configuredSecret) {
    return service.prepare(NAME, configuredSecret).get(WAIT, TimeUnit.SECONDS);
  }

  private void assertNotResolved() {
    InstallationSecret secret = service.prepare(NAME, null);
    verify(settingService, timeout(WAIT * 1000).atLeast(2)).get(any(), any(), any());

    assertNull(secret.get(100, TimeUnit.MILLISECONDS));
    verify(settingService, times(0)).setIfAbsent(any(), any(), any(), any());
  }

  private SettingValue<String> read(String key) {
    String value = store.get(key);
    return value == null ? null : SettingValue.create(value);
  }

  private void assertStoredRandomSecret(String secret) {
    assertEquals(32, Base64.getUrlDecoder().decode(secret).length);
    assertEquals(ENCODED + secret, store.get(KEY));
  }

  private static String sha256(String value) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
