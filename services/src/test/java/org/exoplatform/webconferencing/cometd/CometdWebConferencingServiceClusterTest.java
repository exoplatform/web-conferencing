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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.cometd.annotation.server.ServerAnnotationProcessor;
import org.cometd.bayeux.Message;
import org.cometd.bayeux.client.ClientSessionChannel;
import org.cometd.bayeux.server.LocalSession;
import org.cometd.server.BayeuxServerImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mortbay.cometd.continuation.EXoContinuationBayeux;
import org.slf4j.LoggerFactory;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.services.cache.CacheListener;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.cache.ExoCache;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.web.security.codec.CodecInitializer;
import org.exoplatform.webconferencing.CallInfo;
import org.exoplatform.webconferencing.CallState;
import org.exoplatform.webconferencing.InstallationSecretService;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.webconferencing.support.CallLogService;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * The servers of a cluster share the users connected to them and the calls their
 * clients are subscribed to through a replicated cache: a server that starts
 * asks the others, so that it alerts their users and keeps their calls. Each
 * server runs its own CometD server, over one cache that reaches the listeners
 * of every server with a copy of each value.
 */
class CometdWebConferencingServiceClusterTest {

  private static final String   CALL_ID      = "jitsi-call-1";

  private static final String   HERE_CALL_ID = "jitsi-call-2";

  private static final String   JOHN         = "john";

  private static final String   MARY         = "mary";

  private final ReplicatedCache cache        = new ReplicatedCache();

  private final List<Server>    servers      = new ArrayList<>();

  @AfterEach
  void tearDown() throws Exception {
    for (Server server : servers) {
      server.stop();
    }
    assertEquals(List.of(), cache.listenerFailures, "No cache listener failed");
  }

  @Test
  void aUserConnectedBeforeAServerStartsIsAlertedByItOnce() throws Exception {
    Server first = start();
    Client john = first.connect(JOHN);

    Server second = start();
    first.flush();
    second.webConferencing.alert(JOHN);

    assertEquals(1, john.alerts());
  }

  /** The servers of a cluster of two versions read each other's entries: the classes keep their released versions. */
  @Test
  void theClassesOnTheWireKeepTheReleasedVersions() {
    assertEquals(5558053622246076840L, versionOf(CometdWebConferencingService.EventProxy.class));
    assertEquals(908533428234359618L, versionOf(CometdWebConferencingService.CallEventProxy.class));
    assertEquals(7278950328805383583L, versionOf(CometdWebConferencingService.CallParticipantEvent.class));
    assertEquals(1873541446222780601L, versionOf(CometdWebConferencingService.CallStateEvent.class));
    assertEquals(2478866327679224648L, versionOf(CometdWebConferencingService.UserCallProxy.class));
  }

  @Test
  void aServerThatAlreadyKnowsAUserRegistersThemOnce() throws Exception {
    Server first = start();
    Client john = first.connect(JOHN);
    Server second = start();
    first.flush();

    Server third = start();
    first.flush();
    second.flush();

    verify(second.webConferencing).addUserCallListener(argThat(listener -> JOHN.equals(listener.getUserId())));
    third.webConferencing.alert(JOHN);
    assertEquals(1, john.alerts());
    second.webConferencing.alert(JOHN);
    assertEquals(2, john.alerts());
  }

  @Test
  void aServerDoesNotAnswerItsOwnQuestion() throws Exception {
    Server first = start();
    first.connect(MARY);
    CometdWebConferencingService.UserCallProxy question = cache.puts.get(0).value;
    assertEquals(CometdWebConferencingService.EventProxy.ANNOUNCE, question.getState().getType());
    int putsSoFar = cache.puts.size();

    cache.cache.put(question.getId(), question);
    first.flush();

    assertEquals(putsSoFar + 1, cache.puts.size(), "Only the question replayed, nothing answered");
  }

  @Test
  void aUserWhoLeftIsNotAnnounced() throws Exception {
    Server first = start();
    Client mary = first.connect(MARY);
    mary.leave();
    int putsSoFar = cache.puts.size();

    start();
    first.flush();

    assertEquals(0, cache.puts(putsSoFar, CometdWebConferencingService.EventProxy.INIT).size());
  }

