/*
 * Copyright (C) 2003-2017 eXo Platform SAS.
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

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import org.exoplatform.commons.api.persistence.ExoTransactional;
import org.exoplatform.commons.persistence.impl.GenericDAOJPAImpl;
import org.exoplatform.webconferencing.CallState;
import org.exoplatform.webconferencing.UserInfo;
import org.exoplatform.webconferencing.UserState;
import org.exoplatform.webconferencing.domain.ParticipantEntity;
import org.exoplatform.webconferencing.domain.ParticipantId;

/**
 * Created by The eXo Platform SAS.
 *
 * @author <a href="mailto:pnedonosko@exoplatform.com">Peter Nedonosko</a>
 * @version $Id: ParticipantDAO.java 00000 Dec 22, 2017 pnedonosko $
 */
public class ParticipantDAO extends GenericDAOJPAImpl<ParticipantEntity, ParticipantId> {

  // Names of the JPQL parameters shared by the conditional updates and the batched marks
  private static final String CALL_ID      = "callId";

  private static final String PART_ID      = "partId";

  private static final String MISSED       = "missed";

  private static final String STARTED      = "started";

  private static final String INVITED      = "invited";

  private static final String DECLINED     = "declined";

  private static final String IDS          = "ids";

  private static final String LATEST_START = "latestStart";

  /**
   * Instantiates a new participant DAO.
   */
  public ParticipantDAO() {
  }

  /**
   * Find call participants.
   *
   * @param callId the call id
   * @return the list
   * @throws PersistenceException the persistence exception
   * @throws IllegalStateException the illegal state exception
   * @throws IllegalArgumentException the illegal argument exception
   */
  public List<ParticipantEntity> findCallParts(String callId) throws PersistenceException,
                                                              IllegalStateException,
                                                              IllegalArgumentException {
    TypedQuery<ParticipantEntity> query =
                                        getEntityManager().createNamedQuery("WebConfCall.findCallParts", ParticipantEntity.class)
                                                          .setParameter(CALL_ID, callId);
    try {
      return query.getResultList();
    } catch (NoResultException e) {
      return Collections.emptyList();
    }
  }

  /**
   * Delete call participants.
   *
   * @param callId the call id
   * @return the int
   * @throws PersistenceException the persistence exception
   * @throws IllegalStateException the illegal state exception
   * @throws IllegalArgumentException the illegal argument exception
   */
  @Deprecated // TODO not used
  public int deleteCallParts(String callId) throws PersistenceException, IllegalStateException, IllegalArgumentException {
    return getEntityManager().createNamedQuery("WebConfCall.deleteCallParts").setParameter(CALL_ID, callId).executeUpdate();
  }

  /**
   * Update Participant state by call id
   *
   * @param state
   * @return Number of updated participants
   */
  @ExoTransactional
  public int updateParticipantStateByCallId(String state, String callId) {
    Query query = getEntityManager().createQuery("UPDATE WebConfParticipant p SET p.state = :state  WHERE p.callId = :callId")
            .setParameter("state", state)
            .setParameter(CALL_ID, callId);

    return query.executeUpdate();
  }

  /**
   * Updates the state of the participants of a call, only while the call is still started and was last started
   * before a date, or has no start date: the participants of a call stopped or started again meanwhile are unchanged.
   *
   * @param state the new state
   * @param callId the call id
   * @param latestStart the participants of a call last started at this date or later are not updated
   * @return the number of updated participants
   */
  // @ExoTransactional as the sibling conditional updates: same EntityManager and transaction model; its replacement is EXO-93034
  @ExoTransactional
  public int updateParticipantStateByCallId(String state, String callId, Date latestStart) {
    return updateParticipantStateByCallId(getEntityManager(), state, callId, latestStart);
  }

