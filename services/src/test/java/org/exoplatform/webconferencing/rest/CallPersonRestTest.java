/*
 * Copyright (C) 2026 eXo Platform SAS.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <gnu.org/licenses>.
 */
package org.exoplatform.webconferencing.rest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.ByteArrayOutputStream;
import java.lang.annotation.Annotation;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.annotation.Secured;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.MultiValueMap;

import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.organization.User;
import org.exoplatform.services.organization.UserHandler;
import org.exoplatform.services.organization.UserStatus;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.rest.impl.provider.JsonEntityProvider;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.webconferencing.CallProvider;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.ws.frameworks.json.impl.JsonGeneratorImpl;
import org.exoplatform.ws.frameworks.json.value.JsonValue;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The reads of several persons answer, by name, the text the read of each name
 * writes.
 */
class CallPersonRestTest {

  private static final String        USERS               = "/users";

  private static final String        PROVIDERS           = "/providers/configuration/users";

  private static final String        SPACE_WITHOUT_VIDEO = "sales_team";

  private static final String        SPACE_ID            = "2";

  private WebConferencingService     webConferencing;

  private UserHandler                userHandler;

  private IdentityManager            identityManager;

  private SpaceService               spaceService;

  private RESTWebConferencingService singleReads;

  private MockMvc                    mockMvc;

  private MockedStatic<LinkProvider> linkProvider;

  private final Map<String, String>  savedConfigurations = new HashMap<>();

  private CallProvider               visio;

  @BeforeEach
  void setUp() {
    webConferencing = mock(WebConferencingService.class, CALLS_REAL_METHODS);
    OrganizationService organization = mock(OrganizationService.class);
    userHandler = mock(UserHandler.class);
    identityManager = mock(IdentityManager.class);
    spaceService = mock(SpaceService.class);
    SettingService settingService = mock(SettingService.class);
    when(organization.getUserHandler()).thenReturn(userHandler);
    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> {
      Scope scope = invocation.getArgument(1);
      if (SPACE_ID.equals(scope.getId())) {
        return SettingValue.create(false);
      }
      String saved = savedConfigurations.get(invocation.<String> getArgument(2));
      return saved == null ? null : SettingValue.create(saved);
    });

    CallProvider jitsi = provider("jitsi");
    visio = provider("visio");
    when(jitsi.isConfiguredForIdentity(anyString())).thenReturn(true);
    when(visio.isConfiguredForIdentity("john")).thenReturn(true);
    Map<String, CallProvider> providers = new LinkedHashMap<>();
    providers.put("jitsi", jitsi);
    providers.put("visio", visio);

    ReflectionTestUtils.setField(webConferencing, "organization", organization);
    ReflectionTestUtils.setField(webConferencing, "socialIdentityManager", identityManager);
    ReflectionTestUtils.setField(webConferencing, "spaceService", spaceService);
    ReflectionTestUtils.setField(webConferencing, "settingService", settingService);
    ReflectionTestUtils.setField(webConferencing, "providers", providers);

    Space space = new Space();
    space.setId(SPACE_ID);
    space.setPrettyName(SPACE_WITHOUT_VIDEO);
    when(spaceService.getSpaceByPrettyName(SPACE_WITHOUT_VIDEO)).thenReturn(space);

