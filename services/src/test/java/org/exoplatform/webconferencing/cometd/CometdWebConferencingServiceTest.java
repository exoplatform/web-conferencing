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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;

import org.cometd.annotation.server.RemoteCall;
import org.cometd.bayeux.server.ServerChannel;
import org.cometd.bayeux.server.ServerMessage;
import org.cometd.bayeux.server.ServerSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mortbay.cometd.continuation.EXoContinuationBayeux;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.webconferencing.CallInfo;
import org.exoplatform.webconferencing.GroupInfo;
import org.exoplatform.webconferencing.GuestInfo;
import org.exoplatform.webconferencing.IdentityInfo;
import org.exoplatform.webconferencing.InvalidCallException;
import org.exoplatform.webconferencing.UserInfo;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.webconferencing.client.ErrorInfo;
import org.exoplatform.webconferencing.dao.ParticipantDAO;
import org.exoplatform.webconferencing.support.CallLog;
import org.exoplatform.webconferencing.support.CallLogService;

/**
 * The call and log remote calls act only for the user their CometD session was opened for.
 */
public class CometdWebConferencingServiceTest {

  private static final String          SESSION_USER = "john";

  private static final String          OTHER_USER   = "mary";

  private static final String          SESSION_ID   = "session-john";

  private static final String          CALL_ID      = "call-1";

  private static final String          CALL_CHANNEL = CometdWebConferencingService.CALL_SUBSCRIPTION_CHANNEL_NAME + "/" + CALL_ID;

  private static final String          UNAUTHORIZED = ErrorInfo.clientError("Unauthorized user").asJSON();

  private EXoContinuationBayeux        exoBayeux;

  private WebConferencingService       webConferencing;

  private ServerSession                session;

  private CallLogService               callLogs;

  private CallLog                      callLog;

  private RemoteCall.Caller            caller;

  private CometdWebConferencingService cometdService;

  private final List<Runnable>         leavesAfterGrace = new ArrayList<>();

  @BeforeEach
  public void setUp() throws Exception {
    exoBayeux = mock(EXoContinuationBayeux.class);
    webConferencing = mock(WebConferencingService.class);
    // The service's own rule decides, on what the test stubs of the admission
    when(webConferencing.isOnCall(any(), anyString())).thenCallRealMethod();
    when(webConferencing.isOnCallAsMember(any(), anyString())).thenCallRealMethod();
    // a participant's stored row, which the real rule reads, is absent unless a test stubs it
    ReflectionTestUtils.setField(webConferencing, "participantsStorage", mock(ParticipantDAO.class));
    when(webConferencing.canChangeCall(any(), anyString(), any())).thenReturn(true);
    session = mock(ServerSession.class);
    when(exoBayeux.isSubscribed(SESSION_USER, SESSION_ID)).thenReturn(true);
    callLogs = mock(CallLogService.class);
    callLog = mock(CallLog.class);
    when(callLogs.getLog()).thenReturn(callLog);
    ServerSession session = mock(ServerSession.class);
    when(session.getId()).thenReturn(SESSION_ID);
    caller = mock(RemoteCall.Caller.class);
    when(caller.getServerSession()).thenReturn(session);
    // The constructor reads the cluster profile: answered here, so that no Kernel container is started
    try (MockedStatic<ExoContainer> exoContainer = mockStatic(ExoContainer.class)) {
      exoContainer.when(() -> ExoContainer.hasProfile("cluster")).thenReturn(false);
      cometdService = new CometdWebConferencingService(mock(IdentityRegistry.class),
                                                       mock(OrganizationService.class),
                                                       webConferencing,
                                                       exoBayeux,
                                                       mock(CacheService.class),
                                                       callLogs) {
        @Override
        protected ExecutorService createThreadExecutor(String threadNamePrefix, int maxFactor, int queueFactor) {
          return mock(ExecutorService.class);
        }

        @Override
        protected void afterLeaveGrace(Runnable task) {
          leavesAfterGrace.add(task);
        }
      };
    }
  }

