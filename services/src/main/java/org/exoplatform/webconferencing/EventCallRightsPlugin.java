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
 * The rights over the events of a calendar that the call of an event follows, a personal or a space event, given by
 * the add-on that owns the calendar. An add-on contributes one by declaring a Spring bean of a class that carries
 * <code>@Service</code> and implements this interface: the web conferencing service finds the beans of the container
 * by this type each time it needs them. With none contributed, the call of an event follows its host only. Each
 * add-on answers for its own events: the right to edit an event and the links of its web conferences are read from the
 * same plugin, so another add-on's event with the same id gives nothing.
 * <p>
 * The interface itself must not carry <code>@Service</code>: the bridge would then register the first contributor under
 * the interface and skip every other.
 */
public interface EventCallRightsPlugin {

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
