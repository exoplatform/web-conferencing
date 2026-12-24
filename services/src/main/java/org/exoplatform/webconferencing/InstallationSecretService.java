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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.lang3.StringUtils;
import org.picocontainer.Startable;

import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.settings.jpa.JPASettingServiceImpl;
import org.exoplatform.web.security.codec.AbstractCodec;
import org.exoplatform.web.security.codec.CodecInitializer;

/**
 * Resolves a secret of this installation by name: the configured value when it
 * is usable, otherwise a random one of 32 bytes, stored in the global settings
 * encrypted with the platform codec, which every node of a cluster reads. The
 * database stores it once: the node whose value is not the stored one reads the
 * stored one. The nodes of a cluster share the codec key: the codec refuses to
 * start a node whose key differs from the one the database knows. The settings
 * are read and written through the settings store itself, never through its
 * cache: a read that fails is told apart from a value that is not stored. A
 * value the store cannot read, that the codec refuses, or that decodes to no 32
 * bytes is never replaced: no secret is resolved. The codec does not refuse
 * every value encoded under another key, but the nodes of a cluster share one
 * key.
 */
public class InstallationSecretService implements Startable {

  static final Scope                     SETTING_SCOPE      = Scope.APPLICATION.id("webconferencing");

  static final String                    SETTING_KEY_PREFIX = "installationSecret.";

  /** How long after a failed resolution it is tried again. */
  private static final long              RETRY_MILLIS       = 60_000;

  /** The size, in bytes, of a generated secret and the least of an own one. */
  private static final int               SECRET_BYTES       = 32;

  private static final SecureRandom      RANDOM             = new SecureRandom();

  private static final Log               LOG                = ExoLogger.getLogger(InstallationSecretService.class);

  private final ExoContainerContext      containerContext;

  private final SettingService           settingStore;

  private final CodecInitializer         codecInitializer;

  private final long                     retryMillis;

  /** The first attempts asked before this component is started. */
  private final List<Runnable>           heldAttempts       = new ArrayList<>();

  private boolean                        started;

  private final ScheduledExecutorService executor           = Executors.newSingleThreadScheduledExecutor(runnable -> {
                                                              Thread thread = new Thread(runnable,
                                                                                         "webconferencing-installation-secret");
                                                              thread.setDaemon(true);
                                                              return thread;
                                                            });

  public InstallationSecretService(JPASettingServiceImpl settingStore,
                                   CodecInitializer codecInitializer,
                                   ExoContainerContext containerContext) {
    this(containerContext, settingStore, codecInitializer, RETRY_MILLIS);
  }

  InstallationSecretService(ExoContainerContext containerContext,
                            SettingService settingStore,
                            CodecInitializer codecInitializer,
                            long retryMillis) {
    this.containerContext = containerContext;
    this.settingStore = settingStore;
    this.codecInitializer = codecInitializer;
    this.retryMillis = retryMillis;
  }

  /**
   * @param secret a configured secret
   * @param refusedSha256 SHA-256 hashes, in lower case hexadecimal, of values
   *          that are not used
   * @return true when the secret is set, is not an unresolved
   *         <code>${...}</code> variable, its hash is not one of the refused
   *         ones and it is at least 32 bytes long, all of it on the trimmed
   *         value
   */
  public static boolean isOwnSecret(String secret, String... refusedSha256) {
    if (StringUtils.isBlank(secret)) {
      return false;
    }
    String trimmed = secret.trim();
    return !trimmed.startsWith("${") && trimmed.getBytes(StandardCharsets.UTF_8).length >= SECRET_BYTES
        && !Arrays.asList(refusedSha256).contains(sha256(trimmed));
  }

  /**
   * Prepares a secret and returns at once. A usable configured value is ready
   * immediately. Otherwise the stored secret is read, or generated and stored,
   * in a background thread once this component is started, and tried again every
   * minute until it succeeds or the container stops.
   *
   * @param name the name of the secret, which names its global setting
   * @param configuredSecret the value the installation configured, if any
   * @param refusedSha256 SHA-256 hashes of values that are not used, see
   *          {@link #isOwnSecret(String, String...)}
   * @return the secret, ready or not yet
   */
  public InstallationSecret prepare(String name, String configuredSecret, String... refusedSha256) {
    if (isOwnSecret(configuredSecret, refusedSha256)) {
      return new InstallationSecret(CompletableFuture.completedFuture(configuredSecret));
    }
    boolean configured = StringUtils.isNotBlank(configuredSecret);
    if (configured) {
      LOG.warn("The configured value of {} is not used: it must be a random value of at least 32 characters. A generated one is used instead.",
               name);
    }
    CompletableFuture<String> secret = new CompletableFuture<>();
    attemptOnceStarted(() -> attempt(name, configured, secret, null));
    return new InstallationSecret(secret);
  }

