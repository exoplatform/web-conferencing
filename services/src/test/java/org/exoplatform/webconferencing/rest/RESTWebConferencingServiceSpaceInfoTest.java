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
package org.exoplatform.webconferencing.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Parameter;
import java.util.Set;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.organization.User;
import org.exoplatform.services.organization.UserHandler;
import org.exoplatform.services.organization.UserStatus;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.webconferencing.GroupInfo;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.webconferencing.dao.CallDAO;
import org.exoplatform.webconferencing.domain.CallEntity;

/**
 * The space route answers the members of a space by default, and none of them,
 * reading the requester only, when <code>members</code> is false. Both forms
 * refuse the same users.
 */
class RESTWebConferencingServiceSpaceInfoTest {

  private static final String        SPACE = "sales_team";

  private WebConferencingService     webConferencing;

  private OrganizationService        organization;

  private UserHandler                userHandler;

  private IdentityManager            identityManager;

  private SpaceService               spaceService;

  private Space                      space;

  private RESTWebConferencingService rest;

  private MockedStatic<LinkProvider> linkProvider;

  @BeforeEach
  void setUp() throws Exception {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    organization = mock(OrganizationService.class);
    userHandler = mock(UserHandler.class);
    identityManager = mock(IdentityManager.class);
    spaceService = mock(SpaceService.class);
    CallDAO callStorage = mock(CallDAO.class);
    when(organization.getUserHandler()).thenReturn(userHandler);
    ReflectionTestUtils.setField(webConferencing, "organization", organization);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);
    ReflectionTestUtils.setField(webConferencing, "spaceService", spaceService);
    ReflectionTestUtils.setField(webConferencing, "callStorage", callStorage);

    space = new Space();
    space.setPrettyName(SPACE);
    space.setDisplayName("Sales Team");
    space.setGroupId("/spaces/sales_team");
    space.setUrl(SPACE);
    space.setMembers(new String[] { "paul", "mary" });
    when(spaceService.getSpaceByPrettyName(SPACE)).thenReturn(space);
    CallEntity savedCall = mock(CallEntity.class);
    when(savedCall.getId()).thenReturn("g_sales_team");
    when(callStorage.findGroupCallByOwnerTypeId(SPACE, WebConferencingService.OWNER_TYPE_SPACE)).thenReturn(savedCall);

