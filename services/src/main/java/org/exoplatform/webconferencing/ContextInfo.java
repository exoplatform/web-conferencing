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
package org.exoplatform.webconferencing;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * A lightweight info about current Platform context: space, chat room etc.
 * 
 * Created by The eXo Platform SAS
 * 
 * @author <a href="mailto:pnedonosko@exoplatform.com">Peter Nedonosko</a>
 * @version $Id: SpaceContextInfo.java 00000 Mar 30, 2017 pnedonosko $
 * 
 */
public class ContextInfo {

  /** The eXo container name. */
  private final String                         containerName;

  /** The space id (pretty name). */
  private final String                         spaceId;

  /** The room title. */
  private final String                         roomTitle;

  /** CometD server URL path. */
  private final String                         cometdPath;

  /** CometD server token. */
  private final String                         cometdToken;

  /** The providers config. */
  private final Set<CallProviderConfiguration> providersConfig;

  /** The locale resources. */
  private final Map<String, String>                  messages = new HashMap<String, String>();

  /** How long, in seconds, a started call alerts its participants. */
  private long                                       incomingCallTimeout;

  /** The current user, when the context is read for a page. */
  private UserInfo                                   user;

  /**
   * Instantiates a new context info.
   *
   * @param containerName the container name
   * @param spaceId the space id
   * @param roomTitle the room name
   * @param cometdPath the cometd path
   * @param cometdToken the cometd token
   * @param providersConfig the providers config
   */
  public ContextInfo(String containerName,
                     String spaceId,
                     String roomTitle,
                     String cometdPath,
                     String cometdToken,
                     Set<CallProviderConfiguration> providersConfig) {
    super();
    this.containerName = containerName;
    this.spaceId = spaceId;
    this.roomTitle = roomTitle;
    this.cometdPath = cometdPath;
    this.cometdToken = cometdToken;
    this.providersConfig = providersConfig;
  }

  /**
   * Instantiates a new context info.
   *
   * @param containerName the container name
   * @param spaceId the space id
   * @param roomTitle the room name
   * @param providersConfig the providers config
   */
  public ContextInfo(String containerName, String spaceId, String roomTitle, Set<CallProviderConfiguration> providersConfig) {
    this(containerName, spaceId, roomTitle, null, null, providersConfig);
  }

  /**
   * Gets the container name.
   *
   * @return the container name
   */
  public String getContainerName() {
    return containerName;
  }

  /**
   * Gets the cometd path (optional).
   *
   * @return the cometd path, can be <code>null</code>
   */
  public String getCometdPath() {
    return cometdPath;
  }

  /**
   * Gets the cometd token.
   *
   * @return the cometd token
   */
  public String getCometdToken() {
    return cometdToken;
  }

  /**
   * Gets the space id.
   *
   * @return the space id
   */
  public String getSpaceId() {
    return spaceId;
  }

  /**
   * Gets the room title.
   *
   * @return the room title
   */
  public String getRoomTitle() {
    return roomTitle;
  }

  /**
   * Gets how long, in seconds, a started call alerts its participants.
   *
   * @return the incoming call timeout in seconds
   */
  public long getIncomingCallTimeout() {
    return incomingCallTimeout;
  }

  /**
   * Sets how long, in seconds, a started call alerts its participants.
   *
   * @param incomingCallTimeout the incoming call timeout in seconds
   */
  public void setIncomingCallTimeout(long incomingCallTimeout) {
    this.incomingCallTimeout = incomingCallTimeout;
  }

  /**
   * Gets the providers config.
   *
   * @return the providers config
   */
  public Set<CallProviderConfiguration> getProvidersConfig() {
    return providersConfig;
  }

  /**
   * Gets the current user.
   *
   * @return the current user, can be <code>null</code>
   */
  public UserInfo getUser() {
    return user;
  }

  /**
   * Sets the current user.
   *
   * @param user the current user
   */
  public void setUser(UserInfo user) {
    this.user = user;
  }

  /**
   * Gets the localized messages.
   *
   * @return the locale resources
   */
  public Map<String, String> getMessages() {
    return messages;
  }

  /**
   * Adds the localized messages.
   *
   * @param localeResources the locale resources
   */
  public void addMessages(Map<String, String> localeResources) {
    this.messages.putAll(localeResources);
  }

}
