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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;

/**
 * The rights the call of an event takes from its agenda event come from the {@link EventCallRightsPlugin} the
 * add-ons contribute: none gives the calendar rule only, any one of several that grants is enough, each answering for
 * its own events, a failing one read as refusing, and an event holds a call when a provider reads the call's id out of
 * one of its links, or, for a link no provider reads, when the link names that id as a whole token.
 */
class WebConferencingServiceEventCallPluginTest {

  private static final String    OWNER_ID = "5";

  private WebConferencingService webConferencing;

  private IdentityManager        identityManager;

  private EventCallRightsPlugin  plugin;

  private ExoContainer           container;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    identityManager = mock(IdentityManager.class);
    plugin = mock(EventCallRightsPlugin.class);
    container = mock(ExoContainer.class);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);
    ReflectionTestUtils.setField(webConferencing, "providers", new ConcurrentHashMap<String, CallProvider>());
    Identity host = new Identity("organization", "mary");
    host.setId(OWNER_ID);
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    Identity eve = new Identity("organization", "eve");
    eve.setId("8");
    when(identityManager.getOrCreateUserIdentity("eve")).thenReturn(eve);
    when(plugin.canUpdateEvent(42L, 5L, 8L)).thenReturn(true);
  }

  @AfterEach
  void tearDown() {
    ExoContainerContext.setCurrentContainer(null);
  }

  @Test
  void testNoPluginInTheContainerLeavesNobody() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstancesOfType(EventCallRightsPlugin.class)).thenReturn(List.of());

    assertTrue(webConferencing.eventCallRightsPlugins().isEmpty());
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testPluginOfTheContainerIsFoundEachTimeAndGivesItsRights() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstancesOfType(EventCallRightsPlugin.class)).thenReturn(List.of());
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    when(container.getComponentInstancesOfType(EventCallRightsPlugin.class)).thenReturn(List.of(plugin));

    assertSame(plugin, webConferencing.eventCallRightsPlugins().get(0));
    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testEveryPluginOfTheContainerIsFound() {
    EventCallRightsPlugin other = mock(EventCallRightsPlugin.class);
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstancesOfType(EventCallRightsPlugin.class)).thenReturn(List.of(other, plugin));
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));

    assertEquals(List.of(other, plugin), webConferencing.eventCallRightsPlugins());
    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfTheLookupIsReadAsNoPlugin() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstancesOfType(EventCallRightsPlugin.class)).thenThrow(new IllegalStateException("broken"));

    assertTrue(webConferencing.eventCallRightsPlugins().isEmpty());
  }

  @Test
  void testOneOfSeveralPluginsThatGrantsIsEnough() {
    EventCallRightsPlugin refusing = mock(EventCallRightsPlugin.class);
    when(refusing.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(List.of(refusing, plugin)).when(webConferencing).eventCallRightsPlugins();

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testEventRightAndLinksAreReadFromTheSamePlugin() {
    EventCallRightsPlugin other = mock(EventCallRightsPlugin.class);
    // the plugin lets eve edit its event 42, whose link names another call; another add-on's event 42 links to the call
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c2"));
    when(other.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(List.of(plugin, other)).when(webConferencing).eventCallRightsPlugins();

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfOnePluginReadingTheEditRightLeavesTheOthersAnswer() {
    EventCallRightsPlugin broken = mock(EventCallRightsPlugin.class);
    when(broken.canUpdateEvent(42L, 5L, 8L)).thenThrow(new IllegalStateException("broken"));
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(List.of(broken, plugin)).when(webConferencing).eventCallRightsPlugins();

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfOnePluginReadingTheCalendarRightLeavesTheOthersAnswer() {
    EventCallRightsPlugin broken = mock(EventCallRightsPlugin.class);
    when(broken.canCreateEventIn(5L, 8L)).thenThrow(new IllegalStateException("broken"));
    when(plugin.canCreateEventIn(5L, 8L)).thenReturn(true);
    doReturn(List.of(broken, plugin)).when(webConferencing).eventCallRightsPlugins();

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", null));
  }

  @Test
  void testEventHoldsTheCallAProviderReadsOutOfItsLink() {
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://pexip.example/webapp/m/room-c1"));
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    provider("pexip", true, "c1");

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testEventDoesNotHoldTheCallWhenAProviderReadsAnotherIdOutOfItsLink() {
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    provider("jitsi", true, "c2");

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testInactiveProviderIsNotAskedAndTheLinkFallsBackToTheTokenRule() {
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    CallProvider inactive = provider("jitsi", false, "c2");

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    verify(inactive, never()).findCallId(anyString());
  }

  @Test
  void testEventHoldsTheCallItsLinkNamesWhenNoProviderReadsIt() {
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    provider("jitsi", true, null);
    when(plugin.eventConferenceUrls(42L)).thenReturn(List.of("https://meet.example/other", "https://site/jitsi/meet/c1?inviteId=x"));

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    for (String url : List.of("https://pexip.example/m?conference=c1",
                              "https://pexip.example/m?conference=c1?inviteId=abc",
                              "https://pexip.example/m?conference=c1&x=1")) {
      when(plugin.eventConferenceUrls(42L)).thenReturn(List.of(url));
      assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"), url);
    }
  }

  @Test
  void testEventDoesNotHoldTheCallWhoseIdIsOnlyPartOfWhatItsLinkNames() {
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    for (String url : List.of("https://pexip.example/m?conference=c1x",
                              "https://site/jitsi/meet/c1x",
                              "https://site/jitsi/meet/c1/more",
                              "https://site/jitsi/meet/xc1")) {
      when(plugin.eventConferenceUrls(42L)).thenReturn(List.of(url));
      assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"), url);
    }
    when(plugin.eventConferenceUrls(42L)).thenReturn(Arrays.asList(null, ""));
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfThePluginReadingTheLinksIsReadAsNotHoldingTheCall() {
    doReturn(List.of(plugin)).when(webConferencing).eventCallRightsPlugins();
    when(plugin.eventConferenceUrls(42L)).thenThrow(new IllegalStateException("broken"));

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  private CallProvider provider(String type, boolean active, String callId) {
    CallProvider provider = mock(CallProvider.class);
    when(provider.getType()).thenReturn(type);
    when(provider.isActive()).thenReturn(active);
    when(provider.findCallId(anyString())).thenReturn(callId);
    doReturn(provider).when(webConferencing).getProvider(type);
    webConferencing.providers.put(type, provider);
    return provider;
  }

  private static CallInfo eventCall() {
    GroupInfo owner = new GroupInfo(OWNER_ID, OWNER_ID) {
      @Override
      public String getType() {
        return WebConferencingService.OWNER_TYPE_SPACEEVENT;
      }
    };
    return new CallInfo("c1", "Call", owner, "jitsi");
  }
}
