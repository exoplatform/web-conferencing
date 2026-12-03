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

import java.util.List;
import java.util.regex.Pattern;

import org.exoplatform.agenda.model.Calendar;
import org.exoplatform.agenda.model.Event;
import org.exoplatform.agenda.model.EventConference;
import org.exoplatform.agenda.service.AgendaCalendarService;
import org.exoplatform.agenda.service.AgendaEventConferenceService;
import org.exoplatform.agenda.service.AgendaEventService;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;

/**
 * The agenda's answers to whether a user may create the events of a user's calendars, whether a user may edit an
 * event, and whether an event's web conferences link to a call. The only class of the service
 * that names the agenda's types: the service loads without the agenda add-on, and then gets
 * {@link EventCalendarRights#NONE} instead.
 */
final class AgendaEventCalendarRights implements EventCalendarRights {

  private static final Log            LOG = ExoLogger.getLogger(AgendaEventCalendarRights.class);

  private final AgendaCalendarService calendarService;

  private final AgendaEventService           eventService;

  private final AgendaEventConferenceService conferenceService;

  AgendaEventCalendarRights(AgendaCalendarService calendarService,
                            AgendaEventService eventService,
                            AgendaEventConferenceService conferenceService) {
    this.calendarService = calendarService;
    this.eventService = eventService;
    this.conferenceService = conferenceService;
  }

  /**
   * {@inheritDoc} The event is the agenda's, read without the user's time zone; an event of a deleted calendar, or of
   * a calendar of another owner, gives no right. A failure of the agenda is read as no right.
   */
  @Override
  public boolean canUpdateEvent(long eventId, long ownerIdentityId, long userIdentityId) {
    try {
      Event event = eventService.getEventById(eventId);
      if (event == null) {
        return false;
      }
      Calendar calendar = calendarService.getCalendarById(event.getCalendarId());
      return calendar != null && !calendar.isDeleted() && calendar.getOwnerId() == ownerIdentityId
          && eventService.canUpdateEvent(event, userIdentityId);
    } catch (RuntimeException e) {
      LOG.warn("Cannot tell whether user identity {} may edit event {}", userIdentityId, eventId, e);
      return false;
    }
  }

  /**
   * {@inheritDoc} A subscribed calendar takes no event, and a deleted one is not asked. A failure of the agenda is
   * read as no right.
   */
  @Override
  public boolean canCreateEventIn(long ownerIdentityId, long userIdentityId) {
    try {
      for (Long calendarId : calendarService.getCalendarIdsByOwnerId(ownerIdentityId)) {
        Calendar calendar = calendarService.getCalendarById(calendarId);
        if (calendar != null && !calendar.isDeleted() && eventService.canCreateEvent(calendar, userIdentityId)) {
          return true;
        }
      }
      return false;
    } catch (RuntimeException e) {
      LOG.warn("Could not read whether identity {} may create events in the calendars of identity {}, read as not",
               userIdentityId,
               ownerIdentityId,
               e);
      return false;
    }
  }

  /**
   * {@inheritDoc} A failure of the agenda is read as not holding it.
   */
  @Override
  public boolean holdsCall(long eventId, String callId) {
    try {
      List<EventConference> conferences = conferenceService.getEventConferences(eventId);
      return conferences != null && conferences.stream().anyMatch(conference -> linksTo(conference.getUrl(), callId));
    } catch (RuntimeException e) {
      LOG.warn("Cannot tell whether event {} holds call {}", eventId, callId, e);
      return false;
    }
  }

  /**
   * Tells whether a link is the one of a call: it names the call's id as a whole token, either as the last segment of
   * its path or as the whole value of one of its query parameters.
   */
  static boolean linksTo(String url, String callId) {
    if (url == null || callId == null || callId.isEmpty()) {
      return false;
    }
    return Pattern.compile("(^|[/=])" + Pattern.quote(callId) + "($|[?&#])").matcher(url).find();
  }

  /**
   * Gets the rights the agenda of a container grants.
   *
   * @param container the container holding the agenda services
   * @return the agenda's rights, or {@link EventCalendarRights#NONE} if the container has no agenda services
   */
  static EventCalendarRights of(ExoContainer container) {
    AgendaCalendarService calendars = container.getComponentInstanceOfType(AgendaCalendarService.class);
    AgendaEventService events = container.getComponentInstanceOfType(AgendaEventService.class);
    AgendaEventConferenceService conferences = container.getComponentInstanceOfType(AgendaEventConferenceService.class);
    return calendars == null || events == null || conferences == null ? NONE
                                                                      : new AgendaEventCalendarRights(calendars, events, conferences);
  }
}