  @Test
  void aUserWhoLeavesWhileAnsweredIsNotKeptAsConnected() throws Exception {
    Server first = start();
    Client john = first.connect(JOHN);
    cache.beforeDelivery = proxy -> {
      if (CometdWebConferencingService.EventProxy.INIT.equals(proxy.getState().getType())) {
        cache.beforeDelivery = ignored -> {
        };
        john.leave();
      }
    };

    Server second = start();
    first.flush();
    int putsSoFar = cache.puts.size();
    second.webConferencing.alert(JOHN);

    assertEquals(putsSoFar, cache.puts.size(), "The second server knows no connected user");
  }

  @Test
  void theCallsAClientIsSubscribedToAreKeptWhicheverServerItIsOn() throws Exception {
    Server first = start();
    first.addCallClient(CALL_ID, "session-1", JOHN, "call-client-1");
    first.addCallClient(CALL_ID, "session-2", MARY, null);
    // A call only known through a client that sent no client id, which the cache cannot carry as such
    first.addCallClient("no-client-id", "session-6", MARY, null);
    first.addCallClient("left-there", "session-3", MARY, "call-client-3");
    first.removeCallClient("left-there", "session-3");

    Server second = start();
    second.addCallClient(HERE_CALL_ID, "session-4", MARY, "call-client-4");
    second.addCallClient("left-here", "session-5", MARY, "call-client-5");
    second.removeCallClient("left-here", "session-5");
    first.flush();

    assertEquals(Map.of(CALL_ID,
                        Map.of(JOHN, Set.of("call-client-1"), MARY, Set.of("")),
                        "no-client-id",
                        Map.of(MARY, Set.of("")),
                        HERE_CALL_ID,
                        Map.of(MARY, Set.of("call-client-4"))),
                 second.endedKeeping());
  }

  @Test
  void aClientThatSubscribesAfterItsServersAnswerIsCounted() throws Exception {
    Server first = start();
    Server second = start();
    first.flush();

    first.subscribeToCall(CALL_ID, JOHN, "call-client-1");

    assertEquals(Map.of(CALL_ID, Map.of(JOHN, Set.of("call-client-1"))), second.endedKeeping());
  }

  @Test
  void aSubscriptionOutsideAClusterIsNotTold() throws Exception {
    Server alone = new Server(false, false);
    alone.process();

    alone.subscribeToCall(CALL_ID, JOHN, "call-client-1");

    assertTrue(alone.cometd.service.getCallChannelContext(alone.callChannel(CALL_ID)).hasClients());
    assertTrue(cache.puts.isEmpty());
  }

  @Test
  void anEntryThatCannotBeSentLeavesTheOthersSent() throws Exception {
    Server first = start();
    Client john = first.connect(JOHN);
    Client mary = first.connect(MARY);
    first.addCallClient(CALL_ID, "session-1", JOHN, "call-client-1");
    first.addCallClient(HERE_CALL_ID, "session-2", MARY, "call-client-2");
    Set<String> failed = ConcurrentHashMap.newKeySet();
    cache.beforeDelivery = proxy -> {
      String type = proxy.getState().getType();
      // The first entry of a call and the first one of a user are not sent
      if ((CometdWebConferencingService.EventProxy.IN_CALL.equals(type)
          || CometdWebConferencingService.EventProxy.INIT.equals(type)) && failed.add(type)) {
        throw new IllegalStateException("The cluster is not reachable");
      }
    };

    Server second = start();
    first.flush();
    second.webConferencing.alert(JOHN);
    second.webConferencing.alert(MARY);

    assertEquals(2, failed.size());
    assertEquals(1, john.alerts() + mary.alerts());
    assertEquals(1, second.endedKeeping().size());
  }

  @Test
  void withNoAnswerAndNoClientNoCallIsKept() throws Exception {
    Server first = start();

    assertEquals(Map.of(), first.endedKeeping());
  }

  @Test
  void theAnswersReceivedOnceTheCallsAreEndedAreIgnored() throws Exception {
    Server first = start();
    first.addCallClient(CALL_ID, "session-1", JOHN, "call-client-1");
    Server second = start();
    first.flush();
    Map<String, Map<String, Set<String>>> held = Map.of(CALL_ID, Map.of(JOHN, Set.of("call-client-1")));
    assertEquals(held, second.endedKeeping());

    Server third = start();
    first.flush();
    second.flush();

    assertEquals(held, third.endedKeeping());
    assertNull(second.cometd.service.namedClients.get(), "An ended server collects no more answers");
  }

