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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.agenda.model.Calendar;
import org.exoplatform.agenda.model.Event;
import org.exoplatform.agenda.model.EventConference;
import org.exoplatform.agenda.service.AgendaCalendarService;
import org.exoplatform.agenda.service.AgendaEventConferenceService;
import org.exoplatform.agenda.service.AgendaEventService;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;

/**
 * The agenda says who may create the events of a user's calendars: one of them that takes events and lets the user
 * create in it is enough, and the service falls back to nobody without the agenda.
 */
class AgendaEventCalendarRightsTest {

  private AgendaCalendarService calendarService;

  private AgendaEventService    eventService;

  private AgendaEventConferenceService conferenceService;

  private ExoContainer          container;

  @BeforeEach
  void setUp() {
    calendarService = mock(AgendaCalendarService.class);
    eventService = mock(AgendaEventService.class);
    conferenceService = mock(AgendaEventConferenceService.class);
    container = mock(ExoContainer.class);
  }

  @AfterEach
  void tearDown() {
    ExoContainerContext.setCurrentContainer(null);
  }

  @Test
  void testUserMayCreateEventsWhenOneCalendarOfTheOwnerLetsThem() {
    Calendar subscribed = calendar(11, false);
    Calendar personal = calendar(12, false);
    when(calendarService.getCalendarIdsByOwnerId(5)).thenReturn(List.of(11L, 12L));
    when(calendarService.getCalendarById(11)).thenReturn(subscribed);
    when(calendarService.getCalendarById(12)).thenReturn(personal);
    when(eventService.canCreateEvent(personal, 7)).thenReturn(true);

    assertTrue(rights().canCreateEventIn(5, 7));
    assertFalse(rights().canCreateEventIn(5, 8));
  }

  @Test
  void testDeletedOrMissingCalendarGivesNoRight() {
    Calendar deleted = calendar(11, true);
    when(calendarService.getCalendarIdsByOwnerId(5)).thenReturn(List.of(11L, 12L));
    when(calendarService.getCalendarById(11)).thenReturn(deleted);
    when(eventService.canCreateEvent(deleted, 7)).thenReturn(true);

    assertFalse(rights().canCreateEventIn(5, 7));
    verify(eventService, never()).canCreateEvent(deleted, 7);
  }

  @Test
  void testOwnerWithoutCalendarGivesNoRight() {
    when(calendarService.getCalendarIdsByOwnerId(5)).thenReturn(List.of());

    assertFalse(rights().canCreateEventIn(5, 7));
  }

  @Test
  void testFailureOfTheAgendaIsReadAsNoRight() {
    Calendar personal = calendar(12, false);
    when(calendarService.getCalendarIdsByOwnerId(5)).thenReturn(List.of(12L));
    when(calendarService.getCalendarById(12)).thenReturn(personal);
    when(eventService.canCreateEvent(personal, 7)).thenThrow(new IllegalStateException("User with id 7 wasn't found"));

    assertFalse(rights().canCreateEventIn(5, 7));
  }

  @Test
  void testRightsOfAContainerWithoutTheAgendaServicesAreNone() {
    when(container.getComponentInstanceOfType(AgendaCalendarService.class)).thenReturn(calendarService);

    assertSame(EventCalendarRights.NONE, AgendaEventCalendarRights.of(container));
    assertFalse(EventCalendarRights.NONE.canCreateEventIn(5, 5));
  }

  @Test
  void testServiceAsksTheAgendaOfTheCurrentContainerOnce() {
    when(container.getComponentInstanceOfType(AgendaCalendarService.class)).thenReturn(calendarService);
    when(container.getComponentInstanceOfType(AgendaEventService.class)).thenReturn(eventService);
    when(container.getComponentInstanceOfType(AgendaEventConferenceService.class)).thenReturn(conferenceService);
    ExoContainerContext.setCurrentContainer(container);
    WebConferencingService webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);

    EventCalendarRights rights = webConferencing.eventCalendarRights();