  @Test
  public void testCallCommandOfTheSessionUserIsProcessed() {
    cometdService.service.rcCalls(caller, callArguments(SESSION_USER));

    verify(cometdService.callHandlers).submit(any(Runnable.class));
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testCallCommandForAnotherUserIsRefused() {
    cometdService.service.rcCalls(caller, callArguments(OTHER_USER));

    verify(caller).failure(UNAUTHORIZED);
    verify(cometdService.callHandlers, never()).submit(any(Runnable.class));
  }

  @Test
  public void testLogOfTheSessionUserIsWritten() {
    cometdService.service.rcLogs(caller, logArguments(SESSION_USER));

    verify(callLog).info(contains(SESSION_USER + "-client-1 call started"), nullable(LocalDateTime.class));
    verify(caller).result(CometdWebConferencingService.LOG_OK);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testLogForAnotherUserIsRefused() {
    cometdService.service.rcLogs(caller, logArguments(OTHER_USER));

    verify(caller).failure(UNAUTHORIZED);
    verify(callLog, never()).info(anyString(), nullable(LocalDateTime.class));
    verify(callLogs, never()).getLog();
  }

  @Test
  public void testStopOfACallByAUserWhoIsNotOnItIsRefusedAndTheCallIsUnchanged() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "update", Map.of("state", "stopped"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testStartOfACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "update", Map.of("state", "started"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).startCall(anyString(), anyString());
  }

  @Test
  public void testJoinOfACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "update", Map.of("state", "joined"), true);

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).joinCall(anyString(), anyString(), anyString());
  }

  @Test
  public void testDeleteOfACallByAUserWhoIsNotOnItIsRefusedAndTheCallIsUnchanged() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testAddGuestToACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", "guest-1"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).addGuest(anyString(), anyString());
  }

  @Test
  public void testUpdateOfTheInvitesOfACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "update_invites", Map.of("invites", new ArrayList<>()));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).updateInvites(anyString(), any());
  }

  @Test
  public void testUpdateOfACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    runCallCommand(SESSION_USER, "update", Map.of("participants", new ArrayList<>(List.of("john"))));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).updateParticipants(anyString(), any());
  }

  @Test
  public void testReadOfACallByAUserWhoIsNotOnItIsRefused() throws Exception {
    CallInfo call = callOf(spaceWithMembers("mary"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    runCallCommand(SESSION_USER, "get", Map.of());

    verify(caller).failure(UNAUTHORIZED);
    verify(caller, never()).result(nullable(Object.class));
  }

  @Test
  public void testGuestWithTheInvitationOfACallAddsThemselvesToIt() throws Exception {
    CallInfo call = callOf(spaceWithMembers("mary"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.checkInvite(CALL_ID, "invite-1", SESSION_USER)).thenReturn(true);
    when(webConferencing.addGuest(CALL_ID, SESSION_USER)).thenReturn(call);

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", SESSION_USER, "inviteId", "invite-1"));

    verify(webConferencing).addGuest(CALL_ID, SESSION_USER);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testGuestWithTheInvitationOfACallCannotAddSomeoneElse() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));
    when(webConferencing.checkInvite(CALL_ID, "invite-1", SESSION_USER)).thenReturn(true);

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", "guest-1", "inviteId", "invite-1"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).addGuest(anyString(), anyString());
  }

  @Test
  public void testGuestOfACallIsRefusedItsDeletion() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callWithGuest(SESSION_USER));

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testGuestOfACallIsRefusedItsStop() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callWithGuest(SESSION_USER));

    runCallCommand(SESSION_USER, "update", Map.of("state", "stopped"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testGuestOfACallIsRefusedItsRestart() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callWithGuest(SESSION_USER));

    runCallCommand(SESSION_USER, "update", Map.of("state", "started"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).startCall(anyString(), anyString());
  }

  @Test
  public void testGuestOfACallIsRefusedTheUpdateOfItsInvites() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callWithGuest(SESSION_USER));

    runCallCommand(SESSION_USER, "update_invites", Map.of("invites", new ArrayList<>()));

    verify(caller).failure(UNAUTHORIZED);
  }

  @Test
  public void testGuestOfACallIsRefusedAddingSomeoneElse() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callWithGuest(SESSION_USER));

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", "guest-2"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).addGuest(anyString(), anyString());
  }

  @Test
  public void testGuestOfACallReadsIt() throws Exception {
    CallInfo call = callWithGuest(SESSION_USER);
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    runCallCommand(SESSION_USER, "get", Map.of());

    verify(caller, never()).failure(UNAUTHORIZED);
    verify(caller).result(nullable(Object.class));
  }

  @Test
  public void testGuestOfACallJoinsIt() throws Exception {
    CallInfo call = callWithGuest(SESSION_USER);
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    runCallCommand(SESSION_USER, "update", Map.of("state", "joined"), true);

    verify(caller, never()).failure(UNAUTHORIZED);
    verify(webConferencing).joinCall(eq(CALL_ID), eq(SESSION_USER), anyString());
  }

  @Test
  public void testRightThatCannotBeReadIsAnsweredAsAServerError() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenThrow(new InvalidCallException("unreadable"));

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(caller).failure(ErrorInfo.serverError("Error checking the right on the call").asJSON());
    verify(caller, never()).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testOwnerOfACallDeletesIt() throws Exception {
    CallInfo call = callOf(new UserInfo(SESSION_USER, "John", "Smith"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.stopCall(CALL_ID, true)).thenReturn(call);

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(webConferencing).stopCall(CALL_ID, true);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testParticipantOfACallStartsIt() throws Exception {
    CallInfo call = callOf(new UserInfo(OTHER_USER, "Mary", "Smith"));
    call.addParticipant(new UserInfo(SESSION_USER, "John", "Smith"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.startCall(eq(CALL_ID), any())).thenReturn(call);

    runCallCommand(SESSION_USER, "update", Map.of("state", "started"));

    verify(webConferencing).startCall(eq(CALL_ID), any());
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testParticipantOfACallStopsIt() throws Exception {
    CallInfo call = callOf(new UserInfo(OTHER_USER, "Mary", "Smith"));
    call.addParticipant(new UserInfo(SESSION_USER, "John", "Smith"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.stopCall(CALL_ID, false)).thenReturn(call);

    runCallCommand(SESSION_USER, "update", Map.of("state", "stopped"));

    verify(webConferencing).stopCall(CALL_ID, false);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testMemberOfTheSpaceOfACallDeletesIt() throws Exception {
    CallInfo call = callOf(spaceWithMembers(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.stopCall(CALL_ID, true)).thenReturn(call);

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(webConferencing).stopCall(CALL_ID, true);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testAttendeeOfAnEventCallWhoMayNotChangeItIsRefusedItsDeletion() throws Exception {
    attendeeOfAnEventCallWhoMayNotChangeIt();

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testAttendeeOfAnEventCallWhoMayNotChangeItIsRefusedTheUpdateOfItsInvites() throws Exception {
    attendeeOfAnEventCallWhoMayNotChangeIt();

    runCallCommand(SESSION_USER, "update_invites", Map.of("invites", new ArrayList<>()));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).updateInvites(anyString(), any());
  }

  @Test
  public void testAttendeeOfAnEventCallWhoMayNotChangeItIsRefusedTheUpdateOfItsParticipants() throws Exception {
    attendeeOfAnEventCallWhoMayNotChangeIt();

    runCallCommand(SESSION_USER, "update", Map.of("participants", new ArrayList<>(List.of("john"))));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).updateParticipants(anyString(), any());
  }

  @Test
  public void testAttendeeOfAnEventCallWhoMayNotChangeItStillStopsItsCallState() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.canChangeCall(call, SESSION_USER, null)).thenReturn(false);
    when(webConferencing.stopCall(CALL_ID, false)).thenReturn(call);

    runCallCommand(SESSION_USER, "update", Map.of("state", "stopped"));

    verify(webConferencing).stopCall(CALL_ID, false);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testUserWhoMayChangeAnEventCallDeletesIt() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.stopCall(CALL_ID, true)).thenReturn(call);

    runCallCommand(SESSION_USER, "delete", Map.of());

    verify(webConferencing).canChangeCall(call, SESSION_USER, null);
    verify(webConferencing).stopCall(CALL_ID, true);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testDeleteFromAnEventAsksTheChangeRightOfThatEvent() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.canChangeCall(call, SESSION_USER, "42")).thenReturn(false);

    runCallCommand(SESSION_USER, "delete", Map.of("eventId", "42"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).stopCall(anyString(), anyBoolean());
  }

  @Test
  public void testDeleteFromAnEventSendingItsIdAsANumberAsksTheChangeRightOfThatEvent() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.canChangeCall(call, SESSION_USER, "42")).thenReturn(false);

    runCallCommand(SESSION_USER, "delete", Map.of("eventId", 42L));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing).canChangeCall(call, SESSION_USER, "42");
  }

  @Test
  public void testUpdateFromAnEventAsksTheChangeRightOfThatEvent() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.canChangeCall(call, SESSION_USER, "42")).thenReturn(false);

    runCallCommand(SESSION_USER, "update", Map.of("info", Map.of("eventId", "42", "participants", "john")));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing).canChangeCall(call, SESSION_USER, "42");
  }

  @Test
  public void testAttendeeWhoMayNotChangeAnEventCallAddsOnlyThemselvesAsGuest() throws Exception {
    attendeeOfAnEventCallWhoMayNotChangeIt();

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", "guest-1"));

    verify(caller).failure(UNAUTHORIZED);
    verify(webConferencing, never()).addGuest(anyString(), anyString());
  }

  @Test
  public void testAttendeeOfAnEventCallAddsThemselvesAsGuest() throws Exception {
    attendeeOfAnEventCallWhoMayNotChangeIt();

    runCallCommand(SESSION_USER, "add_guest", Map.of("guestId", SESSION_USER));

    verify(webConferencing).addGuest(CALL_ID, SESSION_USER);
  }

  @Test
  public void testLeaveOfACallIsNotRefusedToAUserWhoIsNotOnIt() throws Exception {
    CallInfo call = callOf(spaceWithMembers("mary"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.leaveCall(CALL_ID, SESSION_USER, "client-1")).thenReturn(call);

    runCallCommand(SESSION_USER, "update", Map.of("state", "leaved"));

    verify(webConferencing).leaveCall(CALL_ID, SESSION_USER, "client-1");
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testHostOrSuperManagerAdmittedByTheServiceReadsTheCall() throws Exception {
    CallInfo call = callOf(spaceWithMembers("mary"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.isAdmittedOnCall(call, SESSION_USER)).thenReturn(true);

    runCallCommand(SESSION_USER, "get", Map.of());

    verify(webConferencing).isAdmittedOnCall(call, SESSION_USER);
    verify(caller, never()).failure(UNAUTHORIZED);
  }

  @Test
  public void testReadOfACallByAUserOnItReadsTheCallOnce() throws Exception {
    CallInfo call = callOf(spaceWithMembers(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);

    runCallCommand(SESSION_USER, "get", Map.of());

    verify(webConferencing, times(1)).getCall(CALL_ID);
    verify(caller).result(any());
  }

  @Test
  public void testUserNotOnACallIsRefusedItsChannel() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    ServerChannel channel = subscribeToCallChannel(CALL_CHANNEL, SESSION_USER);

    verify(channel).unsubscribe(session);
    verify(session).deliver(any(), eq(CALL_CHANNEL), eq(ErrorInfo.accessError("Unauthorized user").asJSON()), any());
    assertNull(cometdService.service.getCallChannelContext(CALL_CHANNEL));
  }

  @Test
  public void testUserOnACallKeepsItsChannel() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers(SESSION_USER)));

    ServerChannel channel = subscribeToCallChannel(CALL_CHANNEL, SESSION_USER);

    verify(channel, never()).unsubscribe(session);
    assertNotNull(cometdService.service.getCallChannelContext(CALL_CHANNEL));
  }

  @Test
  public void testUserAdmittedByTheServiceKeepsTheChannelOfACall() throws Exception {
    CallInfo call = callOf(spaceWithMembers("mary"));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.isAdmittedOnCall(call, SESSION_USER)).thenReturn(true);

    ServerChannel channel = subscribeToCallChannel(CALL_CHANNEL, SESSION_USER);

    verify(channel, never()).unsubscribe(session);
    assertNotNull(cometdService.service.getCallChannelContext(CALL_CHANNEL));
  }

  @Test
  public void testUserOnACallWhoUnsubscribedDuringTheCheckLeavesItAfterTheGrace() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers(SESSION_USER)));

    subscribeToCallChannel(CALL_CHANNEL, SESSION_USER, false);

    assertEquals(1, leavesAfterGrace.size());
    leavesAfterGrace.get(0).run();
    ArgumentCaptor<Runnable> submitted = ArgumentCaptor.forClass(Runnable.class);
    verify(cometdService.callHandlers, times(2)).submit(submitted.capture());
    ((CometdWebConferencingService.CallService.ContainerCommand) submitted.getValue()).execute(mock(ExoContainer.class));
    verify(webConferencing).leaveCallFromClient(CALL_ID, SESSION_USER, "client-1");
  }

  @Test
  public void testUserOnACallStillSubscribedAfterTheCheckDoesNotLeaveIt() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers(SESSION_USER)));

    subscribeToCallChannel(CALL_CHANNEL, SESSION_USER);

    assertTrue(leavesAfterGrace.isEmpty());
  }

  @Test
  public void testChannelOfACallThatDoesNotExistIsRefused() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(null);

    ServerChannel channel = subscribeToCallChannel(CALL_CHANNEL, SESSION_USER);

    verify(channel).unsubscribe(session);
    assertNull(cometdService.service.getCallChannelContext(CALL_CHANNEL));
  }

  @Test
  public void testChannelOfAllCallsIsRefused() throws Exception {
    ServerChannel channel = subscribeToCallChannel(CometdWebConferencingService.CALL_SUBSCRIPTION_CHANNEL_NAME_ALL,
                                                   SESSION_USER);

    verify(channel).unsubscribe(session);
    verify(cometdService.callHandlers, never()).submit(any(Runnable.class));
  }

  @Test
  public void testChannelOfACallIsRefusedToAUserNotOfTheSession() throws Exception {
    when(webConferencing.getCall(CALL_ID)).thenReturn(callOf(spaceWithMembers("mary")));

    ServerChannel channel = subscribeToCallChannel(CALL_CHANNEL, "mary");

    verify(channel).unsubscribe(session);
    verify(cometdService.callHandlers, never()).submit(any(Runnable.class));
  }

  private ServerChannel subscribeToCallChannel(String channelId, String userId) {
    return subscribeToCallChannel(channelId, userId, true);
  }

  private ServerChannel subscribeToCallChannel(String channelId, String userId, boolean subscribedAfterTheCheck) {
    ServerChannel channel = mock(ServerChannel.class);
    when(channel.getId()).thenReturn(channelId);
    when(channel.getSubscribers()).thenReturn(subscribedAfterTheCheck ? Set.of(session) : Set.of());
    when(session.getId()).thenReturn(SESSION_ID);
    ServerMessage message = mock(ServerMessage.class);
    when(message.get("exoId")).thenReturn(userId);
    when(message.get("exoClientId")).thenReturn("client-1");
    when(message.get("exoContainerName")).thenReturn("portal");
    cometdService.service.new ClientChannelListener().channelAdded(channel);
    ArgumentCaptor<ServerChannel.ServerChannelListener> listener = ArgumentCaptor.forClass(ServerChannel.ServerChannelListener.class);
    verify(channel).addListener(listener.capture());
    ((ServerChannel.SubscriptionListener) listener.getValue()).subscribed(session, channel, message);
    ArgumentCaptor<Runnable> submitted = ArgumentCaptor.forClass(Runnable.class);
    try {
      verify(cometdService.callHandlers).submit(submitted.capture());
    } catch (AssertionError e) {
      return channel; // refused before the check of the call
    }
    ExoContainer container = mock(ExoContainer.class);
    when(container.getComponentInstanceOfType(WebConferencingService.class)).thenReturn(webConferencing);
    ((CometdWebConferencingService.CallService.ContainerCommand) submitted.getValue()).execute(container);
    return channel;
  }

  private void runCallCommand(String userId, String command, Map<String, Object> extra) {
    runCallCommand(userId, command, extra, false);
  }

  private void runCallCommand(String userId, String command, Map<String, Object> extra, boolean keepState) {
    when(exoBayeux.isSubscribed(userId, SESSION_ID)).thenReturn(true);
    Map<String, Object> arguments = callArguments(userId);
    if (!keepState) {
      arguments.remove("state");
    }
    arguments.put("command", command);
    arguments.putAll(extra);
    cometdService.service.rcCalls(caller, arguments);
    ArgumentCaptor<Runnable> submitted = ArgumentCaptor.forClass(Runnable.class);
    verify(cometdService.callHandlers).submit(submitted.capture());
    ExoContainer container = mock(ExoContainer.class);
    IdentityRegistry registry = mock(IdentityRegistry.class);
    when(registry.getIdentity(userId)).thenReturn(mock(Identity.class));
    when(container.getComponentInstanceOfType(IdentityRegistry.class)).thenReturn(registry);
    when(container.getComponentInstanceOfType(WebConferencingService.class)).thenReturn(webConferencing);
    ((CometdWebConferencingService.CallService.ContainerCommand) submitted.getValue()).execute(container);
  }

  private CallInfo callOf(IdentityInfo owner) {
    return new CallInfo(CALL_ID, "Call", owner, "jitsi");
  }

  private GroupInfo spaceWithMembers(String... userIds) {
    return new TestSpace(userIds);
  }

  /** A space owner the JSON generator can read, as it reads a call answered to the client. */
  public static class TestSpace extends GroupInfo {

    public TestSpace(String... userIds) {
      super("space1", "Space 1");
      for (String userId : userIds) {
        addMember(new UserInfo(userId, userId, userId));
      }
    }

    @Override
    public String getType() {
      return WebConferencingService.OWNER_TYPE_SPACE;
    }
  }

  private void attendeeOfAnEventCallWhoMayNotChangeIt() throws Exception {
    CallInfo call = callOf(new TestEvent(SESSION_USER));
    when(webConferencing.getCall(CALL_ID)).thenReturn(call);
    when(webConferencing.canChangeCall(call, SESSION_USER, null)).thenReturn(false);
  }

  /** An event owner the JSON generator can read, as it reads a call answered to the client. */
  public static class TestEvent extends GroupInfo {

    public TestEvent(String... userIds) {
      super("5", "Event");
      for (String userId : userIds) {
        addMember(new UserInfo(userId, userId, userId));
      }
    }

    @Override
    public String getType() {
      return WebConferencingService.OWNER_TYPE_SPACEEVENT;
    }
  }

  private Map<String, Object> callArguments(String userId) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("exoId", userId);
    arguments.put("exoClientId", "client-1");
    arguments.put("exoContainerName", "portal");
    arguments.put("id", CALL_ID);
    arguments.put("command", "update");
    arguments.put("state", "joined");
    return arguments;
  }

  private Map<String, Object> logArguments(String userId) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("exoId", userId);
    arguments.put("exoClientId", "client-1");
    arguments.put("level", CallLog.INFO_LEVEL);
    arguments.put("timestamp", "2026-11-09T20:00:00.000Z");
    arguments.put("data", "call started");
    return arguments;
  }

  private CallInfo callWithGuest(String guestId) {
    CallInfo call = callOf(spaceWithMembers("mary"));
    call.addParticipant(new GuestInfo(guestId));
    return call;
  }
}
