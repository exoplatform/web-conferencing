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
 * The rights the call of an event takes from its agenda event come from the {@link EventCalendarRights} the calendar
 * add-on's bean gives: none gives the host's rule only, a failing one is read as refusing, the edit right and the
 * event's links come from the same answer, and an event holds a call when a provider reads the call's id out of one of
 * its links, or, for a link no provider reads, when the link names that id as a whole token.
 */
class WebConferencingServiceEventCalendarRightsTest {

  private static final String    OWNER_ID = "5";

  private WebConferencingService webConferencing;

  private IdentityManager        identityManager;

  private EventCalendarRights    rights;

  private ExoContainer           container;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    identityManager = mock(IdentityManager.class);
    rights = mock(EventCalendarRights.class);
    container = mock(ExoContainer.class);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);
    ReflectionTestUtils.setField(webConferencing, "providers", new ConcurrentHashMap<String, CallProvider>());
    Identity host = new Identity("organization", "mary");
    host.setId(OWNER_ID);
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    Identity eve = new Identity("organization", "eve");
    eve.setId("8");
    when(identityManager.getOrCreateUserIdentity("eve")).thenReturn(eve);
    when(rights.canUpdateEvent(42L, 5L, 8L)).thenReturn(true);
  }

  @AfterEach
  void tearDown() {
    ExoContainerContext.setCurrentContainer(null);
  }

  @Test
  void testNoRightsInTheContainerLeavesTheHostOnly() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstanceOfType(EventCalendarRights.class)).thenReturn(null);

    assertSame(EventCalendarRights.NONE, webConferencing.eventCalendarRights());
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", null));
  }

  @Test
  void testRightsOfTheContainerAreFoundEachTimeAndGiveTheirAnswer() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstanceOfType(EventCalendarRights.class)).thenReturn(null);
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    when(container.getComponentInstanceOfType(EventCalendarRights.class)).thenReturn(rights);

    assertSame(rights, webConferencing.eventCalendarRights());
    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfTheLookupIsReadAsNoRights() {
    ExoContainerContext.setCurrentContainer(container);
    when(container.getComponentInstanceOfType(EventCalendarRights.class)).thenThrow(new IllegalStateException("broken"));

    assertSame(EventCalendarRights.NONE, webConferencing.eventCalendarRights());
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testEditRightWithoutALinkToTheCallRefuses() {
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c2"));
    doReturn(rights).when(webConferencing).eventCalendarRights();

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfTheEditRightReadingIsReadAsRefusing() {
    when(rights.canUpdateEvent(42L, 5L, 8L)).thenThrow(new IllegalStateException("broken"));
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(rights).when(webConferencing).eventCalendarRights();

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfTheCalendarRightReadingIsReadAsRefusing() {
    when(rights.canCreateEventIn(5L, 8L)).thenThrow(new IllegalStateException("broken"));
    doReturn(rights).when(webConferencing).eventCalendarRights();

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", null));
  }

  @Test
  void testCalendarRightOfTheOwnersCalendarsLetsTheUserChangeTheCall() {
    when(rights.canCreateEventIn(5L, 8L)).thenReturn(true);
    doReturn(rights).when(webConferencing).eventCalendarRights();

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", null));
  }

  @Test
  void testEventHoldsTheCallAProviderReadsOutOfItsLink() {
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://pexip.example/webapp/m/room-c1"));
    doReturn(rights).when(webConferencing).eventCalendarRights();
    provider("pexip", true, "c1");

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testEventDoesNotHoldTheCallWhenAProviderReadsAnotherIdOutOfItsLink() {
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(rights).when(webConferencing).eventCalendarRights();
    provider("jitsi", true, "c2");

    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testInactiveProviderIsNotAskedAndTheLinkFallsBackToTheTokenRule() {
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    doReturn(rights).when(webConferencing).eventCalendarRights();
    CallProvider inactive = provider("jitsi", false, "c2");

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    verify(inactive, never()).findCallId(anyString());
  }

  @Test
  void testEventHoldsTheCallItsLinkNamesWhenNoProviderReadsIt() {
    doReturn(rights).when(webConferencing).eventCalendarRights();
    provider("jitsi", true, null);
    when(rights.eventConferenceUrls(42L)).thenReturn(List.of("https://meet.example/other", "https://site/jitsi/meet/c1?inviteId=x"));

    assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"));
    for (String url : List.of("https://pexip.example/m?conference=c1",
                              "https://pexip.example/m?conference=c1?inviteId=abc",
                              "https://pexip.example/m?conference=c1&x=1")) {
      when(rights.eventConferenceUrls(42L)).thenReturn(List.of(url));
      assertTrue(webConferencing.canChangeCall(eventCall(), "eve", "42"), url);
    }
  }

  @Test
  void testEventDoesNotHoldTheCallWhoseIdIsOnlyPartOfWhatItsLinkNames() {
    doReturn(rights).when(webConferencing).eventCalendarRights();
    for (String url : List.of("https://pexip.example/m?conference=c1x",
                              "https://site/jitsi/meet/c1x",
                              "https://site/jitsi/meet/c1/more",
                              "https://site/jitsi/meet/xc1")) {
      when(rights.eventConferenceUrls(42L)).thenReturn(List.of(url));
      assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"), url);
    }
    when(rights.eventConferenceUrls(42L)).thenReturn(Arrays.asList(null, ""));
    assertFalse(webConferencing.canChangeCall(eventCall(), "eve", "42"));
  }

  @Test
  void testFailureOfTheRightsReadingTheLinksIsReadAsNotHoldingTheCall() {
    doReturn(rights).when(webConferencing).eventCalendarRights();
    when(rights.eventConferenceUrls(42L)).thenThrow(new IllegalStateException("broken"));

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