  /** The users of a server that does not know these events are never named by the question or the calls. */
  @Test
  void theAnswerNamesNoUserInItsKeysAndSendsTheCallsFirstFromAThreadOfItsOwn() throws Exception {
    Server first = start();
    first.connect(JOHN);
    first.addCallClient(CALL_ID, "session-1", JOHN, "call-client-1");
    int putsSoFar = cache.puts.size();

    start();
    first.flush();

    List<Put> questions = cache.puts(putsSoFar, CometdWebConferencingService.EventProxy.ANNOUNCE);
    List<Put> users = cache.puts(putsSoFar, CometdWebConferencingService.EventProxy.INIT);
    List<Put> calls = cache.puts(putsSoFar, CometdWebConferencingService.EventProxy.IN_CALL);
    assertEquals(1, questions.size());
    assertEquals("", questions.get(0).value.getUserId());
    assertEquals(1, users.size());
    assertEquals(JOHN + "@client-" + JOHN, users.get(0).value.getId());
    assertEquals(1, calls.size());
    assertEquals("", calls.get(0).value.getUserId());
    assertEquals("call-client-1", calls.get(0).value.getClientId());
    assertEquals(List.of(CometdWebConferencingService.EventProxy.ANNOUNCE,
                         CometdWebConferencingService.EventProxy.IN_CALL,
                         CometdWebConferencingService.EventProxy.INIT),
                 cache.puts.subList(putsSoFar, cache.puts.size()).stream().map(put -> put.value.getState().getType()).toList());
    for (Put put : List.of(users.get(0), calls.get(0))) {
      // The call commands run on the test's thread here
      assertNotSame(Thread.currentThread(), put.thread);
      assertEquals("webconferencing-cluster-answer", put.thread.getName());
      assertTrue(put.thread.isDaemon());
    }
  }

  /** A page that sent no client id leaves the other users and calls announced. */
  @Test
  void aUserWithoutAClientIdIsLeftOut() throws Exception {
    Server first = start();
    first.connect(JOHN, null);
    int putsSoFar = cache.puts.size();

    start();
    first.flush();

    assertEquals(0, cache.puts(putsSoFar, CometdWebConferencingService.EventProxy.INIT).size());
  }

  @Test
  void aServerWhoseCometdServerDoesNotStartStillAsksTheOthers() throws Exception {
    Server alone = new Server(true, false);

    alone.cometd.start();
    assertEquals(List.of(CometdWebConferencingService.RELAY_START_WAIT_SECONDS), alone.delays());
    assertTrue(cache.puts.isEmpty());

    alone.runDelayed(CometdWebConferencingService.RELAY_START_WAIT_SECONDS);
    assertEquals(1, cache.puts(0, CometdWebConferencingService.EventProxy.ANNOUNCE).size());
    assertEquals(List.of(CometdWebConferencingService.RELAY_START_WAIT_SECONDS,
                         CometdWebConferencingService.SERVERS_ANSWER_WAIT_SECONDS),
                 alone.delays());
    assertEquals(600, CometdWebConferencingService.RELAY_START_WAIT_SECONDS);
    assertEquals(30, CometdWebConferencingService.SERVERS_ANSWER_WAIT_SECONDS);

    // A CometD server starting late asks nothing again, and listens to the cache once
    alone.process();
    assertEquals(1, cache.puts(0, CometdWebConferencingService.EventProxy.ANNOUNCE).size());
    assertEquals(2, alone.delays().size());
    assertEquals(1, cache.listeners.size());
  }

  @Test
  void aServerOutsideAClusterAsksNothing() throws Exception {
    Server alone = new Server(false, false);

    alone.cometd.start();
    alone.process();

    assertTrue(alone.delays().isEmpty());
    assertTrue(cache.puts.isEmpty());
    assertTrue(cache.listeners.isEmpty());
  }

  @Test
  void whenTheQuestionCannotBeSentNoCallIsEnded() throws Exception {
    cache.beforeDelivery = proxy -> {
      throw new IllegalStateException("The cluster is not reachable");
    };

    Server alone = start();

    assertTrue(alone.delays().isEmpty());
    assertNull(alone.cometd.service.namedClients.get(), "No answer is collected");
    cache.beforeDelivery = proxy -> {
    };
    Client john = alone.connect(JOHN);
    alone.webConferencing.alert(JOHN);
    assertEquals(1, john.alerts());
  }

  @Test
  void theCallsAreEndedOnceTheDelayPassed() throws Exception {
    Server alone = new Server(true, true);
    alone.process();

    verify(alone.webConferencing, timeout(5000)).endCallsLeftStarted(anyMap());
  }

