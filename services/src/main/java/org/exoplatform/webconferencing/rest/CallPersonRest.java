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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.annotation.Secured;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.webconferencing.CallProviderConfiguration;
import org.exoplatform.webconferencing.UserInfo;
import org.exoplatform.webconferencing.WebConferencingService;
import org.exoplatform.ws.frameworks.json.impl.JsonException;
import org.exoplatform.ws.frameworks.json.impl.JsonGeneratorImpl;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Reads for several persons in one request what
 * {@link RESTWebConferencingService} reads for one: their details and their
 * call providers. Served under {@code /webconferencing/rest/}.
 * <p>
 * Each value is written by the JSON generator of the single reads, so it reads
 * as theirs does. A name which cannot be read is left out, for the caller to
 * read it alone. A request which names more than {@value #MAX_NAMES} distinct
 * persons, or whose answer cannot be built, answers a JSON body
 * {@code {"message": "<code>"}}.
 */
@RestController
@Tag(name = "call-persons", description = "The details and call providers of several persons")
public class CallPersonRest {

  /** The most distinct names one request reads. */
  public static final int              MAX_NAMES      = 100;

  /** The message code of a request which names too many persons. */
  public static final String           TOO_MANY_NAMES = "webconferencing.persons.tooManyNames";

  /** The message code of an answer which cannot be built. */
  public static final String           READ_ERROR     = "webconferencing.persons.readError";

  private static final MediaType       JSON           = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

  private static final Log             LOG            = ExoLogger.getLogger(CallPersonRest.class);

  private final WebConferencingService webConferencingService;

  /**
   * Builds the resource.
   *
   * @param webConferencingService the service which reads the persons
   */
  @Autowired
  public CallPersonRest(WebConferencingService webConferencingService) {
    this.webConferencingService = webConferencingService;
  }

  /**
   * Gets the details of several users.
   *
   * @param request the authenticated request
   * @param parameters the query parameters, {@code names} being the user names
   * @return the details by asked name, a name
   *         {@code /portal/rest/webconferencing/user/{name}} would not answer
   *         with a user being absent
   */
  @GetMapping("users")
  @Secured("users")
  @Operation(summary = "Get the details of several users", method = "GET",
             description = "Answers, by asked name, what /portal/rest/webconferencing/user/{name} answers for it."
                 + " A name that read would not answer with a user is absent.")
  @Parameter(name = "names", in = ParameterIn.QUERY, required = true, description = "User names, 100 distinct ones at most",
             array = @ArraySchema(schema = @Schema(type = "string")))
  @ApiResponses(value = {
      @ApiResponse(responseCode = "200", description = "Request fulfilled"),
      @ApiResponse(responseCode = "400", description = "Too many names"),
      @ApiResponse(responseCode = "500", description = "The answer cannot be built"),
  })
  public ResponseEntity<?> getUsers(HttpServletRequest request,
                                    @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters) {
    Set<String> userNames = distinctNames(parameters);
    if (userNames.size() > MAX_NAMES) {
      return refusal(HttpStatus.BAD_REQUEST, TOO_MANY_NAMES);
    }
    Map<String, UserInfo> users = new LinkedHashMap<>();
    for (String userName : userNames) {
      try {
        UserInfo user = webConferencingService.getUserInfo(userName);
        if (user != null) {
          users.put(userName, user);
        }
      } catch (Exception e) {
        LOG.warn("Error reading user info of '" + userName + "' by '" + request.getRemoteUser() + "'", e);
      }
    }
    return answer(users);
  }

  /**
   * Gets the call providers configurations of several users: the
   * configurations once, then by name the types configured for it.
   *
   * @param request the authenticated request
   * @param parameters the query parameters, {@code names} being the user names
   * @return {@code providers}: the configurations, as read without a name;
   *         {@code configured}: by name, the types configured for it;
   *         {@code withoutProvider}: the names answered with no configuration. A
   *         name in neither is to be read by
   *         {@code /portal/rest/webconferencing/providers/configuration}.
   */
  @GetMapping("providers/configuration/users")
  @Secured("users")
  @Operation(summary = "Get the call providers configurations of several users", method = "GET",
             description = "Answers the providers configurations once, then by asked name the types configured for it.")
  @Parameter(name = "names", in = ParameterIn.QUERY, required = true, description = "User names, 100 distinct ones at most",
             array = @ArraySchema(schema = @Schema(type = "string")))
  @ApiResponses(value = {
      @ApiResponse(responseCode = "200", description = "Request fulfilled"),
      @ApiResponse(responseCode = "400", description = "Too many names"),
      @ApiResponse(responseCode = "500", description = "The providers configurations cannot be read"),
  })
  public ResponseEntity<?> getUsersProvidersConfigurations(HttpServletRequest request,
                                                           @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters) {
    Set<String> userNames = distinctNames(parameters);
    if (userNames.size() > MAX_NAMES) {
      return refusal(HttpStatus.BAD_REQUEST, TOO_MANY_NAMES);
    }
    Locale locale = request.getLocale();
    Set<CallProviderConfiguration> providers;
    try {
      providers = webConferencingService.getProviderConfigurations(locale, null, false);
    } catch (Exception e) {
      LOG.warn("Error reading providers configuration by '" + request.getRemoteUser() + "'", e);
      return refusal(HttpStatus.INTERNAL_SERVER_ERROR, READ_ERROR);
    }
    Map<String, List<String>> configured = new LinkedHashMap<>();
    List<String> withoutProvider = new ArrayList<>();
    for (String userName : userNames) {
      try {
        Set<CallProviderConfiguration> confs = webConferencingService.getProviderConfigurations(locale, userName, false);
        if (confs.isEmpty()) {
          withoutProvider.add(userName);
        } else if (differOnlyInConfigured(confs, providers)) {
          configured.put(userName,
                         confs.stream()
                              .filter(CallProviderConfiguration::isConfigured)
                              .map(CallProviderConfiguration::getType)
                              .toList());
        }
      } catch (Exception e) {
        LOG.warn("Error reading providers configuration of '" + userName + "' by '" + request.getRemoteUser() + "'", e);
      }
    }
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("providers", providers);
    values.put("configured", configured);
    values.put("withoutProvider", withoutProvider);
    return answer(values);
  }

  /**
   * The distinct names asked, read as sent: a value converted to a list would
   * be split at its commas when there is one value only.
   */
  private static Set<String> distinctNames(MultiValueMap<String, String> parameters) {
    Set<String> names = new LinkedHashSet<>();
    parameters.getOrDefault("names", List.of()).stream().filter(StringUtils::isNotBlank).forEach(names::add);
    return names;
  }

  /** Whether each configuration is the one read without a name, but for whom it is configured. */
  private static boolean differOnlyInConfigured(Set<CallProviderConfiguration> confs, Set<CallProviderConfiguration> providers) {
    return confs.size() == providers.size()
        && confs.stream()
                .allMatch(conf -> providers.stream()
                                           .anyMatch(provider -> Objects.equals(conf.getType(), provider.getType())
                                               && Objects.equals(conf.getTitle(), provider.getTitle())
                                               && Objects.equals(conf.getDescription(), provider.getDescription())
                                               && conf.isActive() == provider.isActive()
                                               && conf.isLogEnabled() == provider.isLogEnabled()));
  }

  /**
   * The values written by the generator of the single reads, as their text:
   * another writer would not read their beans the same way. Never cached: the
   * answer depends on the viewer.
   */
  private static ResponseEntity<?> answer(Map<String, ?> values) {
    try {
      return ResponseEntity.ok()
                           .cacheControl(CacheControl.noStore())
                           .contentType(JSON)
                           .body(new JsonGeneratorImpl().createJsonObjectFromMap(values).toString());
    } catch (JsonException e) {
      LOG.warn("Cannot write the persons read", e);
      return refusal(HttpStatus.INTERNAL_SERVER_ERROR, READ_ERROR);
    }
  }

  /** A refusal carrying its message code, never cached. */
  private static ResponseEntity<Map<String, String>> refusal(HttpStatus status, String code) {
    return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("message", code));
  }

}
