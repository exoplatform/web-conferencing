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

/**
 * The rights over the events of a calendar that the call of an event, a personal or a space event, follows. The
 * calendar add-on (the agenda) implements this interface in its own context, and the web conferencing service finds
 * that implementation in the container each time it needs it. The service names no type of that add-on: it loads
 * without it, and, with no implementation installed, gets {@link #NONE}, which leaves the call of an event to its host.
 * <p>
 * An implementation is a non-final class that carries <code>@Service</code> directly and a bean name of its own,
 * because the Kernel bridge exports only such beans to the other contexts, and skips one whose name a context holds.
 */
public interface EventCalendarRights {

  /** The rights when the calendar add-on is not installed: nobody. */
  EventCalendarRights NONE = new EventCalendarRights() {
    @Override
    public boolean canCreateEventIn(long ownerIdentityId, long userIdentityId) {
      return false;
    }

    @Override
    public boolean canUpdateEvent(long eventId, long ownerIdentityId, long userIdentityId) {
      return false;
    }

    @Override
    public List<String> eventConferenceUrls(long eventId) {
      return List.of();
    }
  };

  /**
   * Tells whether a user may create events in one of the calendars of an owner. It is asked only for a personal
   * event's host user; a space's members follow the space's rights.
   *
   * @param ownerIdentityId the identity id of the calendars' owner
   * @param userIdentityId the identity id of the user
   * @return <code>true</code> if the user may create events in one of the owner's calendars
   */
  boolean canCreateEventIn(long ownerIdentityId, long userIdentityId);

  /**
   * Tells whether a user may edit an event of a calendar of the owner: the event exists, its calendar belongs to the
   * owner, and the user may update it.
   *
   * @param eventId the event id
   * @param ownerIdentityId the identity id of the owner the event's calendar must belong to
   * @param userIdentityId the identity id of the user
   * @return <code>true</code> if the user may edit the event
   */
  boolean canUpdateEvent(long eventId, long ownerIdentityId, long userIdentityId);

  /**
   * Gets the links of the web conferences of an event.
   *
   * @param eventId the event id
   * @return the links, empty when the event has no web conference or is unknown
   */
  List<String> eventConferenceUrls(long eventId);
}
