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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.web.security.codec.CodecInitializer;
import org.exoplatform.webconferencing.dao.CallDAO;
import org.exoplatform.webconferencing.dao.ParticipantDAO;
import org.exoplatform.webconferencing.domain.CallEntity;
import org.exoplatform.webconferencing.domain.ParticipantEntity;

/**
 * A server that starts alone ends every call a previous run left started. In a
 * cluster, a call may run on another server: the start ends no call, and once the
 * other servers answered, the calls no client is subscribed to are ended, the
 * participants of the others keep only their subscribed clients, and a call
 * nobody then stays joined in is ended too.
 */
class WebConferencingServiceStartTest {

  private static final String    CALL_ID = "jitsi-call-1";

  private static final String    ALICE   = "alice";

  private static final String    JOHN    = "john";

  private CallDAO                callStorage;

  private ParticipantDAO         participantsStorage;

  private WebConferencingService service;

  private long                   createdAfter;

  private long                   createdBefore;

  @BeforeEach
  void setUp() {
    callStorage = mock(CallDAO.class);
    participantsStorage = mock(ParticipantDAO.class);
    InitParams initParams = mock(InitParams.class);
    PropertiesParam jwtParams = new PropertiesParam();
    jwtParams.setProperty(WebConferencingService.SECRET_KEY, "secret");
    when(initParams.getPropertiesParam(WebConferencingService.JWT_CONFIGURATION_PROPERTIES)).thenReturn(jwtParams);
    ListenerService listenerService = mock(ListenerService.class);
    CodecInitializer codecInitializer = mock(CodecInitializer.class);
    createdAfter = System.currentTimeMillis();
    WebConferencingService created = new WebConferencingService(null,
                                                                null,
                                                                listenerService,
                                                                null,
                                                                callStorage,
                                                                participantsStorage,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                initParams,
                                                                null,
                                                                codecInitializer,
                                                                mock(InstallationSecretService.class));
    createdBefore = System.currentTimeMillis();
    service = spy(created);
  }

  @Test
  void aServerAloneEndsEveryStartedCallAtItsStart() throws Exception {
    List<CallEntity> started = List.of(call("running", new Date(createdBefore + 60_000)));
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenReturn(started);

    start(false);

    verify(participantsStorage).updateParticipantStateByCallId(UserState.LEAVED, "running");
    verify(callStorage).updateStartedCallState(CallState.STOPPED);
  }