  static int updateParticipantStateByCallId(EntityManager entityManager, String state, String callId, Date latestStart) {
    return entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :state WHERE p.callId = :callId"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.state = :started"
        + " AND (c.lastDate IS NULL OR c.lastDate < :latestStart))")
                        .setParameter("state", state)
                        .setParameter(CALL_ID, callId)
                        .setParameter(STARTED, CallState.STARTED)
                        .setParameter(LATEST_START, latestStart)
                        .executeUpdate();
  }

  /**
   * Marks a call participant as having missed the call, only while the participant is still invited and the
   * call still started, from a start not later than the given date: among concurrent writers (several cluster
   * nodes, a join or a decline committed meanwhile, the call stopped or started again), the participant is
   * marked at most once, and never for a start of the call later than the given date.
   *
   * @param callId the call id
   * @param partId the participant id
   * @param latestStart the latest start date of the call the participant may have missed
   * @return the number of updated participants, 1 or 0
   */
  @ExoTransactional
  public int markParticipantMissed(String callId, String partId, Date latestStart) {
    return markParticipantMissed(getEntityManager(), callId, partId, latestStart);
  }

  static int markParticipantMissed(EntityManager entityManager, String callId, String partId, Date latestStart) {
    return entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :missed"
        + " WHERE p.callId = :callId AND p.id = :partId AND p.state = :invited"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.state = :started"
        + " AND c.lastDate <= :latestStart)")
                        .setParameter(MISSED, UserState.MISSED)
                        .setParameter(CALL_ID, callId)
                        .setParameter(PART_ID, partId)
                        .setParameter(INVITED, UserState.INVITED)
                        .setParameter(STARTED, CallState.STARTED)
                        .setParameter(LATEST_START, latestStart)
                        .executeUpdate();
  }
  /**
   * Marks a participant still invited to a stopped call as missed, only while the call is still stopped, from a
   * start not later than the given date: a call started again has its participants alerted again.
   *
   * @param callId the call id
   * @param partId the participant id
   * @param latestStart the latest start date of the call the participant may be marked for
   * @return the number of updated participants, 1 or 0
   */
  @ExoTransactional
  public int markParticipantMissedAtStop(String callId, String partId, Date latestStart) {
    return markParticipantMissedAtStop(getEntityManager(), callId, partId, latestStart);
  }

  static int markParticipantMissedAtStop(EntityManager entityManager, String callId, String partId, Date latestStart) {
    return entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :missed"
        + " WHERE p.callId = :callId AND p.id = :partId AND p.state = :invited"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.state = :stopped"
        + " AND c.lastDate <= :latestStart)")
                        .setParameter(MISSED, UserState.MISSED)
                        .setParameter(CALL_ID, callId)
                        .setParameter(PART_ID, partId)
                        .setParameter(INVITED, UserState.INVITED)
                        .setParameter("stopped", CallState.STOPPED)
                        .setParameter(LATEST_START, latestStart)
                        .executeUpdate();
  }

  /**
   * Finds the user participants of a call who declined it and whose caller was not notified yet, as stored: the
   * ids are read from the database, whatever the participants this storage already loaded.
   *
   * @param callId the call id
   * @return the participant ids
   */
  public List<String> findDeclinedParticipantIds(String callId) {
    return findDeclinedParticipantIds(getEntityManager(), callId);
  }

  static List<String> findDeclinedParticipantIds(EntityManager entityManager, String callId) {
    return entityManager.createQuery("SELECT p.id FROM WebConfParticipant p"
        + " WHERE p.callId = :callId AND p.type = :user AND p.state = :declined", String.class)
                        .setParameter(CALL_ID, callId)
                        .setParameter("user", UserInfo.TYPE_NAME)
                        .setParameter(DECLINED, UserState.DECLINED)
                        .getResultList();
  }

  /**
   * Marks a participant still invited to a call as having declined it, only while the call is still started:
   * a participant who joined, missed the call or was already marked, or a call stopped meanwhile, leaves the
   * participant unchanged.
   *
   * @param callId the call id
   * @param partId the participant id
   * @return the number of updated participants, 1 or 0
   */
  @ExoTransactional
  public int markParticipantDeclined(String callId, String partId) {
    return markParticipantDeclined(getEntityManager(), callId, partId);
  }

  static int markParticipantDeclined(EntityManager entityManager, String callId, String partId) {
    return entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :declined, p.clientId = NULL"
        + " WHERE p.callId = :callId AND p.id = :partId AND p.state = :invited"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.state = :started)")
                        .setParameter(DECLINED, UserState.DECLINED)
                        .setParameter(CALL_ID, callId)
                        .setParameter(PART_ID, partId)
                        .setParameter(INVITED, UserState.INVITED)
                        .setParameter(STARTED, CallState.STARTED)
                        .executeUpdate();
  }

  /**
   * Marks as missed the given participants of a call, only those still invited while the call is still started,
   * from a start not later than the given date: among concurrent writers (several cluster nodes, a join or a
   * decline committed meanwhile, the call stopped or started again), a participant is marked at most once. The
   * candidate rows are locked (<code>SELECT ... FOR UPDATE</code>, by id) with the same condition, then updated
   * by one statement, in one transaction: a concurrent writer waits for the commit and then finds the
   * participants no longer invited. The cost is at most two queries, whatever the number of participants.
   *
   * @param callId the call id
   * @param partIds the participant ids
   * @param latestStart the latest start date of the call the participants may have missed
   * @return the ids of the participants marked by this call, in id order
   */
  // @ExoTransactional as the sibling conditional updates: same EntityManager and transaction model; its replacement is EXO-93034
  @ExoTransactional
  public List<String> markParticipantsMissed(String callId, Collection<String> partIds, Date latestStart) {
    return markParticipantsMissed(getEntityManager(), callId, partIds, latestStart);
  }

  static List<String> markParticipantsMissed(EntityManager entityManager,
                                             String callId,
                                             Collection<String> partIds,
                                             Date latestStart) {
    if (partIds.isEmpty()) {
      return Collections.emptyList();
    }
    List<String> lockedIds = entityManager.createQuery("SELECT p.id FROM WebConfParticipant p"
        + " WHERE p.callId = :callId AND p.id IN :ids AND p.state = :invited"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.state = :started"
        + " AND c.lastDate <= :latestStart) ORDER BY p.id", String.class)
                                          .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                                          .setParameter(CALL_ID, callId)
                                          .setParameter(IDS, partIds)
                                          .setParameter(INVITED, UserState.INVITED)
                                          .setParameter(STARTED, CallState.STARTED)
                                          .setParameter(LATEST_START, latestStart)
                                          .getResultList();
    if (!lockedIds.isEmpty()) {
      entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :missed"
          + " WHERE p.callId = :callId AND p.id IN :ids")
                   .setParameter(MISSED, UserState.MISSED)
                   .setParameter(CALL_ID, callId)
                   .setParameter(IDS, lockedIds)
                   .executeUpdate();
    }
    return lockedIds;
  }

  /**
   * Marks as notified of their decline the given participants of a call, only those still declined while the
   * call is from a start not later than the given date, whatever its state: a call started again has its
   * participants alerted again. The candidate rows are locked and then updated in one transaction, as
   * {@link #markParticipantsMissed(String, Collection, Date)} does, so that a decline is reported once whatever
   * the concurrent writers.
   *
   * @param callId the call id
   * @param partIds the participant ids
   * @param latestStart the latest start date of the call the participants may be marked for
   * @return the ids of the participants marked by this call, in id order
   */
  // @ExoTransactional as the sibling conditional updates: same EntityManager and transaction model; its replacement is EXO-93034
  @ExoTransactional
  public List<String> markParticipantsDeclinedNotified(String callId, Collection<String> partIds, Date latestStart) {
    return markParticipantsDeclinedNotified(getEntityManager(), callId, partIds, latestStart);
  }

  static List<String> markParticipantsDeclinedNotified(EntityManager entityManager,
                                                       String callId,
                                                       Collection<String> partIds,
                                                       Date latestStart) {
    if (partIds.isEmpty()) {
      return Collections.emptyList();
    }
    List<String> lockedIds = entityManager.createQuery("SELECT p.id FROM WebConfParticipant p"
        + " WHERE p.callId = :callId AND p.id IN :ids AND p.state = :declined"
        + " AND EXISTS (SELECT c.id FROM WebConfCall c WHERE c.id = :callId AND c.lastDate <= :latestStart)"
        + " ORDER BY p.id", String.class)
                                          .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                                          .setParameter(CALL_ID, callId)
                                          .setParameter(IDS, partIds)
                                          .setParameter(DECLINED, UserState.DECLINED)
                                          .setParameter(LATEST_START, latestStart)
                                          .getResultList();
    if (!lockedIds.isEmpty()) {
      entityManager.createQuery("UPDATE WebConfParticipant p SET p.state = :notified"
          + " WHERE p.callId = :callId AND p.id IN :ids")
                   .setParameter("notified", UserState.DECLINED_NOTIFIED)
                   .setParameter(CALL_ID, callId)
                   .setParameter(IDS, lockedIds)
                   .executeUpdate();
    }
    return lockedIds;
  }

  /**
   * Clear the storage.
   */
  public void clear() {
    getEntityManager().clear();
  }

}
