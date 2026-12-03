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

/**
 * The agenda's rights the call of a personal event follows: whether a user may create the events of a user's calendars
 * (the calendars' owner, or a colleague the owner shared one of them with for editing), whether a user may edit an
 * event, and whether an event's web conferences link to a call.
 */
@FunctionalInterface
interface EventCalendarRights {

  /** The rights when the agenda is not installed: nobody but the owner, whom the caller checks first. */
  EventCalendarRights NONE = (ownerIdentityId, userIdentityId) -> false;

  /**
   * Tells whether a user may create events in one of the calendars of an owner.
   *
   * @param ownerIdentityId the identity id of the calendars' owner
   * @param userIdentityId the identity id of the user
   * @return <code>true</code> if the agenda lets the user create events in one of the owner's calendars
   */
  boolean canCreateEventIn(long ownerIdentityId, long userIdentityId);

  /**
   * Tells whether a user may edit an event of a calendar of the owner: the event exists, its calendar belongs to the
   * owner, and the agenda lets the user update it.
   *
   * @param eventId the event id
   * @param ownerIdentityId the identity id of the owner the event's calendar must belong to
   * @param userIdentityId the identity id of the user
   * @return <code>true</code> if the user may edit the event, <code>false</code> by default
   */
  default boolean canUpdateEvent(long eventId, long ownerIdentityId, long userIdentityId) {
    return false;
  }

  /**
   * Tells whether an event holds a call: one of its web conferences has a link that names the call's id, either as
   * its last path segment or as the value of a query parameter, as the Jitsi and Pexip connectors build their links.
   *
   * @param eventId the event id
   * @param callId the call id
   * @return <code>true</code> if one of the event's web conferences links to the call, <code>false</code> by default
   */
  default boolean holdsCall(long eventId, String callId) {
    return false;
  }
}