  @Test
  void aServerOfAClusterEndsNoCallAtItsStartAndStillDeletesTheOldOnes() throws Exception {
    start(true);

    verify(service).deleteAllUserCalls();
    verify(callStorage, never()).findGroupCallsByState(anyString());
    verify(callStorage, never()).updateStartedCallState(anyString());
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), anyString());
  }

  @Test
  void onlyTheCallsNoClientHoldsStartedBeforeTheServerAreEnded() {
    List<CallEntity> started = List.of(call("held", new Date(createdAfter - 60_000)),
                                       call("left", new Date(createdAfter - 60_000)),
                                       call("no-date", null),
                                       call("within-the-precision",
                                            new Date(createdAfter - WebConferencingService.LAST_DATE_PRECISION / 2)),
                                       call("recent", new Date(createdBefore + 60_000)),
                                       call("recent-held", new Date(createdBefore + 60_000)));
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenReturn(started);
    when(participantsStorage.findCallParts("held")).thenReturn(List.of(participant(JOHN, UserState.JOINED, "tab")));
    // A one to one call is none of the group calls read
    Map<String, Map<String, Set<String>>> held = Map.of("held", Map.of(JOHN, Set.of("tab")),
                                                        "recent-held", Map.of(JOHN, Set.of("tab")),
                                                        "one-to-one", Map.of(JOHN, Set.of("tab")));

    endCallsLeftStarted(held);

    ArgumentCaptor<Date> latestStart = ArgumentCaptor.forClass(Date.class);
    verify(callStorage).updateStartedCallState(eq(CallState.STOPPED), latestStart.capture(), eq(held.keySet()));
    // The participants' statement checks the call against the same date as the calls' one
    verify(participantsStorage).updateParticipantStateByCallId(UserState.LEAVED, "left", latestStart.getValue());
    verify(participantsStorage).updateParticipantStateByCallId(UserState.LEAVED, "no-date", latestStart.getValue());
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), eq("held"), any());
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), eq("within-the-precision"), any());
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), eq("recent"), any());
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), anyString());
    verify(participantsStorage).findCallParts("held");
    verify(participantsStorage, never()).findCallParts("recent-held");
    long start = latestStart.getValue().getTime() + WebConferencingService.LAST_DATE_PRECISION;
    assertTrue(start >= createdAfter && start <= createdBefore, "The calls started since the server started are kept");
    verify(callStorage, never()).updateStartedCallState(anyString());
  }

  @Test
  void theParticipantsOfAKeptCallKeepOnlyTheirSubscribedClients() throws Exception {
    ParticipantEntity several = participant(ALICE, UserState.JOINED, "gone-tab,open-tab");
    ParticipantEntity subscribed = participant(JOHN, UserState.JOINED, "*starter-page,open-window");
    ParticipantEntity starter = participant("pete", UserState.JOINED, "*starter-page");
    ParticipantEntity elsewhere = participant("mary", UserState.JOINED, "gone-window");
    ParticipantEntity noClient = participant("nina", UserState.JOINED, null);
    ParticipantEntity invited = participant("anne", UserState.INVITED, null);
    ParticipantEntity kept = participant("bob", UserState.JOINED, "*kept-page");
    leftStarted(several, subscribed, starter, elsewhere, noClient, invited, kept);

    endCallsLeftStarted(Map.of(CALL_ID,
                               Map.of(ALICE,
                                      Set.of("open-tab"),
                                      JOHN,
                                      Set.of("open-window"),
                                      "nina",
                                      Set.of(""),
                                      "anne",
                                      Set.of("x"),
                                      "bob",
                                      Set.of("kept-page"))));

    assertParticipant(several, UserState.JOINED, "open-tab");
    assertParticipant(subscribed, UserState.JOINED, "open-window");
    assertParticipant(starter, UserState.LEAVED, null);
    assertParticipant(elsewhere, UserState.LEAVED, null);
    assertParticipant(noClient, UserState.LEAVED, null);
    assertParticipant(invited, UserState.INVITED, null);
    assertParticipant(kept, UserState.JOINED, "*kept-page");
    verify(callStorage).updateStartedCallState(eq(CallState.STOPPED), any(Date.class), eq(Set.of(CALL_ID)));
    verify(participantsStorage).update(several);
    verify(participantsStorage).update(starter);
    verify(participantsStorage).update(noClient);
    verify(participantsStorage, never()).update(invited);
    verify(participantsStorage, never()).update(kept);
    verify(service, never()).fireUserCallStateChanged(anyString(),
                                                      anyString(),
                                                      anyString(),
                                                      anyString(),
                                                      anyString(),
                                                      anyString());
    verify(service, never()).fireUserCallLeaved(anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
  }

  @Test
  void theStorageIsUsedInARequestOfThePortalContainer() {
    AtomicBoolean inRequest = new AtomicBoolean();
    List<Boolean> used = new ArrayList<>();
    PortalContainer portal = mock(PortalContainer.class);
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenAnswer(invocation -> {
      used.add(inRequest.get());
      return List.of(call("left", null), call(CALL_ID, null));
    });
    when(participantsStorage.updateParticipantStateByCallId(anyString(), anyString(), any())).thenAnswer(invocation -> {
      used.add(inRequest.get());
      return 1;
    });
    when(participantsStorage.findCallParts(CALL_ID)).thenAnswer(invocation -> {
      used.add(inRequest.get());
      return List.of();
    });
    when(callStorage.updateStartedCallState(anyString(), any(), any())).thenAnswer(invocation -> {
      used.add(inRequest.get());
      return 1;
    });

    try (MockedStatic<PortalContainer> containers = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> requests = mockStatic(RequestLifeCycle.class)) {
      containers.when(PortalContainer::getInstance).thenReturn(portal);
      requests.when(() -> RequestLifeCycle.begin(portal)).then(invocation -> {
        inRequest.set(true);
        return null;
      });
      requests.when(RequestLifeCycle::end).then(invocation -> {
        inRequest.set(false);
        return null;
      });

      service.endCallsLeftStarted(Map.of(CALL_ID, Map.of()));
    }

    assertEquals(List.of(true, true, true, true, true), used);
    assertTrue(!inRequest.get(), "The request ends");
  }

  @Test
  void aStorageFailureIsNotThrownAndTheRequestEnds() {
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenThrow(new IllegalStateException("no storage"));

    endCallsLeftStarted(Map.of());

    verify(callStorage, never()).updateStartedCallState(anyString(), any(), any());
  }

  @Test
  void aHeldCallNobodyStaysJoinedInIsEnded() throws Exception {
    // alice's page was on the server that restarted, the subscribed page is the one of john, who left
    ParticipantEntity alice = participant(ALICE, UserState.JOINED, "alice-window");
    ParticipantEntity john = participant(JOHN, UserState.LEAVED, null);
    leftStarted(alice, john);

    endCallsLeftStarted(Map.of(CALL_ID, Map.of(JOHN, Set.of("john-window"))));

    assertParticipant(alice, UserState.LEAVED, null);
    verify(participantsStorage).updateParticipantStateByCallId(eq(UserState.LEAVED), eq(CALL_ID), any(Date.class));
    verify(callStorage).updateStartedCallState(eq(CallState.STOPPED), any(Date.class), eq(Set.of()));
  }

  @Test
  void aHeldCallSomebodyStaysJoinedInIsKept() throws Exception {
    ParticipantEntity john = participant(JOHN, UserState.JOINED, "john-window");
    ParticipantEntity alice = participant(ALICE, UserState.JOINED, "alice-window");
    leftStarted(john, alice);

    endCallsLeftStarted(Map.of(CALL_ID, Map.of(JOHN, Set.of("john-window"))));

    assertParticipant(john, UserState.JOINED, "john-window");
    assertParticipant(alice, UserState.LEAVED, null);
    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), anyString(), any());
    verify(callStorage).updateStartedCallState(eq(CallState.STOPPED), any(Date.class), eq(Set.of(CALL_ID)));
  }

  @Test
  void aHeldCallWhoseParticipantsCannotBeReadIsKept() {
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenReturn(List.of(call(CALL_ID, null)));
    when(participantsStorage.findCallParts(CALL_ID)).thenThrow(new IllegalStateException("no storage"));

    endCallsLeftStarted(Map.of(CALL_ID, Map.of(JOHN, Set.of("john-window"))));

    verify(participantsStorage, never()).updateParticipantStateByCallId(anyString(), anyString(), any());
    verify(callStorage).updateStartedCallState(eq(CallState.STOPPED), any(Date.class), eq(Set.of(CALL_ID)));
  }

  @Test
  void afterARestartAGroupCallStopsWhenTheLastSubscribedParticipantLeaves() throws Exception {
    // alice's page was on the server that restarted, john's page is subscribed on another one
    ParticipantEntity alice = participant(ALICE, UserState.JOINED, "alice-window");
    ParticipantEntity john = participant(JOHN, UserState.JOINED, "john-window");
    leftStarted(alice, john);
    endCallsLeftStarted(Map.of(CALL_ID, Map.of(JOHN, Set.of("john-window"))));

    service.leaveCallFromClient(CALL_ID, JOHN, "john-window");

    assertParticipant(alice, UserState.LEAVED, null);
    assertParticipant(john, UserState.LEAVED, null);
    verify(service).stopCall(any(CallInfo.class), eq(JOHN), eq(false));
  }

  private void start(boolean cluster) throws Exception {
    // Deletes the old one to one calls in a transaction, which needs a container
    doReturn(0).when(service).deleteAllUserCalls();
    ExoContainer current = mock(ExoContainer.class);
    PortalContainer portal = mock(PortalContainer.class);
    try (MockedStatic<ExoContainer> containers = mockStatic(ExoContainer.class);
         MockedStatic<ExoContainerContext> contexts = mockStatic(ExoContainerContext.class);
         MockedStatic<PortalContainer> portals = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> requests = mockStatic(RequestLifeCycle.class)) {
      containers.when(() -> ExoContainer.hasProfile("cluster")).thenReturn(cluster);
      contexts.when(ExoContainerContext::getCurrentContainer).thenReturn(current);
      portals.when(PortalContainer::getInstance).thenReturn(portal);

      service.start();
    }
  }

  private void endCallsLeftStarted(Map<String, Map<String, Set<String>>> held) {
    try (MockedStatic<PortalContainer> containers = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> requests = mockStatic(RequestLifeCycle.class)) {
      service.endCallsLeftStarted(held);

      requests.verify(RequestLifeCycle::end);
    }
  }

  /** A space call a previous run left started, read and saved from the given participant rows. */
  private void leftStarted(ParticipantEntity... rows) throws Exception {
    when(callStorage.findGroupCallsByState(CallState.STARTED)).thenReturn(List.of(call(CALL_ID, null)));
    when(participantsStorage.findCallParts(CALL_ID)).thenReturn(List.of(rows));
    doAnswer(invocation -> {
      CallInfo call = new CallInfo(CALL_ID, "Call", space(), "jitsi");
      call.setState(CallState.STARTED);
      for (ParticipantEntity row : rows) {
        UserInfo user = new UserInfo(row.getId(), row.getId(), row.getId());
        user.setState(row.getState());
        user.setClientId(row.getClientId());
        call.addParticipant(user);
      }
      return call;
    }).when(service).getCall(CALL_ID);
    doAnswer(invocation -> {
      UserInfo user = invocation.getArgument(1);
      for (ParticipantEntity row : rows) {
        if (row.getId().equals(user.getId())) {
          row.setState(user.getState());
          row.setClientId(user.getClientId());
        }
      }
      return null;
    }).when(service).updateParticipant(anyString(), any(UserInfo.class));
    doNothing().when(service).stopCall(any(CallInfo.class), anyString(), anyBoolean());
  }

  private void assertParticipant(ParticipantEntity participant, String state, String clientIds) {
    assertEquals(state, participant.getState(), participant.getId());
    if (clientIds == null) {
      assertNull(participant.getClientId(), participant.getId());
    } else {
      assertEquals(clientIds, participant.getClientId(), participant.getId());
    }
  }

  private ParticipantEntity participant(String userId, String state, String clientIds) {
    ParticipantEntity participant = new ParticipantEntity();
    participant.setId(userId);
    participant.setCallId(CALL_ID);
    participant.setType(UserInfo.TYPE_NAME);
    participant.setState(state);
    participant.setClientId(clientIds);
    return participant;
  }

  private GroupInfo space() {
    return new GroupInfo("space1", "Space 1") {
      @Override
      public String getType() {
        return WebConferencingService.OWNER_TYPE_SPACE;
      }
    };
  }

  private CallEntity call(String callId, Date lastDate) {
    CallEntity entity = new CallEntity();
    entity.setId(callId);
    entity.setState(CallState.STARTED);
    entity.setLastDate(lastDate);
    return entity;
  }
}
