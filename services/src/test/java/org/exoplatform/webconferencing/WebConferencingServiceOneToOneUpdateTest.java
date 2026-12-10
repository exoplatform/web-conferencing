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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.LinkedHashSet;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.services.security.ConversationState;

/**
 * A one-to-one call keeps the owner and the participants it was created with:
 * its participants are neither rewritten nor extended, its information is not
 * updated and nobody but the current user is added to it as a guest, by a
 * participant of it, before anything is stored. The calls of a chat room and of
 * a space are updated as before. The call storage is stubbed to accept the
 * update, so a call that is not refused is seen going on to it.
 */
class WebConferencingServiceOneToOneUpdateTest {

  private static final String    CALL_ID             = "c1";

  private static final String    NO_PARTICIPANT_EDIT = "Not allowed to change the participants of a one-to-one call";

  private static final String    NO_UPDATE           = "Not allowed to update a one-to-one call";

  private static final String    NO_GUEST            = "Not allowed to add someone else to a one-to-one call";

  private WebConferencingService webConferencing;

  @BeforeEach
  void setUp() throws Exception {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity("paul")));
    doReturn(new UserInfo("eve", "Eve", "Adams")).when(webConferencing).userInfo(anyString());
    doNothing().when(webConferencing).txUpdateParticipants(any(CallInfo.class), anyList());
    doNothing().when(webConferencing).txAddParticipant(anyString(), any(UserInfo.class));
    doReturn(new LinkedHashSet<>()).when(webConferencing).createOrigins(anyString(), any(), any());
    doNothing().when(webConferencing).updateCallAndOrigins(any(CallInfo.class));
  }

  @AfterEach
  void tearDown() {
    ConversationState.setCurrent(null);
  }

  @Test
  void testParticipantsOfAOneToOneCallAreNotRewritten() throws Exception {
    doReturn(oneToOne()).when(webConferencing).findCallById(CALL_ID, false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> webConferencing.updateParticipants(CALL_ID, List.of("paul", "eve", "joe")));

    assertEquals(NO_PARTICIPANT_EDIT, refusal.getMessage());
    verify(webConferencing, never()).txUpdateParticipants(any(CallInfo.class), anyList());
  }

  @Test
  void testParticipantsOfAOneToOneCallAreNotExtendedWithTheOwnerKept() throws Exception {
    doReturn(oneToOne()).when(webConferencing).findCallById(CALL_ID, false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> webConferencing.updateParticipants(CALL_ID, List.of("mary", "paul", "eve")));

    assertEquals(NO_PARTICIPANT_EDIT, refusal.getMessage());
    verify(webConferencing, never()).txUpdateParticipants(any(CallInfo.class), anyList());
  }

  @Test
  void testParticipantsOfAChatRoomCallAreUpdated() throws Exception {
    CallInfo room = callOf(group("room1", WebConferencingService.OWNER_TYPE_CHATROOM, "mary", "paul"));
    doReturn(room).when(webConferencing).findCallById(CALL_ID, false);

    assertSame(room, webConferencing.updateParticipants(CALL_ID, List.of("mary", "paul", "eve")));

    verify(webConferencing).txUpdateParticipants(any(CallInfo.class), anyList());
  }

  @Test
  void testParticipantsOfASpaceCallAreUpdated() throws Exception {
    CallInfo space = callOf(group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary", "paul"));
    doReturn(space).when(webConferencing).findCallById(CALL_ID, false);

    assertSame(space, webConferencing.updateParticipants(CALL_ID, List.of("mary", "paul", "eve")));

    verify(webConferencing).txUpdateParticipants(any(CallInfo.class), anyList());
  }

  @Test
  void testOneToOneCallIsNotUpdatedWithOtherParticipants() throws Exception {
    doReturn(oneToOne()).when(webConferencing).getCall(CALL_ID);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> updateCall("mary", List.of("mary", "paul", "eve")));

    assertEquals(NO_UPDATE, refusal.getMessage());
    verifyNothingStored();
  }

  @Test
  void testOneToOneCallIsNotUpdatedWithItsOwnParticipants() throws Exception {
    doReturn(oneToOne()).when(webConferencing).getCall(CALL_ID);

    CallArgumentException refusal = assertThrows(CallArgumentException.class, () -> updateCall(null, List.of("mary", "paul")));

    assertEquals(NO_UPDATE, refusal.getMessage());
    verifyNothingStored();
  }

  @Test
  void testChatRoomCallIsUpdated() throws Exception {
    doReturn(callOf(group("room1", WebConferencingService.OWNER_TYPE_CHATROOM, "mary", "paul"))).when(webConferencing)
                                                                                              .getCall(CALL_ID);

    CallInfo updated = updateCall(null, List.of("mary", "paul"));

    assertEquals("Renamed", updated.getTitle());
    verify(webConferencing).updateCallAndOrigins(any(CallInfo.class));
  }

  @Test
  void testSpaceCallIsUpdated() throws Exception {
    doReturn(callOf(group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary", "paul"))).when(webConferencing)
                                                                                             .getCall(CALL_ID);

    CallInfo updated = updateCall(null, List.of("mary", "paul"));

    assertEquals("Renamed", updated.getTitle());
    verify(webConferencing).updateCallAndOrigins(any(CallInfo.class));
  }

  @Test
  void testAnotherUserIsNotAddedToAOneToOneCallAsGuest() throws Exception {
    doReturn(oneToOne()).when(webConferencing).getCall(CALL_ID);

    CallArgumentException refusal = assertThrows(CallArgumentException.class, () -> webConferencing.addGuest(CALL_ID, "eve"));

    assertEquals(NO_GUEST, refusal.getMessage());
    verify(webConferencing, never()).txAddParticipant(anyString(), any(UserInfo.class));
  }

  @Test
  void testAnExternalGuestIsNotAddedToAOneToOneCallByAParticipant() throws Exception {
    doReturn(null).when(webConferencing).userInfo("guest@acme.com");
    doReturn(oneToOne()).when(webConferencing).getCall(CALL_ID);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> webConferencing.addGuest(CALL_ID, "guest@acme.com"));

    assertEquals(NO_GUEST, refusal.getMessage());
    verify(webConferencing, never()).txAddParticipant(anyString(), any(UserInfo.class));
  }

  @Test
  void testNoGuestIsAddedToAOneToOneCallWithoutASignedInUser() throws Exception {
    ConversationState.setCurrent(null);
    doReturn(oneToOne()).when(webConferencing).getCall(CALL_ID);

    CallArgumentException refusal = assertThrows(CallArgumentException.class, () -> webConferencing.addGuest(CALL_ID, "paul"));

    assertEquals(NO_GUEST, refusal.getMessage());
    verify(webConferencing, never()).txAddParticipant(anyString(), any(UserInfo.class));
  }

  @Test
  void testUserAddsThemselvesAsGuestOfAOneToOneCall() throws Exception {
    doReturn(new UserInfo("paul", "Paul", "Jones")).when(webConferencing).userInfo("paul");
    CallInfo call = oneToOne();
    doReturn(call).when(webConferencing).getCall(CALL_ID);

    assertSame(call, webConferencing.addGuest(CALL_ID, "paul"));

    verify(webConferencing).txAddParticipant(eq(CALL_ID), any(UserInfo.class));
  }

  @Test
  void testGuestOfAnotherIsAddedToAChatRoomCall() throws Exception {
    doReturn(null).when(webConferencing).userInfo("guest@acme.com");
    CallInfo room = callOf(group("room1", WebConferencingService.OWNER_TYPE_CHATROOM, "mary", "paul"));
    doReturn(room).when(webConferencing).getCall(CALL_ID);

    assertSame(room, webConferencing.addGuest(CALL_ID, "guest@acme.com"));

    verify(webConferencing).txAddParticipant(eq(CALL_ID), any(UserInfo.class));
  }

  @Test
  void testGuestOfAnotherIsAddedToASpaceCall() throws Exception {
    CallInfo space = callOf(group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary", "paul"));
    doReturn(space).when(webConferencing).getCall(CALL_ID);

    assertSame(space, webConferencing.addGuest(CALL_ID, "eve"));

    verify(webConferencing).txAddParticipant(eq(CALL_ID), any(UserInfo.class));
  }

  private void verifyNothingStored() throws Exception {
    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
    verify(webConferencing, never()).createOrigins(anyString(), any(), any());
    verify(webConferencing, never()).updateCallAndOrigins(any(CallInfo.class));
  }

  private CallInfo updateCall(String ownerId, List<String> participants) throws Exception {
    return webConferencing.updateCall(CALL_ID,
                                      ownerId,
                                      ownerId == null ? null : WebConferencingService.OWNER_TYPE_USER,
                                      "Renamed",
                                      null,
                                      participants,
                                      List.of(),
                                      null,
                                      null);
  }

  private CallInfo oneToOne() {
    CallInfo call = callOf(new UserInfo("mary", "Mary", "Smith"));
    call.addParticipant(new UserInfo("mary", "Mary", "Smith"));
    call.addParticipant(new UserInfo("paul", "Paul", "Jones"));
    return call;
  }

  private CallInfo callOf(IdentityInfo owner) {
    return new CallInfo(CALL_ID, "Call", owner, "jitsi");
  }

  private GroupInfo group(String id, String type, String... memberIds) {
    return new GroupInfo(id, id) {
      {
        for (String memberId : memberIds) {
          addMember(new UserInfo(memberId, memberId, memberId));
        }
      }

      @Override
      public String getType() {
        return type;
      }
    };
  }
}
