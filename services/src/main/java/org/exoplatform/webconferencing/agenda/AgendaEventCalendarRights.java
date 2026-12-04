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
package org.exoplatform.webconferencing.agenda;

import java.util.Collections;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Service;

import org.exoplatform.agenda.model.Calendar;
import org.exoplatform.agenda.model.Event;
import org.exoplatform.agenda.model.EventConference;
import org.exoplatform.agenda.service.AgendaCalendarService;
import org.exoplatform.agenda.service.AgendaEventConferenceService;
import org.exoplatform.agenda.service.AgendaEventService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.webconferencing.EventCalendarRights;

/**
 * The agenda's answers to whether a user may create the events of a user's calendars, whether a user may edit an
 * event, and what links the web conferences of an event hold. It is a bean only when the agenda's API is on the
 * classpath, as the Visio badge plugin is a bean only with the Application Center's; the web conferencing service
 * finds it in the container by its interface and, without it, leaves the call of an event to its host.
 * <p>
 * It carries <code>@Service</code> so that the Kernel bridge exports it, and is not final so that the export can proxy
 * it. The agenda's services are resolved at each answer: the agenda's context may start after this one.
 */
@Service("webConferencingAgendaEventCalendarRights")
@ConditionalOnClass(AgendaEventService.class)
public class AgendaEventCalendarRights implements EventCalendarRights {

  private static final Log                         LOG = ExoLogger.getLogger(AgendaEventCalendarRights.class);

  private final ObjectProvider<AgendaCalendarService>        calendarService;

  private final ObjectProvider<AgendaEventService>           eventService;

  private final ObjectProvider<AgendaEventConferenceService> conferenceService;

  public AgendaEventCalendarRights(ObjectProvider<AgendaCalendarService> calendarService,
                                   ObjectProvider<AgendaEventService> eventService,
                                   ObjectProvider<AgendaEventConferenceService> conferenceService) {
    this.calendarService = calendarService;
    this.eventService = eventService;
    this.conferenceService = conferenceService;
  }

  /**
   * {@inheritDoc} A subscribed calendar takes no event, and a deleted one is not asked. A failure of the agenda is
   * read as no right.
   */
  @Override
  public boolean canCreateEventIn(long ownerIdentityId, long userIdentityId) {
    try {
      AgendaCalendarService calendars = calendarService.getObject();
      AgendaEventService events = eventService.getObject();
      for (Long calendarId : calendars.getCalendarIdsByOwnerId(ownerIdentityId)) {
        Calendar calendar = calendars.getCalendarById(calendarId);
        if (calendar != null && !calendar.isDeleted() && events.canCreateEvent(calendar, userIdentityId)) {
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
   * {@inheritDoc} The event is read without the user's time zone; an event of a deleted calendar, or of a calendar of
   * another owner, gives no right. A failure of the agenda is read as no right.
   */
  @Override
  public boolean canUpdateEvent(long eventId, long ownerIdentityId, long userIdentityId) {
    try {
      AgendaEventService events = eventService.getObject();
      Event event = events.getEventById(eventId);
      if (event == null) {
        return false;
      }
      Calendar calendar = calendarService.getObject().getCalendarById(event.getCalendarId());
      return calendar != null && !calendar.isDeleted() && calendar.getOwnerId() == ownerIdentityId
          && events.canUpdateEvent(event, userIdentityId);
    } catch (RuntimeException e) {
      LOG.warn("Cannot tell whether user identity {} may edit event {}", userIdentityId, eventId, e);
      return false;
    }
  }

  /**
   * {@inheritDoc} A failure of the agenda is read as no link.
   */
  @Override
  public List<String> eventConferenceUrls(long eventId) {
    try {
      List<EventConference> conferences = conferenceService.getObject().getEventConferences(eventId);
      return conferences == null ? Collections.emptyList()
                                 : conferences.stream().map(EventConference::getUrl).filter(url -> url != null).toList();
    } catch (RuntimeException e) {
      LOG.warn("Cannot read the web conferences of event {}", eventId, e);
      return Collections.emptyList();
    }
  }
}
