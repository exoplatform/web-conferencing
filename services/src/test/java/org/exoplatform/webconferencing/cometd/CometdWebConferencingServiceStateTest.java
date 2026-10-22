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
package org.exoplatform.webconferencing.cometd;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.services.cache.CacheService;
import org.exoplatform.webconferencing.CallInfo;
import org.exoplatform.webconferencing.CallState;
import org.exoplatform.webconferencing.GroupInfo;
import org.exoplatform.webconferencing.IdentityInfo;
import org.exoplatform.webconferencing.UserInfo;
import org.exoplatform.webconferencing.WebConferencingService;

/**
 * The channel of a call goes when its last subscriber goes: the call is stopped
 * if it still runs.
 */
class CometdWebConferencingServiceStateTest {

  private static final String         CALL_ID   = "call-1";

  private static final String         USER_ID   = "john";

  private WebConferencingService      webConferencing;

  private CometdWebConferencingService cometdService;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class);
    cometdService = new CometdWebConferencingService(null, null, webConferencing, null, mock(CacheService.class), null);
  }

  /** The call channel goes when its last subscriber, a call window, goes: the call still running is stopped. */
  @Test
  void aRunningGroupCallIsStoppedWhenItsChannelIsRemoved() throws Exception {
    CallInfo call = callOwnedBy(space(), CallState.STARTED);
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    cometdService.stopCallOfRemovedChannel(CALL_ID);

    verify(webConferencing).stopCall(CALL_ID, false);
  }

  @Test
  void aRunningP2PCallIsRemovedWhenItsChannelIsRemoved() throws Exception {
    CallInfo call = callOwnedBy(new UserInfo(USER_ID, "John", "Smith"), CallState.STARTED);
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    cometdService.stopCallOfRemovedChannel(CALL_ID);

    verify(webConferencing).stopCall(CALL_ID, true);
  }

  /** The leave of its last party stopped the call before its channel went: it is not stopped twice. */
  @Test
  void aStoppedCallIsNotStoppedAgainWhenItsChannelIsRemoved() throws Exception {
    CallInfo call = callOwnedBy(space(), CallState.STOPPED);
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    cometdService.stopCallOfRemovedChannel(CALL_ID);

    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  void aCallGoneIsNotStoppedWhenItsChannelIsRemoved() throws Exception {
    cometdService.stopCallOfRemovedChannel(CALL_ID);

    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  private CallInfo callOwnedBy(IdentityInfo owner, String state) {
    CallInfo call = new CallInfo(CALL_ID, "Call", owner, "jitsi");
    call.setState(state);
    return call;
  }

  private GroupInfo space() {
    return new GroupInfo("space1", "Space 1") {
      @Override
      public String getType() {
        return WebConferencingService.OWNER_TYPE_SPACE;
      }
    };
  }
}
