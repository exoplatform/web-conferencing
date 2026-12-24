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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.webconferencing.WebConferencingService;

/**
 * A setting of a call provider that is not registered answers a 404 with a fixed
 * message.
 */
class RESTWebConferencingServiceProviderTest {

  @AfterEach
  void tearDown() {
    ConversationState.setCurrent(null);
  }

  @Test
  void anUnknownProviderIsNotFound() throws Exception {
    WebConferencingService webConferencing = mock(WebConferencingService.class);
    SpaceService spaceService = mock(SpaceService.class);
    Space space = mock(Space.class);
    when(spaceService.getSpaceById("1")).thenReturn(space);
    when(spaceService.isManager(space, "mary")).thenReturn(true);
    doThrow(new ObjectNotFoundException("unavailable")).when(webConferencing)
                                                       .updateVideoConferenceEnabled("1", true, "a-provider");
    ConversationState.setCurrent(new ConversationState(new Identity("mary")));

    Response response = new RESTWebConferencingService(webConferencing, null, spaceService).updateVideoConferenceEnabled("1",
                                                                                                                         true,
                                                                                                                         "a-provider");

    assertEquals(404, response.getStatus());
    assertEquals("Call provider not found", response.getEntity());
  }
}