    user("mary", true, false);
    user("paul", true, false);
    user("eve", true, false);
    rest = new RESTWebConferencingService(webConferencing, null, spaceService);
    linkProvider = mockStatic(LinkProvider.class);
  }

  @AfterEach
  void tearDown() {
    linkProvider.close();
    ConversationState.setCurrent(null);
  }

  @Test
  void testTheAnswerHoldsTheMembers() throws Exception {
    Response response = getSpace("mary", SPACE, true);

    assertEquals(200, response.getStatus());
    GroupInfo info = (GroupInfo) response.getEntity();
    assertEquals(Set.of("mary", "paul"), info.getMembers().keySet());
    assertEquals("g_sales_team", info.getCallId());
    assertEquals(Set.of("mary", "paul"), webConferencing.getSpaceInfo(SPACE).getMembers().keySet());
  }

  /** A request without the parameter asks for the members. */
  @Test
  void testTheMembersParameterIsTrueByDefault() throws Exception {
    Parameter parameter = RESTWebConferencingService.class.getMethod("getSpaceInfo",
                                                                    UriInfo.class,
                                                                    String.class,
                                                                    boolean.class)
                                                          .getParameters()[2];

    assertEquals("members", parameter.getAnnotation(QueryParam.class).value());
    assertEquals("true", parameter.getAnnotation(DefaultValue.class).value());
  }

  @Test
  void testWithoutTheMembersTheAnswerHoldsNoneAndOnlyTheRequesterIsRead() throws Exception {
    Response response = getSpace("mary", SPACE, false);

    assertEquals(200, response.getStatus());
    GroupInfo info = (GroupInfo) response.getEntity();
    assertTrue(info.getMembers().isEmpty());
    assertEquals(SPACE, info.getId());
    assertEquals("Sales Team", info.getTitle());
    assertEquals("g_sales_team", info.getCallId());
    String cacheControl = String.valueOf(response.getMetadata().getFirst("Cache-Control"));
    assertTrue(cacheControl.contains("no-cache"));
    assertTrue(cacheControl.contains("no-store"));
    verify(userHandler).findUserByName("mary", UserStatus.ANY);
    verifyNoMoreInteractions(userHandler);
    assertEquals(getSpace("mary", SPACE, true).getMetadata().getFirst("Cache-Control"),
                 response.getMetadata().getFirst("Cache-Control"));
  }

  @Test
  void testAUserTheSpaceDoesNotListIsRefused() {
    assertEquals(403, getSpace("eve", SPACE, true).getStatus());
    Response refused = getSpace("eve", SPACE, false);

    assertEquals(403, refused.getStatus());
    String cacheControl = String.valueOf(refused.getMetadata().getFirst("Cache-Control"));
    assertTrue(cacheControl.contains("no-cache"));
    assertTrue(cacheControl.contains("no-store"));
  }

  @Test
  void testADisabledMemberIsRefused() throws Exception {
    user("paul", false, false);

    assertEquals(403, getSpace("paul", SPACE, true).getStatus());
    assertEquals(403, getSpace("paul", SPACE, false).getStatus());
  }

  /** The account decides, not the copy of its state which the social identity holds. */
  @Test
  void testADisabledAccountIsRefusedWhateverItsSocialIdentitySays() throws Exception {
    User account = mock(User.class);
    when(account.isEnabled()).thenReturn(false);
    when(userHandler.findUserByName("paul", UserStatus.ANY)).thenReturn(account);

    assertEquals(403, getSpace("paul", SPACE, true).getStatus());
    assertEquals(403, getSpace("paul", SPACE, false).getStatus());
  }

  @Test
  void testADeletedMemberIsRefused() throws Exception {
    user("paul", true, true);

    assertEquals(403, getSpace("paul", SPACE, true).getStatus());
    assertEquals(403, getSpace("paul", SPACE, false).getStatus());
  }

  @Test
  void testAMemberTheSpaceListsInAnotherCaseIsAnsweredInBothForms() throws Exception {
    space.setMembers(new String[] { "Mary", "paul" });
    user("Mary", "mary", true, false);

    assertEquals(200, getSpace("mary", SPACE, true).getStatus());
    assertEquals(200, getSpace("mary", SPACE, false).getStatus());
  }

  @Test
  void testAUserWhoseAccountIsNamedInAnotherCaseIsRefusedInBothForms() throws Exception {
    space.setMembers(new String[] { "John", "paul" });
    user("John", true, false);

    assertEquals(403, getSpace("john", SPACE, true).getStatus());
    assertEquals(403, getSpace("john", SPACE, false).getStatus());
  }

  @Test
  void testAnUnknownSpaceIsNotFound() throws Exception {
    assertEquals(404, getSpace("mary", "gone_team", true).getStatus());
    assertEquals(404, getSpace("mary", "gone_team", false).getStatus());
    assertFalse(webConferencing.isEnabledSpaceMember("gone_team", "mary"));
  }

  private Response getSpace(String requester, String spaceName, boolean withMembers) {
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity(requester)));
    return rest.getSpaceInfo(null, spaceName, withMembers);
  }

  /** A user as the organization and the social identity both know it. */
  private void user(String name, boolean enabled, boolean deleted) throws Exception {
    user(name, name, enabled, deleted);
  }

  /** A user looked up under a name which may differ by case from the account's one. */
  private void user(String name, String accountName, boolean enabled, boolean deleted) throws Exception {
    User user = mock(User.class);
    when(user.getUserName()).thenReturn(accountName);
    when(user.getFirstName()).thenReturn(accountName);
    when(user.getLastName()).thenReturn("Doe");
    when(user.isEnabled()).thenReturn(enabled);
    when(userHandler.findUserByName(name, UserStatus.ANY)).thenReturn(deleted ? null : user);
    Identity identity = new Identity(OrganizationIdentityProvider.NAME, name);
    identity.setEnable(enabled);
    identity.setDeleted(deleted);
    identity.setProfile(mock(Profile.class));
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, name, true)).thenReturn(identity);
  }
}
