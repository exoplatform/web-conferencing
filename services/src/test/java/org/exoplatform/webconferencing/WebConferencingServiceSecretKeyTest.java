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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.web.security.codec.CodecInitializer;

/**
 * The service prepares the secret of the call sessions, a usable configured one
 * at once and a generated one once started, and no caller waits for it for long.
 * A provider that is not registered is reported as not found.
 */
class WebConferencingServiceSecretKeyTest {

  private static final String            OWN            = "an-own-value-of-at-least-32-characters";

  private static final String[]          REFUSED_SHA256 = { "059ad5e40ec22575e696893fdbaca768594b74f66e58337f0b3ea103f34a6208",
      "80f58b2beb96cebaeee61b9c9af5746457494034703a3cf356b28e60e1e07dfc",
      "fbec54cbe3e2fd8d4893b3e681e50d10be9bacf9798c810b5ec0fd960542446c" };

  private InstallationSecretService      secretService;

  private CompletableFuture<String>      resolution;

  private MockedStatic<PortalContainer>  portalContainers;

  private MockedStatic<RequestLifeCycle> requestLifeCycles;

  @BeforeEach
  void setUp() {
    secretService = mock(InstallationSecretService.class);
    resolution = new CompletableFuture<>();
    when(secretService.prepare(any(), any(), any(String[].class))).thenReturn(new InstallationSecret(resolution));
    ExoContainerContext.setCurrentContainer(mock(ExoContainer.class));
    portalContainers = mockStatic(PortalContainer.class);
    requestLifeCycles = mockStatic(RequestLifeCycle.class);
  }

  @AfterEach
  void tearDown() {
    requestLifeCycles.close();
    portalContainers.close();
    ExoContainerContext.setCurrentContainer(null);
  }

  @Test
  void aUsableConfiguredKeyIsAvailableBeforeTheServiceStarts() throws Exception {
    resolution.complete(OWN);

    WebConferencingService service = newService(OWN);

    assertEquals(OWN, service.getSecretKey());
    start(service);
    verify(secretService, times(1)).prepare(WebConferencingService.SECRET_KEY_NAME,
                                            OWN,
                                            WebConferencingService.SECRET_KEY_REFUSED_SHA256);
  }

  @Test
  void aConfiguredKeyWithOneOfTheRefusedHashesIsNotReadyEarly() {
    for (String hash : REFUSED_SHA256) {
      try (MockedStatic<InstallationSecretService> own = mockStatic(InstallationSecretService.class,
                                                                    Mockito.CALLS_REAL_METHODS)) {
        // Stands for a configured value that has this hash
        own.when(() -> InstallationSecretService.isOwnSecret(eq(OWN), any(String[].class)))
           .thenAnswer(invocation -> !Arrays.asList((String[]) invocation.getRawArguments()[1]).contains(hash));

        newService(OWN);
      }
    }
    verify(secretService, never()).prepare(any(), any(), any(String[].class));
  }

  @Test
  void theKeyIsPreparedWithAllTheRefusedHashes() throws Exception {
    start(newService(""));

    verify(secretService).prepare(WebConferencingService.SECRET_KEY_NAME, "", REFUSED_SHA256);
  }

  @Test
  void aGeneratedKeyIsPreparedOnceTheServiceStarts() throws Exception {
    WebConferencingService service = newService("");
    verify(secretService, never()).prepare(any(), any(), any(String[].class));
    assertNull(service.getSecretKey());

    start(service);

    verify(secretService).prepare(WebConferencingService.SECRET_KEY_NAME,
                                  "",
                                  WebConferencingService.SECRET_KEY_REFUSED_SHA256);
    assertNull(service.getSecretKeyIfReady());
    resolution.complete("resolved-value");
    assertEquals("resolved-value", service.getSecretKeyIfReady());
  }

  @Test
  void aCallerWaitsForTheKeyForTwoSecondsAtMost() throws Exception {
    WebConferencingService service = newService("");
    start(service);

    long begin = System.nanoTime();
    assertNull(service.getSecretKey());
    long elapsed = System.nanoTime() - begin;

    assertTrue(elapsed >= TimeUnit.MILLISECONDS.toNanos(1500) && elapsed < TimeUnit.SECONDS.toNanos(10));
  }

  @Test
  void aCallerArrivingBeforeTheResolutionEndedGetsTheKey() throws Exception {
    WebConferencingService service = newService("");
    start(service);

    CompletableFuture<String> caller = CompletableFuture.supplyAsync(service::getSecretKey);
    Thread.sleep(200);
    resolution.complete("resolved-value");

    assertEquals("resolved-value", caller.get(5, TimeUnit.SECONDS));
  }

  @Test
  void aSettingOfAnAbsentProviderIsNotFound() throws Exception {
    WebConferencingService service = newService("");

    assertThrows(ObjectNotFoundException.class, () -> service.updateVideoConferenceEnabled("1", true, "absent"));
    CallProviderConfiguration configuration = new CallProviderConfiguration();
    configuration.setType("absent");
    assertThrows(ObjectNotFoundException.class, () -> service.saveProviderConfiguration(configuration, "1"));
  }

  private void start(WebConferencingService service) throws Exception {
    doReturn(0).when(service).deleteAllUserCalls();
    doNothing().when(service).initializeStartedCallsState();
    service.start();
  }

  private WebConferencingService newService(String configuredKey) {
    InitParams initParams = mock(InitParams.class);
    PropertiesParam jwtParams = new PropertiesParam();
    jwtParams.setProperty(WebConferencingService.SECRET_KEY, configuredKey);
    when(initParams.getPropertiesParam(WebConferencingService.JWT_CONFIGURATION_PROPERTIES)).thenReturn(jwtParams);
    return spy(new WebConferencingService(null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          null,
                                          initParams,
                                          null,
                                          mock(CodecInitializer.class),
                                          secretService));
  }
}