  @Test
  void aServerStoppedWithinTheDelayEndsNoCall() throws Exception {
    Server alone = new Server(true, true);
    alone.process();

    alone.cometd.stop();
    TimeUnit.MILLISECONDS.sleep(1500);

    verify(alone.webConferencing, never()).endCallsLeftStarted(anyMap());
    assertTrue(alone.cometd.serverAnswers.isShutdown());
  }

  @Test
  void aServerStoppedWhileItSendsTheCallsPutsNothingMoreAndWarnsNothing() throws Exception {
    assertEquals(List.of(CometdWebConferencingService.EventProxy.IN_CALL),
                 putsOfAnAnswerStoppedWhileSending(CometdWebConferencingService.EventProxy.IN_CALL));
  }

  @Test
  void aServerStoppedWhileItSendsTheUsersPutsNothingMoreAndWarnsNothing() throws Exception {
    assertEquals(List.of(CometdWebConferencingService.EventProxy.IN_CALL,
                         CometdWebConferencingService.EventProxy.IN_CALL,
                         CometdWebConferencingService.EventProxy.INIT),
                 putsOfAnAnswerStoppedWhileSending(CometdWebConferencingService.EventProxy.INIT));
  }

  /**
   * Stops a server, which holds two users each on a call, while it sends the first entry of the given type of its
   * answer to a starting server, and returns the types of the entries it put. Checks that it logged no warning.
   */
  private List<String> putsOfAnAnswerStoppedWhileSending(String type) throws Exception {
    Server first = start();
    first.connect(JOHN);
    first.connect(MARY);
    first.addCallClient(CALL_ID, "session-1", JOHN, "call-client-1");
    first.addCallClient(HERE_CALL_ID, "session-2", MARY, "call-client-2");
    CountDownLatch sending = new CountDownLatch(1);
    cache.beforeDelivery = proxy -> {
      if (type.equals(proxy.getState().getType())) {
        sending.countDown();
        // As the replicated cache does: an interrupted put fails and leaves its thread interrupted
        try {
          TimeUnit.SECONDS.sleep(10);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Interrupted", e);
        }
      }
    };
    int putsSoFar = cache.puts.size();
    Logger logger = (Logger) LoggerFactory.getLogger(CometdWebConferencingService.class);
    ListAppender<ILoggingEvent> logged = new ListAppender<>();
    logged.start();
    logger.addAppender(logged);
    try {
      start();
      assertTrue(sending.await(5, TimeUnit.SECONDS), "The answer is being sent");
      first.cometd.stop();
      assertTrue(first.cometd.serverAnswers.awaitTermination(5, TimeUnit.SECONDS), "The answer ended");
    } finally {
      logger.detachAppender(logged);
    }
    assertEquals(List.of(), logged.list.stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN)).toList());
    return cache.puts.subList(putsSoFar, cache.puts.size())
                     .stream()
                     .map(put -> put.value.getState().getType())
                     .filter(put -> !CometdWebConferencingService.EventProxy.ANNOUNCE.equals(put))
                     .toList();
  }

  private static long versionOf(Class<?> type) {
    return ObjectStreamClass.lookup(type).getSerialVersionUID();
  }

  /** A server of a cluster, its CometD server started. */
  private Server start() throws Exception {
    Server server = new Server(true, false);
    server.process();
    return server;
  }

  /** A value put in the cache, and the thread it was put from. */
  private record Put(CometdWebConferencingService.UserCallProxy value, Thread thread) {
  }

  private record Delayed(Runnable task, long seconds) {
  }

  /** Runs the call commands on the caller's thread, where the test's static mocks apply. */
  private static class CallingThreadExecutor extends AbstractExecutorService {

    private boolean shutdown;

    @Override
    public void execute(Runnable command) {
      command.run();
    }

    @Override
    public void shutdown() {
      shutdown = true;
    }

    @Override
    public List<Runnable> shutdownNow() {
      shutdown = true;
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return shutdown;
    }

    @Override
    public boolean isTerminated() {
      return shutdown;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return true;
    }
  }

  /** A cache replicated between the servers: each put reaches the listeners of all of them, with a copy of the value. */
  private static class ReplicatedCache {

    @SuppressWarnings("unchecked")
    final ExoCache<String, CometdWebConferencingService.UserCallProxy>                 cache            = mock(ExoCache.class);

    final List<CacheListener<String, CometdWebConferencingService.UserCallProxy>>      listeners        =
                                                                                                 new CopyOnWriteArrayList<>();

    final List<Put>                                                                    puts             =
                                                                                            new CopyOnWriteArrayList<>();

    final List<Exception>                                                              listenerFailures =
                                                                                                        new CopyOnWriteArrayList<>();

    volatile Consumer<CometdWebConferencingService.UserCallProxy>                      beforeDelivery   = proxy -> {
                                                                                                        };

    ReplicatedCache() {
      doAnswer(invocation -> listeners.add(invocation.getArgument(0))).when(cache).addCacheListener(any());
      doAnswer(invocation -> {
        put(invocation.getArgument(0), invocation.getArgument(1));
        return null;
      }).when(cache).put(anyString(), any());
    }

    /** The values put since the given number of puts, of one event type. */
    List<Put> puts(int since, String type) {
      return puts.subList(since, puts.size()).stream().filter(put -> type.equals(put.value.getState().getType())).toList();
    }

    private void put(String key, CometdWebConferencingService.UserCallProxy value) {
      puts.add(new Put(value, Thread.currentThread()));
      CometdWebConferencingService.UserCallProxy copy = replicate(value);
      beforeDelivery.accept(copy);
      for (CacheListener<String, CometdWebConferencingService.UserCallProxy> listener : listeners) {
        try {
          listener.onPut(null, key, copy);
        } catch (Exception e) {
          listenerFailures.add(e);
        }
      }
    }

    private CometdWebConferencingService.UserCallProxy replicate(CometdWebConferencingService.UserCallProxy value) {
      try {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
          out.writeObject(value);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
          return (CometdWebConferencingService.UserCallProxy) in.readObject();
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      } catch (ClassNotFoundException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  /** The web conferencing of a server, which alerts a user of a started call as a call start does. */
  private static class AlertingWebConferencingService extends WebConferencingService {

    AlertingWebConferencingService(InitParams initParams) {
      super(null,
            null,
            mock(ListenerService.class),
            null,
            null,
            null,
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
            mock(CodecInitializer.class),
            mock(InstallationSecretService.class));
    }

    void alert(String userId) {
      fireUserCallStateChanged(userId, CALL_ID, "jitsi", CallState.STARTED, "space", "space");
    }

    static AlertingWebConferencingService create() {
      InitParams initParams = mock(InitParams.class);
      PropertiesParam jwtParams = new PropertiesParam();
      jwtParams.setProperty(SECRET_KEY, "secret");
      when(initParams.getPropertiesParam(JWT_CONFIGURATION_PROPERTIES)).thenReturn(jwtParams);
      return new AlertingWebConferencingService(initParams);
    }
  }

  /** A user's page, subscribed to its user channel. */
  private static class Client {

    private final ClientSessionChannel                 channel;

    private final ClientSessionChannel.MessageListener listener;

    private final List<Message>                        received = new CopyOnWriteArrayList<>();

    Client(ClientSessionChannel channel, Message.Mutable subscription) {
      this.channel = channel;
      this.listener = (clientChannel, message) -> received.add(message);
      channel.subscribe(subscription, listener, reply -> {
      });
    }

    long alerts() {
      return received.stream().filter(message -> String.valueOf(message.getData()).contains(CALL_ID)).count();
    }

    void leave() {
      channel.unsubscribe(listener);
    }
  }

  /** A server: its web conferencing, its CometD server and its CometD service, over the replicated cache. */
  private class Server {

    final AlertingWebConferencingService webConferencing = spy(AlertingWebConferencingService.create());

    final CometdWebConferencingService   cometd;

    private final List<Delayed>          delayed         = new CopyOnWriteArrayList<>();

    private final BayeuxServerImpl       bayeux          = new BayeuxServerImpl();

    Server(boolean cluster, boolean realDelays) {
      CacheService cacheService = mock(CacheService.class);
      doReturn(cache.cache).when(cacheService).getCacheInstance(CometdWebConferencingService.USER_CACHE_NAME);
      doNothing().when(webConferencing).endCallsLeftStarted(anyMap());
      EXoContinuationBayeux exoBayeux = mock(EXoContinuationBayeux.class);
      when(exoBayeux.isSubscribed(anyString(), anyString())).thenReturn(true);
      try (MockedStatic<ExoContainer> containers = mockStatic(ExoContainer.class)) {
        containers.when(() -> ExoContainer.hasProfile("cluster")).thenReturn(cluster);
        cometd = new CometdWebConferencingService(mock(IdentityRegistry.class),
                                                  mock(OrganizationService.class),
                                                  webConferencing,
                                                  exoBayeux,
                                                  cacheService,
                                                  mock(CallLogService.class)) {
          @Override
          protected ExecutorService createThreadExecutor(String threadNamePrefix, int maxFactor, int queueFactor) {
            return new CallingThreadExecutor();
          }

          @Override
          protected void afterDelay(Runnable task, long seconds) {
            delayed.add(new Delayed(task, seconds));
            if (realDelays) {
              super.afterDelay(task, Math.min(seconds, 1));
            }
          }
        };
      }
      servers.add(this);
    }

    /** Processes the service on the CometD server, as the start of the CometD server does. */
    void process() throws Exception {
      // No servlet container in a unit test: the HTTP transport needs none
      bayeux.setOption(BayeuxServerImpl.TRANSPORTS_OPTION, "org.cometd.server.http.JSONHttpTransport");
      bayeux.start();
      new ServerAnnotationProcessor(bayeux).process(cometd.service);
    }

    Client connect(String userId) {
      return connect(userId, "client-" + userId);
    }

    Client connect(String userId, String clientId) {
      LocalSession session = bayeux.newLocalSession(userId);
      session.handshake();
      Message.Mutable subscription = bayeux.newMessage();
      subscription.put("exoId", userId);
      if (clientId != null) {
        subscription.put("exoClientId", clientId);
      }
      subscription.put("exoContainerName", "portal");
      return new Client(session.getChannel(CometdWebConferencingService.USER_SUBSCRIPTION_CHANNEL_NAME + "/" + userId),
                        subscription);
    }

    void addCallClient(String callId, String sessionId, String userId, String clientId) {
      cometd.service.addCallClient(callChannel(callId), "portal", sessionId, userId, clientId);
    }

    void removeCallClient(String callId, String sessionId) {
      cometd.service.getCallChannelContext(callChannel(callId)).removeUser(sessionId);
    }

    /** A user's call window subscribes to a call channel. */
    void subscribeToCall(String callId, String userId, String clientId) throws Exception {
      CallInfo call = mock(CallInfo.class);
      doReturn(call).when(webConferencing).getCall(callId);
      doReturn(true).when(webConferencing).isOnCall(call, userId);
      LocalSession session = bayeux.newLocalSession(userId + "-window");
      session.handshake();
      Message.Mutable subscription = bayeux.newMessage();
      subscription.put("exoId", userId);
      subscription.put("exoClientId", clientId);
      subscription.put("exoContainerName", "portal");
      List<Message> replies = new ArrayList<>();
      try (MockedStatic<ExoContainerContext> contexts = mockStatic(ExoContainerContext.class);
           MockedStatic<RequestLifeCycle> requests = mockStatic(RequestLifeCycle.class)) {
        ExoContainer container = mock(ExoContainer.class);
        when(container.getComponentInstanceOfType(WebConferencingService.class)).thenReturn(webConferencing);
        contexts.when(() -> ExoContainerContext.getContainerByName("portal")).thenReturn(container);
        session.getChannel(callChannel(callId)).subscribe(subscription, (channel, message) -> {
        }, replies::add);
      }
      assertTrue(replies.get(0).isSuccessful(), "The subscription is accepted");
    }

    /** Waits for the answers to the servers that asked so far. */
    void flush() throws Exception {
      cometd.serverAnswers.submit(() -> {
      }).get(5, TimeUnit.SECONDS);
    }

    List<Long> delays() {
      return delayed.stream().map(Delayed::seconds).toList();
    }

    void runDelayed(long seconds) {
      delayed.stream().filter(task -> task.seconds() == seconds).findFirst().orElseThrow().task().run();
    }

    /** Ends the calls left started, as the delay once passed does, and returns the calls kept. */
    @SuppressWarnings("unchecked")
    Map<String, Map<String, Set<String>>> endedKeeping() {
      runDelayed(CometdWebConferencingService.SERVERS_ANSWER_WAIT_SECONDS);
      ArgumentCaptor<Map<String, Map<String, Set<String>>>> kept = ArgumentCaptor.forClass(Map.class);
      verify(webConferencing).endCallsLeftStarted(kept.capture());
      return kept.getValue();
    }

    String callChannel(String callId) {
      return CometdWebConferencingService.CALL_SUBSCRIPTION_CHANNEL_NAME + "/" + callId;
    }

    void stop() throws Exception {
      cometd.stop();
      bayeux.stop();
    }
  }
}
