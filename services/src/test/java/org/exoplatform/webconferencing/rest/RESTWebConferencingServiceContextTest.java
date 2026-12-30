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
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Set;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.organization.User;
import org.exoplatform.services.organization.UserHandler;
import org.exoplatform.services.organization.UserStatus;
import org.exoplatform.services.resources.LocaleConfig;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.webconferencing.ContextInfo;
import org.exoplatform.webconferencing.UserInfo;
import org.exoplatform.webconferencing.Utils;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.ws.frameworks.json.impl.JsonGeneratorImpl;
import org.exoplatform.ws.frameworks.json.value.JsonValue;

/**
 * The context of a page carries the current user, as its read by name answers
 * it.
 */
class RESTWebConferencingServiceContextTest {

  private UserHandler                userHandler;

  private IdentityManager            identityManager;

  private RESTWebConferencingService rest;

  private MockedStatic<LinkProvider> linkProvider;

  @BeforeEach
  void setUp() {
    WebConferencingService webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    OrganizationService organization = mock(OrganizationService.class);
    userHandler = mock(UserHandler.class);
    identityManager = mock(IdentityManager.class);
    when(organization.getUserHandler()).thenReturn(userHandler);
    ReflectionTestUtils.setField(webConferencing, "organization", organization);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);

    LocaleConfigService localeConfigService = mock(LocaleConfigService.class);
    LocaleConfig localeConfig = mock(LocaleConfig.class);
    when(localeConfig.getLocale()).thenReturn(Locale.ENGLISH);
    when(localeConfigService.getDefaultLocaleConfig()).thenReturn(localeConfig);
    rest = new RESTWebConferencingService(webConferencing, localeConfigService, mock(SpaceService.class));
    linkProvider = mockStatic(LinkProvider.class);
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity("john")));
  }

  @AfterEach
  void tearDown() {
    linkProvider.close();
    ConversationState.setCurrent(null);
  }

  @Test
  void testTheContextCarriesTheCurrentUser() throws Exception {
    User user = mock(User.class);
    when(user.getUserName()).thenReturn("john");
    when(user.getFirstName()).thenReturn("John");
    when(user.getLastName()).thenReturn("Doe");
    when(user.isEnabled()).thenReturn(true);
    when(userHandler.findUserByName("john", UserStatus.ANY)).thenReturn(user);
    Identity identity = new Identity(OrganizationIdentityProvider.NAME, "john");
    identity.setProfile(mock(Profile.class));
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, "john", true)).thenReturn(identity);

    JsonValue context = context();

    assertEquals("john", context.getElement("user").getElement("id").getStringValue());
    UserInfo single = (UserInfo) rest.getUserInfo(null, "john").getEntity();
    assertEquals(new JsonGeneratorImpl().createJsonObject(single).toString(), context.getElement("user").toString());
  }

  @Test
  void testTheContextIsAnsweredWithoutAUserWhichCannotBeRead() throws Exception {
    when(userHandler.findUserByName("john", UserStatus.ANY)).thenThrow(new IllegalStateException("unreadable"));

    JsonValue context = context();

    assertTrue(context.getElement("user").isNull());
    assertFalse(context.getElement("providersConfig").isNull());
  }

  private JsonValue context() throws Exception {
    ContextInfo info = new ContextInfo("portal", "", "", Set.of());
    try (MockedStatic<Utils> utils = mockStatic(Utils.class,
                                                invocation -> "getCurrentContext".equals(invocation.getMethod().getName())
                                                    ? info
                                                    : invocation.callRealMethod())) {
      Response response = rest.getContext(null, "john", "", "en");
      assertEquals(200, response.getStatus());
      return new JsonGeneratorImpl().createJsonObjectFromString((String) response.getEntity());
    }
  }
}
