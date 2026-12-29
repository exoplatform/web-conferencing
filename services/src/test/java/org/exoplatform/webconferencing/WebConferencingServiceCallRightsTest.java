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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.persistence.PersistenceException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.services.security.ConversationState;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.webconferencing.dao.CallDAO;
import org.exoplatform.webconferencing.dao.OriginDAO;
import org.exoplatform.webconferencing.dao.ParticipantDAO;
import org.exoplatform.webconferencing.dao.StorageException;
import org.exoplatform.webconferencing.domain.CallEntity;
import org.exoplatform.webconferencing.domain.OriginEntity;
import org.exoplatform.webconferencing.domain.ParticipantEntity;
import org.exoplatform.webconferencing.domain.ParticipantId;

/**
 * An existing call is replaced only by someone on it, and the users who may
 * edit it, the host of an event and the super managers, are on it.
 */
class WebConferencingServiceCallRightsTest {

  private static final String    OWNER_ID = "5";

  private WebConferencingService webConferencing;

  private IdentityManager        identityManager;

  private SpaceService           spaceService;

  private OriginDAO              originsStorage;

  private ParticipantDAO         participantsStorage;

  private EventCalendarRights   eventCalendarRights;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    identityManager = mock(IdentityManager.class);
    spaceService = mock(SpaceService.class);
    originsStorage = mock(OriginDAO.class);
    eventCalendarRights = mock(EventCalendarRights.class);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);
    ReflectionTestUtils.setField(webConferencing, "spaceService", spaceService);
    ReflectionTestUtils.setField(webConferencing, "originsStorage", originsStorage);
    ReflectionTestUtils.setField(webConferencing, "providers", new ConcurrentHashMap<String, CallProvider>());
    doReturn(eventCalendarRights).when(webConferencing).eventCalendarRights();
    doReturn(mock(CallProvider.class)).when(webConferencing).getProvider(anyString());
    participantsStorage = mock(ParticipantDAO.class);
    ReflectionTestUtils.setField(webConferencing, "participantsStorage", participantsStorage);
  }

  @AfterEach
  void tearDown() {
    ConversationState.setCurrent(null);
  }

  @Test
  void testGroupCallOfTheOwnerIsNotReplacedByAUserNotOnIt() throws Exception {
    asUser("eve");
    inSpace1("eve");
    doReturn("old").when(webConferencing).findGroupCallId("space1");
    doReturn(callOf("old", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"))).when(webConferencing)
                                                                                           .findCallById("old", true);

    assertThrows(CallConflictException.class, () -> createGroupCall("new"));

    verify(webConferencing, never()).deleteCall(anyString());
  }

  @Test
  void testGroupCallOfTheOwnerIsReplacedByAUserOnIt() throws Exception {
    asUser("mary");
    inSpace1("mary");
    doReturn("old").when(webConferencing).findGroupCallId("space1");
    doReturn(callOf("old", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"))).when(webConferencing)
                                                                                           .findCallById("old", true);
    doReturn(null).when(webConferencing).findCallById("new", true);
    doNothing().when(webConferencing).deleteCall("old");
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    assertThrows(CallConflictException.class, () -> createGroupCall("new"));

    verify(webConferencing).deleteCall("old");
  }

  @Test
  void testPlatformUserTheInvitationAddedIsReadBackAsAGuestOfTheCall() throws Exception {
    CallDAO callStorage = mock(CallDAO.class);
    ReflectionTestUtils.setField(webConferencing, "callStorage", callStorage);
    CallEntity saved = new CallEntity();
    saved.setId("old");
    saved.setTitle("Call");
    saved.setOwnerId("mary");
    saved.setOwnerType(WebConferencingService.OWNER_TYPE_USER);
    saved.setProviderType("jitsi");
    saved.setState(CallState.STARTED);
    when(callStorage.find("old")).thenReturn(saved);
    doReturn(new UserInfo("mary", "Mary", "M")).when(webConferencing).userInfo("mary");
    doReturn(new UserInfo("john", "John", "J")).when(webConferencing).userInfo("john");
    doReturn(new UserInfo("eve", "Eve", "E")).when(webConferencing).userInfo("eve");
    doReturn("invite").when(webConferencing).getInviteId("old");
    ParticipantEntity john = participantRow("john", "old", UserInfo.TYPE_NAME);
    ParticipantEntity eve = participantRow("eve", "old", GuestInfo.TYPE_NAME);
    when(participantsStorage.findCallParts("old")).thenReturn(List.of(john, eve));
    when(participantsStorage.find(new ParticipantId("john", "old"))).thenReturn(john);
    when(participantsStorage.find(new ParticipantId("eve", "old"))).thenReturn(eve);

    CallInfo call = webConferencing.findCallById("old", true);

    assertTrue(webConferencing.isOnCall(call, "eve"));
    assertFalse(webConferencing.isOnCallAsMember(call, "eve"));
    assertTrue(webConferencing.isOnCallAsMember(call, "john"));
    assertFalse(webConferencing.canReplaceCall("old", "eve", false));
    assertTrue(webConferencing.canReplaceCall("old", "john", false));
  }

  @Test
  void testParticipantRowThatCannotBeReadIsReportedAsAStorageError() throws Exception {
    CallInfo call = callOf("old", new UserInfo("mary", "Mary", "M"));
    call.addParticipant(new UserInfo("john", "John", "J"));
    when(participantsStorage.find(new ParticipantId("john", "old"))).thenThrow(new PersistenceException("down"));

    assertThrows(StorageException.class, () -> webConferencing.isOnCallAsMember(call, "john"));
  }

  @Test
  void testGroupCallOfTheOwnerIsNotReplacedByAGuestOfIt() throws Exception {
    asUser("eve");
    inSpace1("eve");
    doReturn("old").when(webConferencing).findGroupCallId("space1");
    CallInfo old = callOf("old", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"));
    old.addParticipant(new GuestInfo("eve"));
    doReturn(old).when(webConferencing).findCallById("old", true);

    assertThrows(CallConflictException.class, () -> createGroupCall("new"));

    verify(webConferencing, never()).deleteCall(anyString());
  }

  @Test
  void testCallOfASpaceIsNotCreatedByAUserNotInIt() throws Exception {
    asUser("eve");
    when(spaceService.getSpaceByPrettyName("space1")).thenReturn(new Space());

    assertThrows(CallArgumentException.class, () -> createGroupCall("new"));

    verify(webConferencing, never()).findGroupCallId(anyString());
    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testCallOfASpaceIsCreatedByAManagerWhoIsNotAMember() throws Exception {
    asUser("root");
    Space space = new Space();
    when(spaceService.getSpaceByPrettyName("space1")).thenReturn(space);
    when(spaceService.canManageSpace(space, "root")).thenReturn(true);
    doReturn(null).when(webConferencing).findGroupCallId("space1");
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    assertThrows(CallConflictException.class, () -> createGroupCall("new"));

    verify(webConferencing).invalidateCall("new", true);
  }

  @Test
  void testOneToOneCallRecordIsNotReplacedByAUserNotOnIt() throws Exception {
    asUser("eve");
    doReturn(oneToOne("c1")).when(webConferencing).findCallById("c1", true);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testCallOfASpaceEventIsNotReplacedByAMemberWhoMayNotChangeIt() throws Exception {
    asUser("mary");
    Space space = salesTeamHostingTheEvent();
    when(spaceService.isMember(space, "mary")).thenReturn(true);
    doReturn(callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "paul"))).when(webConferencing)
                                                                                                 .findCallById("c1", true);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
    verify(webConferencing, never()).deleteCall(anyString());
  }

  @Test
  void testOneToOneCallRecordIsNotReplacedByAGuestOfIt() throws Exception {
    asUser("eve");
    CallInfo call = oneToOne("c1");
    call.addParticipant(new GuestInfo("eve"));
    doReturn(call).when(webConferencing).findCallById("c1", true);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testOneToOneCallRecordIsReplacedByItsParticipant() throws Exception {
    asUser("paul");
    doReturn(oneToOne("c1")).when(webConferencing).findCallById("c1", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("c1", false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing).invalidateCall("c1", false);
  }

  @Test
  void testOneToOneCallRecordIsReplacedByItsOwner() throws Exception {
    asUser("mary");
    doReturn(oneToOne("c1")).when(webConferencing).findCallById("c1", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("c1", false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing).invalidateCall("c1", false);
  }

  @Test
  void testCallRecordThatCannotBeReadIsReplacedAsBefore() throws Exception {
    asUser("eve");
    doThrow(new CallOwnerException("Unexpected call owner type")).when(webConferencing).findCallById("c1", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("c1", false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing).invalidateCall("c1", false);
  }

  @Test
  void testCallRecordOfAFailedIdentityReadIsNotReplaced() throws Exception {
    asUser("eve");
    doThrow(new IdentityStateException("Organization service failure")).when(webConferencing).findCallById("c1", true);

    assertThrows(StorageException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testGroupCallThatCannotBeReadIsNotDeleted() throws Exception {
    asUser("eve");
    inSpace1("eve");
    doReturn("old").when(webConferencing).findGroupCallId("space1");
    doThrow(new StorageException("Store failure")).when(webConferencing).findCallById("old", true);

    assertThrows(CallConflictException.class, () -> createGroupCall("new"));

    verify(webConferencing, never()).deleteCall(anyString());
  }

  @Test
  void testOneToOneCallRecordThatCannotBeReadIsLeftToTheCreation() throws Exception {
    asUser("eve");
    doThrow(new StorageException("Store failure")).when(webConferencing).findCallById("c1", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("c1", false);

    assertThrows(CallConflictException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing).invalidateCall("c1", false);
  }

  @Test
  void testOneToOneCallRecordIsNotReplacedWhenTheUserAdmissionCannotBeRead() throws Exception {
    asUser("eve");
    doReturn(oneToOne("c1")).when(webConferencing).findCallById("c1", true);
    when(originsStorage.findCallOrigins("c1", WebConferencingService.OWNER_TYPE_USER)).thenThrow(new PersistenceException("Store failure"));

    assertThrows(StorageException.class, () -> createOneToOneCall("c1"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testManagerOfTheSpaceIsOnItsCall() throws Exception {
    Space space = new Space();
    space.setPrettyName("space1");
    when(spaceService.getSpaceByPrettyName("space1")).thenReturn(space);
    when(spaceService.canManageSpace(space, "root")).thenReturn(true);
    CallInfo call = callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"));

    assertTrue(webConferencing.isOnCall(call, "root"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testManagerOfTheHostSpaceOfAnEventIsOnItsCall() throws Exception {
    Space space = new Space();
    space.setPrettyName("sales_team");
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(new Identity("space", "sales_team"));
    when(spaceService.getSpaceByPrettyName("sales_team")).thenReturn(space);
    when(spaceService.canManageSpace(space, "root")).thenReturn(true);
    CallInfo call = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "mary"));

    assertTrue(webConferencing.isOnCall(call, "root"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testSpaceManagerIsNotOnAOneToOneCallNorAChatRoomCall() throws Exception {
    when(spaceService.getSpaceByPrettyName(anyString())).thenReturn(new Space());
    when(spaceService.canManageSpace(any(), eq("root"))).thenReturn(true);

    assertFalse(webConferencing.isOnCall(oneToOne("c1"), "root"));
    assertFalse(webConferencing.isOnCall(callOf("c2", group("room1", WebConferencingService.OWNER_TYPE_CHATROOM, "mary")),
                                         "root"));
  }

  @Test
  void testHostUserOfAPersonalEventIsOnItsCall() throws Exception {
    Identity host = new Identity("organization", "mary");
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    CallInfo call = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "paul"));

    assertTrue(webConferencing.isOnCall(call, "mary"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testColleagueTheHostSharedACalendarWithForEditingIsOnThePersonalEventCall() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("paul", "7");
    userWithIdentity("eve", "8");
    when(eventCalendarRights.canCreateEventIn(5L, 7L)).thenReturn(true);
    CallInfo call = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "john"));

    assertTrue(webConferencing.isOnCall(call, "paul"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testAgendaIsNotAskedForAHostThatIsNeitherAUserNorASpace() throws Exception {
    Identity host = new Identity("apps", "agenda_bot");
    host.setId(OWNER_ID);
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    userWithIdentity("paul", "7");
    when(eventCalendarRights.canCreateEventIn(anyLong(), anyLong())).thenReturn(true);
    CallInfo call = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "john"));

    assertFalse(webConferencing.isOnCall(call, "paul"));
    verify(eventCalendarRights, never()).canCreateEventIn(anyLong(), anyLong());
  }

  @Test
  void testMemberOfTheHostSpaceOfAnEventIsOnItsCall() throws Exception {
    Identity host = new Identity("space", "sales_team");
    Space space = new Space();
    space.setPrettyName("sales_team");
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    when(spaceService.getSpaceByPrettyName("sales_team")).thenReturn(space);
    when(spaceService.isMember(space, "mary")).thenReturn(true);
    CallInfo call = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "paul"));

    assertTrue(webConferencing.isOnCall(call, "mary"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testUserAnUnstartedOneToOneCallWasCreatedForIsOnIt() throws Exception {
    CallInfo call = callOf("c1", new UserInfo("mary", "Mary", "Smith"));
    OriginEntity origin = new OriginEntity();
    origin.setId("paul");
    origin.setType(WebConferencingService.OWNER_TYPE_USER);
    when(originsStorage.findCallOrigins("c1", WebConferencingService.OWNER_TYPE_USER)).thenReturn(List.of(origin));

    assertTrue(webConferencing.isOnCall(call, "paul"));
    assertFalse(webConferencing.isOnCall(call, "eve"));
  }

  @Test
  void testGuestOfACallIsOnIt() throws Exception {
    CallInfo call = callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"));
    call.addParticipant(new GuestInfo("guest-1"));

    assertTrue(webConferencing.isOnCall(call, "guest-1"));
    assertFalse(webConferencing.isOnCall(call, "guest-2"));
  }

  @Test
  void testGuestOfACallIsNotOnItAsAMember() throws Exception {
    CallInfo call = callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"));
    call.addParticipant(new GuestInfo("guest-1"));
    call.addParticipant(new UserInfo("paul", "Paul", "Jones"));

    assertFalse(webConferencing.isOnCallAsMember(call, "guest-1"));
    assertTrue(webConferencing.isOnCallAsMember(call, "paul"));
    assertTrue(webConferencing.isOnCallAsMember(call, "mary"));
  }

  @Test
  void testMemberOfTheSpaceWhoJoinedAsAGuestIsOnItsCallAsAMember() throws Exception {
    CallInfo call = callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"));
    call.addParticipant(new GuestInfo("mary"));

    assertTrue(webConferencing.isOnCallAsMember(call, "mary"));
  }

  @Test
  void testCallIsNotGivenToAnOwnerOfAnotherKind() throws Exception {
    asUser("mary");
    doReturn(callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "mary"))).when(webConferencing).getCall("c1");

    assertThrows(CallArgumentException.class, () -> updateCallOwner("c1", "mary", WebConferencingService.OWNER_TYPE_USER));

    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
  }

  @Test
  void testOneToOneCallIsNotGivenToAnotherUser() throws Exception {
    asUser("paul");
    doReturn(oneToOne("c1")).when(webConferencing).getCall("c1");

    assertThrows(CallArgumentException.class, () -> updateCallOwner("c1", "eve", WebConferencingService.OWNER_TYPE_USER));

    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
  }

  @Test
  void testChatRoomCallIsNotGivenToAnotherRoom() throws Exception {
    asUser("mary");
    doReturn(callOf("c1", group("room1", WebConferencingService.OWNER_TYPE_CHATROOM, "mary"))).when(webConferencing).getCall("c1");

    assertThrows(CallArgumentException.class, () -> updateCallOwner("c1", "room2", WebConferencingService.OWNER_TYPE_CHATROOM));

    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
  }

  @Test
  void testOwnerAndParticipantsStayOnTheCall() throws Exception {
    CallInfo call = oneToOne("c1");

    assertTrue(WebConferencingService.isOwnerOrParticipant(call, "mary"));
    assertTrue(WebConferencingService.isOwnerOrParticipant(call, "paul"));
    assertFalse(WebConferencingService.isOwnerOrParticipant(call, "eve"));
  }

  @Test
  void testCallOfASpaceEventIsNotCreatedByAMemberWhoMayNotAddContentToTheSpace() throws Exception {
    asUser("mary");
    Space space = salesTeamHostingTheEvent();
    when(spaceService.isMember(space, "mary")).thenReturn(true);

    assertThrows(CallArgumentException.class, () -> createSpaceEventCall("new"));

    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
  }

  @Test
  void testCallOfASpaceEventIsCreatedByAUserWhoMayAddContentToTheSpace() throws Exception {
    asUser("mary");
    Space space = salesTeamHostingTheEvent();
    when(spaceService.canRedactOnSpace(space, "mary")).thenReturn(true);
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    assertThrows(CallConflictException.class, () -> createSpaceEventCall("new"));

    verify(webConferencing).invalidateCall("new", true);
  }

  @Test
  void testCallOfASpaceEventIsCreatedByAManagerOfTheSpace() throws Exception {
    asUser("root");
    Space space = salesTeamHostingTheEvent();
    when(spaceService.canManageSpace(space, "root")).thenReturn(true);
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    assertThrows(CallConflictException.class, () -> createSpaceEventCall("new"));

    verify(webConferencing).invalidateCall("new", true);
  }

  @Test
  void testCallOfAPersonalEventIsCreatedByItsHostUserWithoutAskingTheAgenda() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("mary", "1");
    userWithIdentity("eve", "8");
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    asUser("eve");
    assertThrows(CallArgumentException.class, () -> createSpaceEventCall("new"));
    verify(webConferencing, never()).invalidateCall(anyString(), anyBoolean());
    asUser("mary");
    assertThrows(CallConflictException.class, () -> createSpaceEventCall("new"));

    verify(webConferencing).invalidateCall("new", true);
    verify(eventCalendarRights).canCreateEventIn(5L, 8L);
    verify(eventCalendarRights, never()).canCreateEventIn(5L, 1L);
  }

  @Test
  void testCallOfAPersonalEventIsCreatedByAColleagueTheHostSharedACalendarWithForEditing() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("paul", "7");
    when(eventCalendarRights.canCreateEventIn(5L, 7L)).thenReturn(true);
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    asUser("paul");
    assertThrows(CallConflictException.class, () -> createSpaceEventCall("new"));

    verify(webConferencing).invalidateCall("new", true);
  }

  @Test
  void testSpaceEventInfoOfAPersonalEventIsGivenToTheHostAndToAColleagueWithAnEditShare() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("paul", "7");
    userWithIdentity("eve", "8");
    when(eventCalendarRights.canCreateEventIn(5L, 7L)).thenReturn(true);
    doReturn("last").when(webConferencing).findLastSpaceEventCallId(OWNER_ID);
    WebConferencingService.SpaceEventInfo info = mock(WebConferencingService.SpaceEventInfo.class);
    doReturn(info).when(webConferencing).spaceEventInfo(eq(OWNER_ID), eq("last"), any(), any());
    String[] participants = new String[] { "john" };

    assertSame(info, webConferencing.getSpaceEventInfo("mary", OWNER_ID, participants, new String[0]));
    assertSame(info, webConferencing.getSpaceEventInfo("paul", OWNER_ID, participants, new String[0]));
    assertNull(webConferencing.getSpaceEventInfo("eve", OWNER_ID, participants, new String[0]));
  }

  @Test
  void testSpaceEventInfoIsGivenOnlyToAUserWhoMayChangeTheEventWebConference() throws Exception {
    Space space = salesTeamHostingTheEvent();
    when(spaceService.isMember(space, "eve")).thenReturn(true);
    when(spaceService.canRedactOnSpace(space, "mary")).thenReturn(true);
    when(spaceService.canManageSpace(space, "root")).thenReturn(true);
    doReturn("last").when(webConferencing).findLastSpaceEventCallId(OWNER_ID);
    WebConferencingService.SpaceEventInfo info = mock(WebConferencingService.SpaceEventInfo.class);
    doReturn(info).when(webConferencing).spaceEventInfo(eq(OWNER_ID), eq("last"), any(), any());
    String[] participants = new String[] { "paul" };

    assertNull(webConferencing.getSpaceEventInfo("eve", OWNER_ID, participants, new String[0]));
    assertSame(info, webConferencing.getSpaceEventInfo("mary", OWNER_ID, participants, new String[0]));
    assertSame(info, webConferencing.getSpaceEventInfo("root", OWNER_ID, participants, new String[0]));
    verify(eventCalendarRights, never()).canCreateEventIn(anyLong(), anyLong());
  }

  @Test
  void testCallIsNotGivenToASpaceTheUserIsNotIn() throws Exception {
    asUser("eve");
    Space space = new Space();
    space.setPrettyName("space2");
    when(spaceService.getSpaceByPrettyName("space2")).thenReturn(space);
    doReturn(callOf("c1", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "eve"))).when(webConferencing).getCall("c1");

    assertThrows(CallArgumentException.class, () -> updateCallOwner("c1", "space2", WebConferencingService.OWNER_TYPE_SPACE));

    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
  }

  @Test
  void testCallIsNotGivenToAnEventWhoseWebConferenceTheUserMayNotChange() throws Exception {
    asUser("eve");
    maryHostingThePersonalEvent();
    userWithIdentity("eve", "8");
    doReturn(callOf("c1", group("100", WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"))).when(webConferencing).getCall("c1");

    assertThrows(CallArgumentException.class,
                 () -> updateCallOwner("c1", OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT));

    verify(webConferencing, never()).createOwner(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(), anyBoolean(),
                                                 anyBoolean());
  }

  @Test
  void testCallGivenToAnEventTheUserMayChangeGoesOn() throws Exception {
    asUser("mary");
    maryHostingThePersonalEvent();
    doReturn(callOf("c1", group("100", WebConferencingService.OWNER_TYPE_SPACEEVENT, "mary"))).when(webConferencing).getCall("c1");
    doThrow(new IllegalStateException("end of the test")).when(webConferencing)
                                                          .createOwner(eq(OWNER_ID),
                                                                       eq(WebConferencingService.OWNER_TYPE_SPACEEVENT),
                                                                       anyString(),
                                                                       anyBoolean(),
                                                                       anyBoolean(),
                                                                       anyBoolean(),
                                                                       anyBoolean());

    assertThrows(IllegalStateException.class, () -> updateCallOwner("c1", OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT));
  }

  @Test
  void testUpdateKeepingTheOwnerOfAnEventCallDoesNotAskForTheCreateRight() throws Exception {
    asUser("eve");
    doReturn(callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"))).when(webConferencing)
                                                                                                 .getCall("c1");
    doThrow(new IllegalStateException("end of the test")).when(webConferencing)
                                                          .createOwner(eq(OWNER_ID),
                                                                       eq(WebConferencingService.OWNER_TYPE_SPACEEVENT),
                                                                       anyString(),
                                                                       anyBoolean(),
                                                                       anyBoolean(),
                                                                       anyBoolean(),
                                                                       anyBoolean());

    assertThrows(IllegalStateException.class, () -> updateCallOwner("c1", OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT));
    verify(identityManager, never()).getIdentity(OWNER_ID);
  }

  @Test
  void testEventCallIsChangedOnlyByWhoMayChangeTheEventWebConference() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("eve", "8");
    CallInfo eventCall = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"));
    CallInfo spaceCall = callOf("c2", group("space1", WebConferencingService.OWNER_TYPE_SPACE, "eve"));

    assertTrue(webConferencing.canChangeCall(eventCall, "mary"));
    assertFalse(webConferencing.canChangeCall(eventCall, "eve"));
    assertFalse(webConferencing.canChangeCall(eventCall, null));
    assertTrue(webConferencing.canChangeCall(spaceCall, "eve"));
  }

  @Test
  void testEventCallIsChangedFromAnEventByWhoeverTheAgendaLetsEditThatEvent() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("eve", "8");
    when(eventCalendarRights.canUpdateEvent(42L, 5L, 8L)).thenReturn(true);
    when(eventCalendarRights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    CallInfo eventCall = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"));

    assertTrue(webConferencing.canChangeCall(eventCall, "eve", "42"));
    assertFalse(webConferencing.canChangeCall(eventCall, "eve", "43"));
    // without an event, or with an id that is not one, the calendar rule applies
    assertFalse(webConferencing.canChangeCall(eventCall, "eve", null));
    assertFalse(webConferencing.canChangeCall(eventCall, "eve", "42;1"));
    verify(eventCalendarRights).canUpdateEvent(42L, 5L, 8L);
    verify(eventCalendarRights).canUpdateEvent(43L, 5L, 8L);
    verify(eventCalendarRights, times(2)).canUpdateEvent(anyLong(), anyLong(), anyLong());
  }

  @Test
  void testSpaceEventCallIsChangedFromAnEventByWhoeverTheAgendaLetsEditThatEvent() throws Exception {
    salesTeamHostingTheEvent();
    Identity host = new Identity("space", "sales_team");
    host.setId(OWNER_ID);
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
    userWithIdentity("eve", "8");
    when(eventCalendarRights.canUpdateEvent(42L, 5L, 8L)).thenReturn(true);
    when(eventCalendarRights.eventConferenceUrls(42L)).thenReturn(List.of("https://site/jitsi/meet/c1"));
    CallInfo eventCall = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"));

    // eve may neither add content to the space nor manage it: only the agenda's edit right on the event lets her
    assertTrue(webConferencing.canChangeCall(eventCall, "eve", "42"));
    assertFalse(webConferencing.canChangeCall(eventCall, "eve", null));
    verify(eventCalendarRights, never()).canCreateEventIn(anyLong(), anyLong());
  }

  @Test
  void testEventCallIsNotChangedFromAnotherEventOfTheHostThatDoesNotHoldIt() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("eve", "8");
    when(eventCalendarRights.canUpdateEvent(44L, 5L, 8L)).thenReturn(true);
    CallInfo eventCall = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "eve"));

    assertFalse(webConferencing.canChangeCall(eventCall, "eve", "44"));
    verify(eventCalendarRights).eventConferenceUrls(44L);
  }

  @Test
  void testEventCallIsStillChangedByWhoMayCreateEventsInTheHostCalendarWhenTheAgendaRefusesTheEvent() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("mary", OWNER_ID);
    CallInfo eventCall = callOf("c1", group(OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "mary"));

    // an event deleted meanwhile, or moved to another calendar by its save, is refused by the agenda
    assertTrue(webConferencing.canChangeCall(eventCall, "mary", "42"));
    verify(eventCalendarRights).canUpdateEvent(42L, Long.parseLong(OWNER_ID), Long.parseLong(OWNER_ID));
    // a date of a series not saved on its own has no id of its own
    assertTrue(webConferencing.canChangeCall(eventCall, "mary", "0"));
    verify(eventCalendarRights, never()).canUpdateEvent(eq(0L), anyLong(), anyLong());
  }

  @Test
  void testCallOfAnEventIsCreatedFromItByAnAttendeeTheAgendaLetsUpdateIt() throws Exception {
    maryHostingThePersonalEvent();
    userWithIdentity("paul", "7");
    when(eventCalendarRights.canUpdateEvent(42L, 5L, 7L)).thenReturn(true);
    doReturn(null).when(webConferencing).findCallById("new", true);
    doThrow(new CallConflictException("end of the test")).when(webConferencing).invalidateCall("new", true);

    asUser("paul");
    assertThrows(CallConflictException.class,
                 () -> webConferencing.createCall("new", OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "Event",
                                                  "jitsi", List.of("paul"), null, false, null, null, "42"));
    assertThrows(CallArgumentException.class,
                 () -> webConferencing.createCall("new", OWNER_ID, WebConferencingService.OWNER_TYPE_SPACEEVENT, "Event",
                                                  "jitsi", List.of("paul"), null, false, null, null, null));

    verify(webConferencing).invalidateCall("new", true);
  }

  private void updateCallOwner(String callId, String ownerId, String ownerType) throws Exception {
    webConferencing.updateCall(callId, ownerId, ownerType, "Call", "jitsi", List.of("mary"), List.of(), null, null);
  }

  private void maryHostingThePersonalEvent() {
    Identity host = new Identity("organization", "mary");
    host.setId(OWNER_ID);
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(host);
  }

  private void userWithIdentity(String userName, String identityId) {
    Identity user = new Identity("organization", userName);
    user.setId(identityId);
    when(identityManager.getOrCreateUserIdentity(userName)).thenReturn(user);
  }

  private Space salesTeamHostingTheEvent() {
    Space space = new Space();
    space.setPrettyName("sales_team");
    when(identityManager.getIdentity(OWNER_ID)).thenReturn(new Identity("space", "sales_team"));
    when(spaceService.getSpaceByPrettyName("sales_team")).thenReturn(space);
    return space;
  }

  private void createSpaceEventCall(String id) throws Exception {
    webConferencing.createCall(id,
                               OWNER_ID,
                               WebConferencingService.OWNER_TYPE_SPACEEVENT,
                               "Event call",
                               "jitsi",
                               List.of("mary"),
                               List.of(),
                               true,
                               new Date(),
                               new Date());
  }

  private void inSpace1(String userId) {
    Space space = new Space();
    space.setPrettyName("space1");
    when(spaceService.getSpaceByPrettyName("space1")).thenReturn(space);
    when(spaceService.isMember(space, userId)).thenReturn(true);
  }

  private void asUser(String userId) {
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity(userId)));
  }

  private void createGroupCall(String id) throws Exception {
    webConferencing.createCall(id,
                               "space1",
                               WebConferencingService.OWNER_TYPE_SPACE,
                               "Space call",
                               "jitsi",
                               List.of("mary"),
                               List.of(),
                               true,
                               new Date(),
                               new Date());
  }

  private void createOneToOneCall(String id) throws Exception {
    String userId = ConversationState.getCurrent().getIdentity().getUserId();
    webConferencing.createCall(id,
                               userId,
                               WebConferencingService.OWNER_TYPE_USER,
                               "Call",
                               "jitsi",
                               List.of(userId, "peer"),
                               List.of(),
                               true,
                               new Date(),
                               new Date());
  }

  private CallInfo oneToOne(String id) {
    CallInfo call = callOf(id, new UserInfo("mary", "Mary", "Smith"));
    call.addParticipant(new UserInfo("mary", "Mary", "Smith"));
    call.addParticipant(new UserInfo("paul", "Paul", "Jones"));
    return call;
  }

  private CallInfo callOf(String id, IdentityInfo owner) {
    return new CallInfo(id, "Call", owner, "jitsi");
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

  private static ParticipantEntity participantRow(String id, String callId, String type) {
    ParticipantEntity row = new ParticipantEntity();
    row.setId(id);
    row.setCallId(callId);
    row.setType(type);
    row.setState(UserState.JOINED);
    return row;
  }
}
