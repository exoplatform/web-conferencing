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
package org.exoplatform.webconferencing.server.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.webconferencing.WebConferencingService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * The session cookie of a signed in user is added when the secret key that signs
 * it is resolved, and the request goes on either way.
 */
class SessionFilterTest {

  private static final String    SECRET = "a-test-secret-of-at-least-32-characters";

  private WebConferencingService service;

  private HttpServletRequest     request;

  private HttpServletResponse    response;

  private FilterChain            chain;

  @BeforeEach
  void setUp() {
    service = mock(WebConferencingService.class);
    ExoContainer container = mock(ExoContainer.class);
    when(container.getComponentInstanceOfType(WebConferencingService.class)).thenReturn(service);
    ExoContainerContext.setCurrentContainer(container);
    request = mock(HttpServletRequest.class);
    when(request.getRemoteUser()).thenReturn("john");
    response = mock(HttpServletResponse.class);
    chain = mock(FilterChain.class);
  }

  @AfterEach
  void tearDown() {
    ExoContainerContext.setCurrentContainer(null);
  }

  @Test
  void theSessionCookieIsSignedWithTheSecretKey() throws Exception {
    when(service.getSecretKeyIfReady()).thenReturn(SECRET);

    new SessionFilter().doFilter(request, response, chain);

    ArgumentCaptor<Cookie> cookie = ArgumentCaptor.forClass(Cookie.class);
    verify(response).addCookie(cookie.capture());
    assertEquals("john",
                 Jwts.parser()
                     .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                     .build()
                     .parseSignedClaims(cookie.getValue().getValue())
                     .getPayload()
                     .get("username"));
    verify(chain).doFilter(request, response);
  }

  @Test
  void noCookieIsAddedWithoutASecretKey() throws Exception {
    new SessionFilter().doFilter(request, response, chain);

    verify(service, never()).getSecretKey();
    verify(response, never()).addCookie(any());
    verify(chain).doFilter(request, response);
  }
}
