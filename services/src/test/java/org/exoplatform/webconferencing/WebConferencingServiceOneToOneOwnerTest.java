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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.services.security.ConversationState;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

/**
 * A one-to-one call is created only by its owner, who is one of its
 * participants: any other owner, or a call the signed-in user is not on, is
 * refused before anything is stored or any participant is alerted. The calls of
 * a space or of a chat room are left to their own rules. The call storage
 * is stubbed to fail with a conflict, so a call that is not refused is seen
 * going on to it.
 */
class WebConferencingServiceOneToOneOwnerTest {

  private static final String    CALL_ID           = "new";

  private static final String    NOT_FOR_THIS_USER = "Not allowed to create a call for this user";

  private static final String    NOT_ON_THE_CALL   = "Not allowed to create a call the user is not on";

  private WebConferencingService webConferencing;

  private SpaceService           spaceService;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    spaceService = mock(SpaceService.class);
    ReflectionTestUtils.setField(webConferencing, "spaceService", spaceService);
    doReturn(mock(CallProvider.class)).when(webConferencing).getProvider(anyString());
  }

  @AfterEach
  void tearDown() {
    ConversationState.setCurrent(null);
  }

  @Test
  void testStartedOneToOneCallIsNotCreatedForAnotherOwner() throws Exception {
    asUser("eve");
    callCreationReachesTheStorage(false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> createOneToOneCall("mary", List.of("mary", "paul", "eve"), true));

    assertEquals(NOT_FOR_THIS_USER, refusal.getMessage());
    verifyNothingDone();
  }

  @Test
  void testUnstartedOneToOneCallIsNotCreatedForAnotherOwner() throws Exception {
    asUser("eve");
    callCreationReachesTheStorage(false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> createOneToOneCall("mary", List.of("mary", "paul", "eve"), false));

    assertEquals(NOT_FOR_THIS_USER, refusal.getMessage());
    verifyNothingDone();
  }

  @Test
  void testOneToOneCallIsNotCreatedWithoutItsOwnerAmongItsParticipants() throws Exception {
    asUser("mary");
    callCreationReachesTheStorage(false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> createOneToOneCall("mary", List.of("paul", "eve"), true));

    assertEquals(NOT_ON_THE_CALL, refusal.getMessage());
    verifyNothingDone();
  }

  @Test
  void testUnstartedOneToOneCallIsNotCreatedWithoutItsOwnerAmongItsParticipants() throws Exception {
    asUser("mary");
    callCreationReachesTheStorage(false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> createOneToOneCall("mary", List.of("paul", "eve"), false));

    assertEquals(NOT_ON_THE_CALL, refusal.getMessage());
    verifyNothingDone();
  }

  @Test
  void testOneToOneCallIsNotCreatedWithNoParticipants() throws Exception {
    asUser("mary");
    callCreationReachesTheStorage(false);

    CallArgumentException refusal = assertThrows(CallArgumentException.class,
                                                 () -> createOneToOneCall("mary", null, true));

    assertEquals(NOT_ON_THE_CALL, refusal.getMessage());
    verifyNothingDone();
  }

  @Test
  void testOneToOneCallIsNotCreatedWithoutASignedInUser() throws Exception {
    ConversationState.setCurrent(null);
    callCreationReachesTheStorage(false);

    // the participants as the create command builds them, a list that answers false for a null user
    List<String> participants = Arrays.asList("mary", "paul");

    assertEquals(NOT_FOR_THIS_USER,
                 assertThrows(CallArgumentException.class, () -> createOneToOneCall("mary", participants, true)).getMessage());
    assertEquals(NOT_FOR_THIS_USER,
                 assertThrows(CallArgumentException.class, () -> createOneToOneCall("mary", participants, false)).getMessage());

    verifyNothingDone();
  }

  @Test
  void testStartedOneToOneCallIsCreatedByItsOwnerOnIt() throws Exception {
    asUser("mary");
    callCreationReachesTheStorage(false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("mary", List.of("mary", "paul"), true));

    verify(webConferencing).invalidateCall(CALL_ID, false);
  }

  @Test
  void testUnstartedOneToOneCallIsCreatedByItsOwnerOnIt() throws Exception {
    asUser("paul");
    callCreationReachesTheStorage(false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("paul", List.of("mary", "paul"), false));

    verify(webConferencing).invalidateCall(CALL_ID, false);
  }

  @Test
  void testSpaceCallIsLeftToTheRulesOfTheSpace() throws Exception {
    asUser("mary");
    Space space = new Space();
    space.setPrettyName("space1");
    when(spaceService.getSpaceByPrettyName("space1")).thenReturn(space);
    when(spaceService.isMember(space, "mary")).thenReturn(true);
    doReturn(null).when(webConferencing).findGroupCallId("space1");
    callCreationReachesTheStorage(true);

    assertThrows(CallConflictException.class,
                 () -> createCall("space1", WebConferencingService.OWNER_TYPE_SPACE, List.of("paul"), true));

    verify(webConferencing).invalidateCall(CALL_ID, true);
  }

  @Test
  void testChatRoomCallIsLeftToTheRulesOfTheRoom() throws Exception {
    asUser("mary");
    doReturn(null).when(webConferencing).findGroupCallId("room1");
    callCreationReachesTheStorage(true);

    assertThrows(CallConflictException.class,
                 () -> createCall("room1", WebConferencingService.OWNER_TYPE_CHATROOM, List.of("paul"), true));

    verify(webConferencing).invalidateCall(CALL_ID, true);
  }

  private void callCreationReachesTheStorage(boolean group) throws Exception {
    doReturn(null).when(webConferencing).findCallById(CALL_ID, true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall(CALL_ID, group);
  }

  private void verifyNothingDone() throws Exception {
    verify(webConferencing, never()).findCallById(anyString(), anyBoolean());
    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
    verify(webConferencing, never()).createCall(any(CallInfo.class));
  }

  private void createOneToOneCall(String ownerId, Collection<String> participants, boolean start) throws Exception {
    createCall(ownerId, WebConferencingService.OWNER_TYPE_USER, participants, start);
  }

  private void createCall(String ownerId, String ownerType, Collection<String> participants, boolean start) throws Exception {
    webConferencing.createCall(CALL_ID, ownerId, ownerType, "Call", "jitsi", participants, List.of(), start, new Date(), new Date());
  }

  private void asUser(String userId) {
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity(userId)));
  }
}
