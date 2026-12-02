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

import org.exoplatform.agenda.model.Calendar;
import org.exoplatform.agenda.model.Event;
import org.exoplatform.agenda.service.AgendaCalendarService;
import org.exoplatform.agenda.service.AgendaEventService;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;

/**
 * The agenda's answer to whether a user may create the events of a user's calendars. The only class of the service
 * that names the agenda's types: the service loads without the agenda add-on, and then gets
 * {@link EventCalendarRights#NONE} instead.
 */
final class AgendaEventCalendarRights implements EventCalendarRights {

  private static final Log            LOG = ExoLogger.getLogger(AgendaEventCalendarRights.class);

  private final AgendaCalendarService calendarService;

  private final AgendaEventService    eventService;

  AgendaEventCalendarRights(AgendaCalendarService calendarService, AgendaEventService eventService) {
    this.calendarService = calendarService;
    this.eventService = eventService;
  }

  /**
   * Gets the rights the agenda of a container grants.
   *
   * @param container the container holding the agenda services
   * @return the agenda's rights, or {@link EventCalendarRights#NONE} if the container has no agenda services
   */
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

  static EventCalendarRights of(ExoContainer container) {
    AgendaCalendarService calendars = container.getComponentInstanceOfType(AgendaCalendarService.class);
    AgendaEventService events = container.getComponentInstanceOfType(AgendaEventService.class);
    return calendars == null || events == null ? NONE : new AgendaEventCalendarRights(calendars, events);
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
}