    singleReads = new RESTWebConferencingService(webConferencing, mock(LocaleConfigService.class), spaceService);
    mockMvc = MockMvcBuilders.standaloneSetup(new CallPersonRest(webConferencing)).build();
    linkProvider = mockStatic(LinkProvider.class);
    ConversationState.setCurrent(new ConversationState(new org.exoplatform.services.security.Identity("john")));
  }

  @AfterEach
  void tearDown() {
    linkProvider.close();
    ConversationState.setCurrent(null);
  }

  @Test
  void testTheUsersReadAnswersByNameWhatTheReadOfEachNameAnswers() throws Exception {
    user("mary", "mary", "Mary", true);
    user("zoe", "zoe", "Zo\u00e9", true);
    user("paul", "paul", "Paul", false);

    MockHttpServletResponse response = read(USERS, "mary", "ghost", "zoe", "mary", "paul");

    assertAnswered(response);
    verify(userHandler, times(1)).findUserByName("mary", UserStatus.ANY);
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertEquals("{\"mary\":" + singleUser("mary") + ",\"zoe\":" + singleUser("zoe") + "}", body);
    assertTrue(body.contains("Zo\u00e9"));
    assertEquals(404, singleReads.getUserInfo(null, "ghost").getStatus());
    assertEquals(404, singleReads.getUserInfo(null, "paul").getStatus());
  }

  @Test
  void testANameAskedInAnotherCaseIsAnsweredUnderTheAskedName() throws Exception {
    user("Mary", "mary", "Mary", true);

    String body = read(USERS, "Mary").getContentAsString(StandardCharsets.UTF_8);

    assertEquals("{\"Mary\":" + singleUser("Mary") + "}", body);
    assertTrue(body.contains("\"id\":\"mary\""));
  }

  /** Whatever fails for one name, the account's read or the identity's, the others are answered. */
  @Test
  void testAUserWhichCannotBeReadIsAbsentAndTheOthersAreAnswered() throws Exception {
    user("mary", "mary", "Mary", true);
    IllegalStateException unreadable = new IllegalStateException("unreadable");
    when(userHandler.findUserByName("bob", UserStatus.ANY)).thenThrow(unreadable);
    user("carl", "carl", "Carl", true);
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, "carl", true)).thenThrow(unreadable);

    MockHttpServletResponse response = read(USERS, "bob", "carl", "mary");

    assertAnswered(response);
    assertEquals("{\"mary\":" + singleUser("mary") + "}", response.getContentAsString(StandardCharsets.UTF_8));
  }

  /** A value converted to a list would be split at its commas when it is alone. */
  @Test
  void testANameIsReadAsItIsSent() throws Exception {
    read(USERS, "mary,doe");

    verify(userHandler).findUserByName("mary,doe", UserStatus.ANY);
    verify(userHandler, times(1)).findUserByName(anyString(), eq(UserStatus.ANY));
  }

  @Test
  void testTheProvidersReadAnswersByNameWhatTheReadOfEachNameAnswers() throws Exception {
    savedConfigurations.put("visio", "{\"active\":false,\"type\":\"visio\"}");

    MockHttpServletResponse response = read(PROVIDERS, "john", "mary", SPACE_WITHOUT_VIDEO, "john");

    assertAnswered(response);
    verify(visio, times(1)).isConfiguredForIdentity("john");
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertEquals("{\"providers\":" + singleProviders(null)
        + ",\"configured\":{\"john\":[\"jitsi\",\"visio\"],\"mary\":[\"jitsi\"]},\"withoutProvider\":[\"" + SPACE_WITHOUT_VIDEO
        + "\"]}", body);
    JsonValue answer = new JsonGeneratorImpl().createJsonObjectFromString(body);
    for (String name : List.of("john", "mary")) {
      List<String> types = strings(answer.getElement("configured").getElement(name));
      List<String> rebuilt = new ArrayList<>();
      answer.getElement("providers")
            .getElements()
            .forEachRemaining(conf -> rebuilt.add(conf.toString()
                                                      .replace("\"configured\":false",
                                                               "\"configured\":"
                                                                   + types.contains(conf.getElement("type").getStringValue()))));
      assertEquals(singleProviders(name), "[" + String.join(",", rebuilt) + "]", name);
    }
    assertEquals("[]", singleProviders(SPACE_WITHOUT_VIDEO));
  }

  /** A check which fails answers the provider's default, here active while the saved one is not. */
  @Test
  void testANameAnsweredOtherwiseThanByItsConfiguredTypesIsLeftOut() throws Exception {
    savedConfigurations.put("visio", "{\"active\":false,\"type\":\"visio\"}");
    when(visio.isConfiguredForIdentity("bob")).thenThrow(new IllegalStateException("unreadable"));

    String body = read(PROVIDERS, "bob", "mary").getContentAsString(StandardCharsets.UTF_8);

    assertEquals("{\"providers\":" + singleProviders(null) + ",\"configured\":{\"mary\":[\"jitsi\"]},\"withoutProvider\":[]}",
                 body);
  }

  @Test
  void testANameWhoseProvidersCannotBeReadIsLeftOut() throws Exception {
    when(spaceService.getSpaceByPrettyName("bob")).thenThrow(new IllegalStateException("unreadable"));

    MockHttpServletResponse response = read(PROVIDERS, "bob", "mary");

    assertAnswered(response);
    assertEquals("{\"providers\":" + singleProviders(null) + ",\"configured\":{\"mary\":[\"jitsi\"]},\"withoutProvider\":[]}",
                 response.getContentAsString(StandardCharsets.UTF_8));
  }

  @Test
  void testTheProvidersReadFailsWithACodeWhenTheConfigurationsCannotBeRead() throws Exception {
    doThrow(new IllegalStateException("unreadable")).when(webConferencing)
                                                    .getProviderConfigurations(any(), isNull(), eq(false));

    assertRefusal(read(PROVIDERS, "john", "mary"), 500, "webconferencing.persons.readError");
  }

  @Test
  void testMoreThanOneHundredDistinctNamesAreRefused() throws Exception {
    String[] tooMany = IntStream.range(0, 101).mapToObj(i -> "user" + i).toArray(String[]::new);

    for (String path : List.of(USERS, PROVIDERS)) {
      assertRefusal(read(path, tooMany), 400, "webconferencing.persons.tooManyNames");
    }
    verifyNoInteractions(userHandler, spaceService);
  }

  @Test
  void testOneHundredDistinctNamesAreAccepted() throws Exception {
    List<String> names = new ArrayList<>(IntStream.range(0, 100).mapToObj(i -> "user" + i).toList());
    names.add("user0");

    assertEquals(200, read(USERS, names.toArray(String[]::new)).getStatus());
    assertEquals(200, read(PROVIDERS, names.toArray(String[]::new)).getStatus());
  }

  @Test
  void testWithoutNamesNothingIsRead() throws Exception {
    assertEquals("{}", read(USERS).getContentAsString(StandardCharsets.UTF_8));
    assertEquals("{}", read(USERS, "", " ").getContentAsString(StandardCharsets.UTF_8));
    verifyNoInteractions(userHandler);
  }

  @Test
  void testTheGroupedReadsAreForTheSameUsersAsTheReadOfOneName() throws Exception {
    for (String method : List.of("getUsers", "getUsersProvidersConfigurations")) {
      Secured secured = CallPersonRest.class.getMethod(method, HttpServletRequest.class, MultiValueMap.class)
                                            .getAnnotation(Secured.class);
      assertArrayEquals(new String[] { "users" }, secured.value(), method);
    }
  }

  private MockHttpServletResponse read(String path, String... names) throws Exception {
    MockHttpServletRequestBuilder request = get(path).with(servletRequest -> {
      servletRequest.setRemoteUser("john");
      return servletRequest;
    });
    if (names.length > 0) {
      request.queryParam("names", names);
    }
    return mockMvc.perform(request).andReturn().getResponse();
  }

  private CallProvider provider(String type) {
    CallProvider provider = mock(CallProvider.class);
    when(provider.getType()).thenReturn(type);
    when(provider.getTitle()).thenReturn(type + " title");
    when(provider.getDescription(Locale.ENGLISH)).thenReturn(type + " description");
    return provider;
  }

  /** A user looked up under a name which may differ by case from the account's one. */
  private void user(String name, String accountName, String firstName, boolean enabled) throws Exception {
    User user = mock(User.class);
    when(user.getUserName()).thenReturn(accountName);
    when(user.getFirstName()).thenReturn(firstName);
    when(user.getLastName()).thenReturn("Doe");
    when(user.isEnabled()).thenReturn(enabled);
    when(userHandler.findUserByName(name, UserStatus.ANY)).thenReturn(user);
    Identity identity = new Identity(OrganizationIdentityProvider.NAME, name);
    identity.setProfile(mock(Profile.class));
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, name, true)).thenReturn(identity);
  }

  private String singleUser(String name) throws Exception {
    return written(singleReads.getUserInfo(null, name));
  }

  /** The configurations the read of a name writes, the platform's ones when the name is <code>null</code>. */
  private String singleProviders(String name) throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getLocale()).thenReturn(Locale.ENGLISH);
    return written(singleReads.getProviderConfigs(null, request, name, false));
  }

  /** The text a single read sends, written by the provider of its framework. */
  private String written(Response response) throws Exception {
    assertEquals(200, response.getStatus());
    Object entity = response.getEntity();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    new JsonEntityProvider().writeTo(entity, entity.getClass(), entity.getClass(), new Annotation[0], null, null, out);
    return out.toString(StandardCharsets.UTF_8);
  }

  private List<String> strings(JsonValue array) {
    List<String> strings = new ArrayList<>();
    array.getElements().forEachRemaining(element -> strings.add(element.getStringValue()));
    return strings;
  }

  private void assertAnswered(MockHttpServletResponse response) {
    assertEquals(200, response.getStatus());
    assertTrue(response.getContentType().startsWith("application/json"), response.getContentType());
    assertEquals("no-store", response.getHeader("Cache-Control"));
  }

  private void assertRefusal(MockHttpServletResponse response, int status, String code) throws Exception {
    assertEquals(status, response.getStatus());
    assertEquals("{\"message\":\"" + code + "\"}", response.getContentAsString(StandardCharsets.UTF_8));
    assertEquals("no-store", response.getHeader("Cache-Control"));
  }
}