    assertInstanceOf(AgendaEventCalendarRights.class, rights);
    assertSame(rights, webConferencing.eventCalendarRights());
    verify(container, times(1)).getComponentInstanceOfType(AgendaEventService.class);
  }

  @Test
  void testUserMayEditAnEventOfTheOwnerWhenTheAgendaLetsThemUpdateIt() {
    Calendar personal = calendar(12, false);
    Event event = event(42, 12);
    when(eventService.getEventById(42)).thenReturn(event);
    when(calendarService.getCalendarById(12)).thenReturn(personal);
    when(eventService.canUpdateEvent(event, 7)).thenReturn(true);

    assertTrue(rights().canUpdateEvent(42, 5, 7));
    assertFalse(rights().canUpdateEvent(42, 5, 8));
  }

  @Test
  void testEventOfAnotherOwnerOrOfADeletedCalendarGivesNoEditRight() {
    Calendar deleted = calendar(12, true);
    Calendar other = calendar(13, false);
    other.setOwnerId(6);
    Event inDeleted = event(42, 12);
    Event ofOther = event(43, 13);
    when(eventService.getEventById(42)).thenReturn(inDeleted);
    when(eventService.getEventById(43)).thenReturn(ofOther);
    when(calendarService.getCalendarById(12)).thenReturn(deleted);
    when(calendarService.getCalendarById(13)).thenReturn(other);
    when(eventService.canUpdateEvent(any(), anyLong())).thenReturn(true);

    assertFalse(rights().canUpdateEvent(42, 5, 7));
    assertFalse(rights().canUpdateEvent(43, 5, 7));
    assertFalse(rights().canUpdateEvent(44, 5, 7));
  }

  @Test
  void testFailureOfTheAgendaIsReadAsNoEditRight() {
    when(eventService.getEventById(42)).thenThrow(new IllegalStateException("broken"));

    assertFalse(rights().canUpdateEvent(42, 5, 7));
    assertFalse(EventCalendarRights.NONE.canUpdateEvent(42, 5, 7));
  }

  @Test
  void testEventHoldsTheCallOneOfItsConferencesLinksTo() {
    when(conferenceService.getEventConferences(42)).thenReturn(List.of(conference("https://meet.example/other"),
                                                                       conference("https://site/jitsi/meet/g_5-abc?inviteId=x")));
    when(conferenceService.getEventConferences(43)).thenReturn(List.of(conference("https://site/jitsi/meet/g_5-abcd"),
                                                                       conference(null)));

    assertTrue(rights().holdsCall(42, "g_5-abc"));
    assertFalse(rights().holdsCall(43, "g_5-abc"));
    assertFalse(rights().holdsCall(44, "g_5-abc"));
  }

  @Test
  void testEventHoldsTheCallItsLinkNamesInItsQuery() {
    when(conferenceService.getEventConferences(42)).thenReturn(List.of(conference("https://pexip.example/m?conference=g_5-abc")));
    when(conferenceService.getEventConferences(43)).thenReturn(List.of(conference("https://pexip.example/m?conference=g_5-abc?inviteId=abc")));
    when(conferenceService.getEventConferences(44)).thenReturn(List.of(conference("https://pexip.example/m?conference=g_5-abc&x=1")));

    assertTrue(rights().holdsCall(42, "g_5-abc"));
    assertTrue(rights().holdsCall(43, "g_5-abc"));
    assertTrue(rights().holdsCall(44, "g_5-abc"));
  }

  @Test
  void testEventDoesNotHoldTheCallWhoseIdIsOnlyPartOfWhatItsLinkNames() {
    when(conferenceService.getEventConferences(42)).thenReturn(List.of(conference("https://pexip.example/m?conference=g_5-abcx")));
    when(conferenceService.getEventConferences(43)).thenReturn(List.of(conference("https://site/jitsi/meet/g_5-abcx")));
    when(conferenceService.getEventConferences(44)).thenReturn(List.of(conference("https://site/jitsi/meet/g_5-abc/more")));
    when(conferenceService.getEventConferences(45)).thenReturn(List.of(conference("https://site/jitsi/meet/xg_5-abc")));

    assertFalse(rights().holdsCall(42, "g_5-abc"));
    assertFalse(rights().holdsCall(43, "g_5-abc"));
    assertFalse(rights().holdsCall(44, "g_5-abc"));
    assertFalse(rights().holdsCall(45, "g_5-abc"));
  }

  @Test
  void testFailureOfTheAgendaIsReadAsNotHoldingTheCall() {
    when(conferenceService.getEventConferences(42)).thenThrow(new IllegalStateException("broken"));

    assertFalse(rights().holdsCall(42, "g_5-abc"));
    assertFalse(EventCalendarRights.NONE.holdsCall(42, "g_5-abc"));
  }

  private static EventConference conference(String url) {
    EventConference conference = new EventConference();
    conference.setUrl(url);
    return conference;
  }

  private static Event event(long id, long calendarId) {
    Event event = new Event();
    event.setId(id);
    event.setCalendarId(calendarId);
    return event;
  }

  private EventCalendarRights rights() {
    return new AgendaEventCalendarRights(calendarService, eventService, conferenceService);
  }

  private static Calendar calendar(long id, boolean deleted) {
    Calendar calendar = new Calendar();
    calendar.setId(id);
    calendar.setOwnerId(5);
    calendar.setDeleted(deleted);
    return calendar;
  }
}
