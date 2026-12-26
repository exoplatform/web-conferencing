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
package org.exoplatform.webconferencing.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Date;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.commons.api.persistence.ExoTransactional;
import org.exoplatform.webconferencing.CallState;
import org.exoplatform.webconferencing.domain.CallEntity;
import org.exoplatform.webconferencing.domain.ParticipantEntity;

/**
 * The stop of the calls left started runs through Hibernate on HSQLDB: it stops the
 * started calls last started before a date, or with no start date, but the ones it
 * is told to keep. The other engines' behaviour is not covered by this test.
 */
class CallDAOTest {

  private static final Date    LATEST_START = new Date(1_700_000_000_000L);

  private static final Date    BEFORE       = new Date(LATEST_START.getTime() - 10_000);

  private static final Date    AFTER        = new Date(LATEST_START.getTime() + 10_000);

  private EntityManagerFactory entityManagerFactory;

  private EntityManager        entityManager;

  @BeforeEach
  void setUp() {
    entityManagerFactory = new Configuration().addAnnotatedClass(ParticipantEntity.class)
                                              .addAnnotatedClass(CallEntity.class)
                                              .setProperty("hibernate.connection.url", "jdbc:hsqldb:mem:wbc-calls")
                                              .setProperty("hibernate.connection.username", "sa")
                                              .setProperty("hibernate.connection.password", "")
                                              .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                                              .buildSessionFactory();
    entityManager = entityManagerFactory.createEntityManager();
    entityManager.getTransaction().begin();
    entityManager.persist(call("old", "space", CallState.STARTED, BEFORE));
    entityManager.persist(call("held", "space", CallState.STARTED, BEFORE));
    entityManager.persist(call("one-to-one", "user", CallState.STARTED, BEFORE));
    entityManager.persist(call("no-date", "space", CallState.STARTED, null));
    entityManager.persist(call("at-the-date", "space", CallState.STARTED, LATEST_START));
    entityManager.persist(call("recent", "space", CallState.STARTED, AFTER));
    entityManager.persist(call("paused", "space", "paused", BEFORE));
    entityManager.getTransaction().commit();
    entityManager.clear();
  }

  @AfterEach
  void tearDown() {
    entityManager.close();
    entityManagerFactory.close();
  }

  @Test
  void stopsTheStartedCallsStartedBeforeTheDateButTheKeptOnes() {
    assertEquals(3, stop(Set.of("held")));

    assertEquals(CallState.STOPPED, stateOf("old"));
    assertEquals(CallState.STOPPED, stateOf("one-to-one"));
    assertEquals(CallState.STOPPED, stateOf("no-date"));
    assertEquals(CallState.STARTED, stateOf("held"));
    assertEquals(CallState.STARTED, stateOf("at-the-date"));
    assertEquals(CallState.STARTED, stateOf("recent"));
    assertEquals("paused", stateOf("paused"));
  }

  @Test
  void stopsThemAllWhenNoCallIsKept() {
    assertEquals(4, stop(Set.of()));

    assertEquals(CallState.STOPPED, stateOf("held"));
    assertEquals(CallState.STARTED, stateOf("recent"));
  }

  /** Without the annotation the update runs on the request's EntityManager with no transaction around it. */
  @Test
  void theUpdateRunsInATransactionOfItsOwn() throws Exception {
    Method update = CallDAO.class.getMethod("updateStartedCallState", String.class, Date.class, Collection.class);

    assertTrue(update.isAnnotationPresent(ExoTransactional.class), "updateStartedCallState must be @ExoTransactional");
  }

  private int stop(Set<String> kept) {
    entityManager.getTransaction().begin();
    int updated = CallDAO.updateStartedCallState(entityManager, CallState.STOPPED, LATEST_START, kept);
    entityManager.getTransaction().commit();
    entityManager.clear();
    return updated;
  }

  private String stateOf(String callId) {
    return entityManager.find(CallEntity.class, callId).getState();
  }

  private CallEntity call(String callId, String ownerType, String state, Date lastDate) {
    CallEntity entity = new CallEntity();
    entity.setId(callId);
    entity.setProviderType("jitsi");
    entity.setOwnerType(ownerType);
    entity.setOwnerId(callId);
    entity.setState(state);
    entity.setLastDate(lastDate);
    return entity;
  }
}