  @Override
  public synchronized void start() {
    started = true;
    heldAttempts.forEach(executor::execute);
    heldAttempts.clear();
  }

  @Override
  public void stop() {
    executor.shutdownNow();
  }

  /*
   * A secret may be asked for while the container creates its components: an
   * attempt made then, on another thread, may wait for the container while the
   * container waits for it.
   */
  private synchronized void attemptOnceStarted(Runnable attempt) {
    if (started) {
      executor.execute(attempt);
    } else {
      heldAttempts.add(attempt);
    }
  }

  private void attempt(String name, boolean configured, CompletableFuture<String> secret, String lastFailure) {
    try {
      AtomicBoolean created = new AtomicBoolean();
      String resolved = resolve(name, created);
      if (lastFailure != null) {
        LOG.info("The secret of {} is resolved", name);
      } else if (!configured && created.get()) {
        LOG.info("The secret of {} is generated and stored: none is configured", name);
      } else if (!configured) {
        LOG.info("The secret of {} is read from the database", name);
      }
      secret.complete(resolved);
    } catch (Throwable e) { // NOSONAR a failure of any kind is tried again
      if (executor.isShutdown()) {
        return;
      }
      String failure = String.valueOf(e.getMessage());
      if (!failure.equals(lastFailure)) {
        LOG.error("No secret could be resolved for {}. Jitsi calls cannot be opened from this server until it succeeds; it is tried again every minute, or set {} to a random value of at least 32 characters, the same on every node",
                  name,
                  name,
                  e);
      }
      executor.schedule(() -> attempt(name, configured, secret, failure), retryMillis, TimeUnit.MILLISECONDS);
    }
  }

  /**
   * Reads the stored secret, or generates and stores it.
   *
   * @param name the name of the secret
   * @param created set when the secret returned is the one generated and stored
   *          by this call
   * @return the stored secret
   * @throws Exception when it can neither be read nor stored
   */
  String resolve(String name, AtomicBoolean created) throws Exception { // NOSONAR
    ExoContainer previousContainer = ExoContainerContext.getCurrentContainerIfPresent();
    ExoContainer container = containerContext.getContainer();
    ExoContainerContext.setCurrentContainer(container);
    try {
      AbstractCodec codec = codecInitializer.getCodec();
      String key = SETTING_KEY_PREFIX + name;
      String storedValue = readStoredValue(container, key);
      if (storedValue == null) {
        byte[] bytes = new byte[SECRET_BYTES];
        RANDOM.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        if (storeIfAbsent(container, key, codec.encode(secret))) {
          created.set(true);
          return secret;
        }
        storedValue = readStoredValue(container, key);
        if (storedValue == null) {
          throw new IllegalStateException("The secret could neither be stored nor read in the global settings");
        }
      }
      return decode(codec, storedValue);
    } finally {
      ExoContainerContext.setCurrentContainer(previousContainer);
    }
  }

  private boolean storeIfAbsent(ExoContainer container, String key, String value) {
    RequestLifeCycle.begin(container);
    try {
      return settingStore.setIfAbsent(Context.GLOBAL, SETTING_SCOPE, key, SettingValue.create(value));
    } finally {
      RequestLifeCycle.end();
    }
  }

  private String readStoredValue(ExoContainer container, String key) {
    RequestLifeCycle.begin(container);
    try {
      SettingValue<?> value = settingStore.get(Context.GLOBAL, SETTING_SCOPE, key);
      String storedValue = value == null || value.getValue() == null ? null : value.getValue().toString();
      return StringUtils.isBlank(storedValue) ? null : storedValue;
    } finally {
      RequestLifeCycle.end();
    }
  }

  private static String decode(AbstractCodec codec, String storedValue) {
    String unusable = "The value stored in the global settings cannot be used by this node, and is left as is";
    String secret;
    int length;
    try {
      secret = codec.decode(storedValue);
      length = Base64.getUrlDecoder().decode(secret).length;
    } catch (RuntimeException e) {
      throw new IllegalStateException(unusable, e);
    }
    if (length != SECRET_BYTES) {
      throw new IllegalStateException(unusable);
    }
    return secret;
  }

  private static String sha256(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
