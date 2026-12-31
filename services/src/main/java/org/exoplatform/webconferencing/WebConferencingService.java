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

import java.io.FileInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.text.DecimalFormat;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.jcr.Node;
import javax.jcr.PathNotFoundException;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import jakarta.persistence.PersistenceException;

import org.apache.commons.fileupload2.core.FileUploadException;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.json.JSONException;
import org.json.JSONObject;
import org.picocontainer.Startable;

import org.exoplatform.commons.api.persistence.ExoTransactional;
import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.ListAccess;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.component.ComponentPlugin;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.container.xml.ValueParam;
import org.exoplatform.ecm.utils.permission.PermissionUtil;
import org.exoplatform.services.cms.documents.DocumentService;
import org.exoplatform.services.cms.link.LinkManager;
import org.exoplatform.services.jcr.RepositoryService;
import org.exoplatform.services.jcr.access.PermissionType;
import org.exoplatform.services.jcr.core.ExtendedNode;
import org.exoplatform.services.jcr.core.ManageableRepository;
import org.exoplatform.services.jcr.ext.app.SessionProviderService;
import org.exoplatform.services.jcr.ext.common.SessionProvider;
import org.exoplatform.services.jcr.ext.hierarchy.NodeHierarchyCreator;
import org.exoplatform.services.jcr.impl.core.NodeImpl;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.organization.Group;
import org.exoplatform.services.organization.Membership;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.organization.User;
import org.exoplatform.services.organization.UserStatus;
import org.exoplatform.services.security.Authenticator;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.services.wcm.core.NodetypeConstant;
import org.exoplatform.services.wcm.utils.WCMCoreUtils;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.profile.ProfileFilter;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wcm.ext.component.document.service.ShareDocumentService;
import org.exoplatform.web.security.codec.AbstractCodec;
import org.exoplatform.web.security.codec.CodecInitializer;
import org.exoplatform.webconferencing.UserInfo.IMInfo;
import org.exoplatform.webconferencing.dao.CallDAO;
import org.exoplatform.webconferencing.dao.InviteDAO;
import org.exoplatform.webconferencing.dao.OriginDAO;
import org.exoplatform.webconferencing.dao.ParticipantDAO;
import org.exoplatform.webconferencing.dao.StorageException;
import org.exoplatform.webconferencing.domain.CallEntity;
import org.exoplatform.webconferencing.domain.InviteEntity;
import org.exoplatform.webconferencing.domain.OriginEntity;
import org.exoplatform.webconferencing.domain.ParticipantEntity;
import org.exoplatform.webconferencing.domain.ParticipantId;
import org.exoplatform.webconferencing.model.ConferenceCall;
import org.exoplatform.webconferencing.model.RecordingCall;
import org.exoplatform.webconferencing.model.RecordingInfo;
import org.exoplatform.webconferencing.storage.CallRecordingStorage;
import org.exoplatform.webconferencing.util.Mp4DurationReader;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Created by The eXo Platform SAS.
 *
 * @author <a href="mailto:pnedonosko@exoplatform.com">Peter Nedonosko</a>
 * @version $Id: SkypeService.java 00000 Feb 22, 2017 pnedonosko $
 */
public class WebConferencingService implements Startable {

  /** The Constant ID_MAX_LENGTH. */
  public static final int       ID_MAX_LENGTH                = 255;

  /** The Constant TEXT_MAX_LENGTH. */
  public static final int       TEXT_MAX_LENGTH              = 255;

  /** The Constant ARG_MAX_LENGTH. */
  public static final int       ARG_MAX_LENGTH               = 32;

  /** The Constant DATA_MAX_LENGTH. */
  public static final int       DATA_MAX_LENGTH              = 2000;

  /** The Constant MAX_RESULT_SIZE. */
  public static final int       MAX_RESULT_SIZE              = 30;

  /** The Constant SESSION_TOKEN_COOKIE. */
  public static final String    SESSION_TOKEN_COOKIE         = "webconf_session_token".intern();

  /** The operation call added. */
  public static final String          OPERATION_CALL_ADDED         = "call-added";

  /** The operation call started. */
  public static final String          OPERATION_CALL_STARTED       = "call-started";

  /** The operation call joined. */
  public static final String          OPERATION_CALL_JOINED        = "call-joined";

  /** The operation call leaved. */
  public static final String          OPERATION_CALL_LEAVED        = "call-leaved";

  /** The operation call declined. */
  public static final String          OPERATION_CALL_DECLINED      = "call-declined";

  /** The operation call missed. */
  public static final String          OPERATION_CALL_MISSED        = "call-missed";

  /** The operation call stopped. */
  public static final String          OPERATION_CALL_STOPPED       = "call-stopped";

  /** The operation call deleted. */
  public static final String          OPERATION_CALL_DELETED       = "call-deleted";

  /** The operation call recorded. */
  public static final String          OPERATION_CALL_RECORDED      = "call-recorded";

  /** The status ok. */
  public static final String          STATUS_OK                    = "ok";

  /** The status not ok. */
  public static final String          STATUS_NOT_OK                = "ko";

  public static final String    EVENT_CALL_CREATED           = "exo.webconferencing.callCreated";

  public static final String    EVENT_CALL_STARTED           = "exo.webconferencing.callStarted";

  public static final String    EVENT_CALL_JOINDED           = "exo.webconferencing.callJoined";

  public static final String    EVENT_CALL_LEFT              = "exo.webconferencing.callLeft";

  public static final String    EVENT_CALL_STOPPED           = "exo.webconferencing.callStopped";

  public static final String    EVENT_CALL_RECORDED          = "exo.webconferencing.callRecorded";

  /**
   * Broadcast once per participant who did not answer a call before its incoming call alert timed out, or before
   * the call stopped. The source is the call, the data holds the participant in {@link #EVENT_DATA_USER_ID}, the
   * user who started the call in {@link #EVENT_DATA_CALLER_ID} and, for a group call that had already ended,
   * {@link #EVENT_DATA_CALL_ENDED}.
   */
  public static final String    EVENT_CALL_MISSED            = "exo.webconferencing.callMissed";

  /**
   * Broadcast once per participant who declines a call that alerted its participants. The source is the call,
   * the data holds the user who started the call in {@link #EVENT_DATA_USER_ID}, the one the decline is reported
   * to, and the participant who declined in {@link #EVENT_DATA_DECLINER_ID}.
   */
  public static final String    EVENT_CALL_DECLINED          = "exo.webconferencing.callDeclined";

  /**
   * Broadcast once per call start whose incoming call alert closed with at least one decline: when the alert
   * timed out, or when the call stopped before. The source is the call, the data holds the user who started the
   * call in {@link #EVENT_DATA_USER_ID} and the participants who declined it in
   * {@link #EVENT_DATA_DECLINER_IDS}.
   */
  public static final String    EVENT_CALL_DECLINES_CLOSED   = "exo.webconferencing.callDeclinesClosed";

  /** The key of the user concerned by a call event, in the event data. */
  public static final String    EVENT_DATA_USER_ID           = "user_id";

  /** The key of the user who started the call, in the data of {@link #EVENT_CALL_MISSED}. */
  public static final String    EVENT_DATA_CALLER_ID         = "caller_id";

  /**
   * The key telling, in the data of {@link #EVENT_CALL_MISSED}, that a group call had already ended when the
   * participant missed it: <code>"true"</code>, absent otherwise.
   */
  public static final String    EVENT_DATA_CALL_ENDED        = "call_ended";

  /** The key of the participant who declined the call, in the data of {@link #EVENT_CALL_DECLINED}. */
  public static final String    EVENT_DATA_DECLINER_ID       = "decliner_id";

  /**
   * The key of the participants who declined the call, comma separated, in the data of
   * {@link #EVENT_CALL_DECLINES_CLOSED}.
   */
  public static final String    EVENT_DATA_DECLINER_IDS      = "decliner_ids";

  public static final String    ROOM_DEFAULT_AVATAR_URL      = "/webconferencing/skin/images/room-default.jpg";

  /** The Constant CALL_OWNER_SCOPE_NAME. */
  protected static final String CALL_OWNER_SCOPE_NAME        = "webconferencing.callOwner".intern();

  /** The Constant CALL_ID_SCOPE_NAME. */
  protected static final String CALL_ID_SCOPE_NAME           = "webconferencing.callId".intern();

  /** The Constant USER_CALLS_SCOPE_NAME. */
  protected static final String USER_CALLS_SCOPE_NAME        = "webconferencing.user.calls".intern();

  /** The Constant PROVIDER_SCOPE_NAME. */
  protected static final String PROVIDER_SCOPE_NAME          = "webconferencing.provider".intern();

  /** The Constant JWT_CONFIGURATION_PROPERTIES. */
  protected static final String JWT_CONFIGURATION_PROPERTIES = "jwt-configuration";

  /** The Constant SECRET_KEY. */
  protected static final String SECRET_KEY                   = "secret-key";

  /** The init param holding how long, in seconds, a started call alerts its participants. */
  protected static final String INCOMING_CALL_TIMEOUT        = "incoming-call-timeout";

  /** The default duration, in seconds, of an incoming call alert. */
  protected static final long   DEFAULT_INCOMING_CALL_TIMEOUT = 60;

  /**
   * The init param holding how long, in seconds, the leave of a call window whose connection ended waits, once
   * Cometd detected that end: a window reloaded joins again meanwhile and stays in the call.
   */
  protected static final String LEAVE_GRACE_TIME             = "leave-grace-time";

  /** The default leave grace time, in seconds. */
  protected static final long   DEFAULT_LEAVE_GRACE_TIME     = 0;

  /**
   * How long after the incoming call alert times out the missed call is checked, in seconds: a client starts
   * its alert once the call state reached it and the call was read, so it may still be answered a little after
   * the timeout counted from the call start.
   */
  protected static final long   MISSED_CALL_CHECK_MARGIN     = 10;

  /**
   * The threads marking and notifying the participants who missed a call: a large space call does not hold up
   * the other calls' notifications, and the conditional marks notify each participant once whatever runs
   * concurrently.
   */
  protected static final int    MISSED_CALL_THREADS          = 4;

  /** The longest incoming call alert, in seconds: the longest delay a browser timer accepts. */
  protected static final long   MAX_INCOMING_CALL_TIMEOUT    = Integer.MAX_VALUE / 1000;

  /**
   * How much later than in memory the start date of a call may read from the storage, in milliseconds: a
   * storage keeping whole seconds rounds the fraction up or down.
   */
  public static final long      LAST_DATE_PRECISION          = 1000;

  /**
   * How many participants of a removed call are marked by one locking select and one update: the size of an
   * <code>IN</code> list the databases accept, and of the set of rows one transaction locks.
   */
  protected static final int    PARTICIPANTS_BATCH_SIZE      = 500;

  protected static final String VIDEO_CONFERENCE_IS_ENABLED  = "videoConferenceEnabled";

  /** The init params naming the recording settings. */
  protected static final String RECORDING_CONFIGURATION_PROPERTIES = "recording-configuration";

  /**
   * The size limit of a recording upload, in MB, 0 for none
   * ({@code exo.webconferencing.recording.uploadLimitMB}).
   */
  protected static final String RECORDING_UPLOAD_LIMIT_MB          = "upload-limit-mb";

  /**
   * How long after the end of a range a recording still counts as made in it,
   * in hours ({@code exo.webconferencing.recording.occurrenceGraceHours}).
   */
  protected static final String RECORDING_OCCURRENCE_GRACE_HOURS   = "occurrence-grace-hours";

  /**
   * The time zone the recorder writes a recording's start in, in its file
   * name ({@code exo.webconferencing.recording.recorderTimeZone}).
   */
  protected static final String RECORDING_RECORDER_TIME_ZONE       = "recorder-time-zone";

  /** The default grace after the end of a range, in hours. */
  protected static final int    DEFAULT_RECORDING_GRACE_HOURS      = 12;

  /**
   * The longest grace a recording may be filed under an occurrence with: a
   * week, the longest the agenda takes when it finds the occurrence a
   * recording was made in, so that both read the same occurrence.
   */
  public static final int       MAX_RECORDING_GRACE_HOURS          = 168;

  /** The message code of an invalid call id. */
  public static final String    RECORDINGS_INVALID_CALL_ID         = "webconferencing.recordings.invalidCallId";

  /** The message code of an invalid range of recording dates. */
  public static final String    RECORDINGS_INVALID_RANGE           = "webconferencing.recordings.invalidRange";

  /** The message code of a missing meeting link. */
  public static final String    RECORDINGS_INVALID_URL             = "webconferencing.recordings.invalidUrl";

  /** The message code of an unknown call. */
  public static final String    RECORDINGS_CALL_NOT_FOUND          = "webconferencing.recordings.callNotFound";

  /** The message code of a link no active provider recognises. */
  public static final String    RECORDINGS_OTHER_PROVIDER          = "webconferencing.recordings.otherProvider";

  /** The message code of a viewer who is not a member of the call's space. */
  public static final String    RECORDINGS_NOT_SPACE_MEMBER        = "webconferencing.recordings.notSpaceMember";

  /** The message code of a viewer who is not a participant of the call. */
  public static final String    RECORDINGS_NOT_PARTICIPANT         = "webconferencing.recordings.notParticipant";

  /** The message code of a viewer with no usable identity. */
  public static final String    RECORDINGS_NO_IDENTITY             = "webconferencing.recordings.noIdentity";

  /** The message code of a repository failure while reading recordings. */
  public static final String    RECORDINGS_STORAGE_ERROR           = "webconferencing.recordings.storageError";

  /** The message code of a missing file identifier. */
  public static final String    RECORDINGS_INVALID_DOCUMENT_ID     = "webconferencing.recordings.invalidDocumentId";

  /**
   * Represent Space in calls.
   */
  public class SpaceInfo extends GroupInfo {

    /** The space group id. */
    protected final String groupId;

    /**
     * Instantiates a new space info.
     *
     * @param socialSpace the social space
     */
    public SpaceInfo(Space socialSpace) {
      super(socialSpace.getPrettyName(), socialSpace.getDisplayName());
      this.groupId = socialSpace.getGroupId();
    }

    /**
     * Gets the group id of the space.
     *
     * @return the groupId
     */
    public String getGroupId() {
      return groupId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getType() {
      return OWNER_TYPE_SPACE;
    }
  }

  /**
   * Represent Space event call.
   */
  public class SpaceEventInfo extends GroupInfo {

    /** The space group id. */
    protected final String groupId;
    
    /**
     * Instantiates a new space event info. A space hosts a space event, a
     * user hosts a personal event: a host that is not a space takes the
     * user's profile link and avatar, and has no group id.
     *
     * @param hostIdentity the identity of the space or the user hosting the
     *          event
     */
    public SpaceEventInfo(Identity hostIdentity) {
      super(hostIdentity.getId(), hostIdentity.getRemoteId());
      if (hostIdentity.isSpace()) {
        Space space = spaceService.getSpaceByPrettyName(hostIdentity.getRemoteId());
        if (space == null) {
          throw new IllegalStateException("Cannot find the space hosting the event: " + hostIdentity.getRemoteId());
        }
        this.profileLink = space.getUrl();
        this.avatarLink = space.getAvatarUrl() != null ? space.getAvatarUrl() : LinkProvider.SPACE_DEFAULT_AVATAR_URL;
        this.groupId = space.getGroupId();
      } else {
        Profile profile = hostIdentity.getProfile();
        String avatar = profile != null ? profile.getAvatarUrl() : null;
        this.profileLink = LinkProvider.getUserProfileUri(hostIdentity.getRemoteId());
        this.avatarLink = avatar != null ? avatar : LinkProvider.PROFILE_DEFAULT_AVATAR_URL;
        this.groupId = null;
      }
    }

    /**
     * Gets the group id of the space hosting the event.
     *
     * @return the groupId, null when a user hosts the event
     */
    public String getGroupId() {
      return groupId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getType() {
      return OWNER_TYPE_SPACEEVENT;
    }
  }

  /**
   * Represent Chat room in calls.
   */
  public class RoomInfo extends GroupInfo {

    /**
     * Instantiates a new room info.
     *
     * @param id the id
     * @param title the title
     */
    public RoomInfo(String id, String title) {
      super(id, title);
      this.profileLink = IdentityInfo.EMPTY;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getType() {
      return OWNER_TYPE_CHATROOM;
    }
  }

  /** The Constant ALL_USERS. */
  public static final String                         ALL_USERS              = "*";

  /** The Constant GROUP. */
  public static final String                         GROUP                  = "group";

  /** The Constant USER. */
  public static final String                         USER                   = "user";

  /** The Constant OWNER_TYPE_USER. */
  public static final String                         OWNER_TYPE_USER       = "user";
  
  /** The Constant OWNER_TYPE_SPACE. */
  public static final String                         OWNER_TYPE_SPACE       = "space";
  
  /** The Constant OWNER_TYPE_SPACEEVENT. */
  public static final String                         OWNER_TYPE_SPACEEVENT       = "space_event";

  /** The Constant OWNER_TYPE_CHATROOM. */
  public static final String                         OWNER_TYPE_CHATROOM    = "chat_room";

  /**
   * The most attendees a recording's call may list for them to be taken as the
   * people who may be its speakers (EXO-92126).
   */
  public static final int                            MAX_RECORDING_ATTENDEES = 20;
  
  /** The Constant CMS_GROUPS_PATH. */
  public static final String                         CMS_GROUPS_PATH        = "groupsPath";

  /** The name of a space's Documents folder. */
  public static final String                         SPACE_DOCUMENTS_FOLDER = "Documents";

  /** The Constant EXO_TITLE_PROP. */
  public static final String                         EXO_TITLE_PROP         = "exo:title";

  /** The Constant NT_FILE. */
  public static final String                         NT_FILE                = "nt:file";

  /** The Constant JCR_CONTENT. */
  public static final String                         JCR_CONTENT            = "jcr:content";

  /** The Constant JCR_DATA. */
  public static final String                         JCR_DATA               = "jcr:data";

  /** The Constant JCR_MIME_TYPE. */
  public static final String                         JCR_MIME_TYPE          = "jcr:mimeType";

  /** The Constant JCR_LAST_MODIFIED_PROP. */
  public static final String                         JCR_LAST_MODIFIED_PROP = "jcr:lastModified";

  /** The Constant EXO_RSS_ENABLE_PROP. */
  public static final String                         EXO_RSS_ENABLE_PROP    = "exo:rss-enable";

  /** The Constant NT_RESOURCE. */
  public static final String                         NT_RESOURCE            = "nt:resource";

  /** The Constant MIX_PRIVILEGEABLE. */
  public static final String                         MIX_PRIVILEGEABLE      = "exo:privilegeable";

  /** The Constant LOG. */
  protected static final Log                         LOG                    = ExoLogger.getLogger(WebConferencingService.class);

  /** The name under which the secret of the call session tokens is resolved. */
  static final String                                SECRET_KEY_NAME        = "webconferencing.jwt.secret";

  private static final String                        PARTICIPANTS_STATE_ERROR = "Error while updating participants state ";

  /** SHA-256 of the values that do not count as the installation's own. */
  static final String[]                              SECRET_KEY_REFUSED_SHA256 = {
      "059ad5e40ec22575e696893fdbaca768594b74f66e58337f0b3ea103f34a6208",
      "80f58b2beb96cebaeee61b9c9af5746457494034703a3cf356b28e60e1e07dfc",
      "fbec54cbe3e2fd8d4893b3e681e50d10be9bacf9798c810b5ec0fd960542446c" };

  /** How long, in seconds, a caller waits for the secret key to be resolved. */
  private static final long                          SECRET_KEY_WAIT_SECONDS = 2;

  /** The configured secret key. */
  private final String                               configuredSecretKey;

  /** The secret key, <code>null</code> until it is prepared. */
  private volatile InstallationSecret                secretKey;

  /** Whether the missing secret key was logged. */
  private final AtomicBoolean                        secretKeyMissingLogged = new AtomicBoolean();

  /** Resolves the secret key. */
  private final InstallationSecretService            installationSecretService;

  /** How long, in seconds, a started call alerts its participants before they missed it. */
  protected final long                               incomingCallTimeout;

  /** How long, in seconds, the leave of a call window whose connection ended waits. */
  protected final long                               leaveGraceTime;

  /** Runs the missed call check of each started call once its incoming call alert timed out. */
  protected final ScheduledExecutorService           missedCallTimer;

  /** The organization. */
  protected final OrganizationService                organization;

  /** The social identity manager. */
  protected final IdentityManager                    socialIdentityManager;

  /** The listener service. */
  protected final ListenerService                    listenerService;

  /** The settings service. */
  protected final SettingService                     settingService;

  /** The calls storage. */
  protected final CallDAO                            callStorage;

  /** The participants storage. */
  protected final ParticipantDAO                     participantsStorage;
  
  /** The call origins storage. */
  protected final OriginDAO                          originsStorage;

  /** The invite storage. */
  protected final InviteDAO                          inviteStorage;

  /** The providers. */
  protected final Map<String, CallProvider>          providers              = new ConcurrentHashMap<>();

  /** The space service. */
  protected SpaceService                             spaceService;

  /** The share service. */
  protected ShareDocumentService                     shareService;

  /** The user listeners. */
  protected final Map<String, Set<UserCallListener>> userListeners          = new ConcurrentHashMap<>();

  /** The upload service. */
  protected final UploadService                      uploadService;

  /** The repository service. */
  protected final RepositoryService                  repositoryService;

  /** The session providers. */
  protected final SessionProviderService             sessionProviders;

  /** The node creator. */
  protected final NodeHierarchyCreator               nodeCreator;

  /** The identity registry. */
  protected final IdentityRegistry                   identityRegistry;

  /** The authenticator. */
  protected final Authenticator                      authenticator;

  /** The Link manager. */
  protected final LinkManager                        linkManager;

  private AbstractCodec                              codec;

  /** When this server started: a call last started before it was left started by a previous run, or runs elsewhere. */
  private final Date                                 serverStart            = new Date();

  /** The size limit of a recording upload, in MB, 0 for none. */
  protected final int                                recordingUploadLimitMB;

  /** The grace added to the end of a range of recording dates, in hours. */
  protected final int                                recordingGraceHours;

  /** Reads and stamps the recordings in JCR. */
  protected final CallRecordingStorage               recordingStorage;

  /**
   * Checks is ID valid (not null, not empty and not longer of {@value #ID_MAX_LENGTH} chars).
   *
   * @param id the id
   * @return true, if is valid id
   */
  public static boolean isValidId(String id) {
    return id != null && id.length() > 0 && id.length() <= ID_MAX_LENGTH;
  }

  /**
   * Checks if is valid text (null, not empty and not longer of {@value #TEXT_MAX_LENGTH} chars).
   *
   * @param text the text
   * @return true, if is valid text
   */
  public static boolean isValidText(String text) {
    return text == null || (text.length() > 0 && text.length() <= TEXT_MAX_LENGTH);
  }

  /**
   * Checks if argument valid (null or not empty and not longer of {@value #ARG_MAX_LENGTH} chars).
   *
   * @param arg the arg
   * @return true, if is valid arg
   */
  public static boolean isValidArg(String arg) {
    return arg == null || (arg.length() > 0 && arg.length() <= ARG_MAX_LENGTH);
  }

  /**
   * Checks if argument not null (also not empty and not longer of {@value #ARG_MAX_LENGTH} chars).
   *
   * @param arg the arg
   * @return true, if is not null arg
   */
  public static boolean isNotNullArg(String arg) {
    return arg != null && arg.length() > 0 && arg.length() <= ARG_MAX_LENGTH;
  }

  /**
   * Checks if data valid (null or not empty and not longer of {@value #DATA_MAX_LENGTH} bytes in UTF8
   * encoding).
   *
   * @param data the data
   * @return true, if is valid data
   * @throws UnsupportedEncodingException if UTF8 encoding not found in runtime
   */
  public static boolean isValidData(String data) throws UnsupportedEncodingException {
    return data == null || (data.length() > 0 && data.getBytes("UTF8").length <= DATA_MAX_LENGTH);
  }

  /**
   * Instantiates a new web conferencing service.
   *
   * @param organization the organization
   * @param socialIdentityManager the social identity manager
   * @param listenerService the listener service
   * @param settingService the setting service
   * @param callStorage the call storage
   * @param participantsStorage the participants storage
   * @param originsStorage the origins storage
   * @param inviteStorage the invite storage
   * @param uploadService the upload service
   * @param repositoryService the repository service
   * @param sessionProviders the session providers
   * @param nodeCreator the node creator
   * @param identityRegistry the identity registry
   * @param authenticator the authenticator
   * @param shareService the share service
   * @param initParams the init params: the JWT secret and the recording
   *          settings (upload limit, grace after a range's end)
   * @param linkManager the link manager
   * @param codecInitializer the codec initializer
   * @param installationSecretService resolves the secret of the call session
   *          tokens
   */
  public WebConferencingService(OrganizationService organization,
                                IdentityManager socialIdentityManager,
                                ListenerService listenerService,
                                SettingService settingService,
                                CallDAO callStorage,
                                ParticipantDAO participantsStorage,
                                OriginDAO originsStorage,
                                InviteDAO inviteStorage,
                                UploadService uploadService,
                                RepositoryService repositoryService,
                                SessionProviderService sessionProviders,
                                NodeHierarchyCreator nodeCreator,
                                IdentityRegistry identityRegistry,
                                Authenticator authenticator,
                                ShareDocumentService shareService,
                                InitParams initParams,
                                LinkManager linkManager,
                                CodecInitializer codecInitializer,
                                InstallationSecretService installationSecretService) {
    this.organization = organization;
    this.socialIdentityManager = socialIdentityManager;
    this.listenerService = listenerService;
    this.settingService = settingService;
    this.callStorage = callStorage;
    this.participantsStorage = participantsStorage;
    this.originsStorage = originsStorage;
    this.inviteStorage = inviteStorage;
    this.uploadService = uploadService;
    this.repositoryService = repositoryService;
    this.sessionProviders = sessionProviders;
    this.nodeCreator = nodeCreator;
    this.identityRegistry = identityRegistry;
    this.authenticator = authenticator;
    PropertiesParam jwtSecretParam = initParams.getPropertiesParam(JWT_CONFIGURATION_PROPERTIES);
    this.configuredSecretKey = jwtSecretParam.getProperty(SECRET_KEY);
    this.installationSecretService = installationSecretService;
    // A usable configured key is available at once; a generated one is prepared by start()
    if (InstallationSecretService.isOwnSecret(configuredSecretKey, SECRET_KEY_REFUSED_SHA256)) {
      prepareSecretKey();
    }
    this.incomingCallTimeout = readIncomingCallTimeout(initParams);
    this.leaveGraceTime = readLeaveGraceTime(initParams);
    AtomicInteger missedCallThreads = new AtomicInteger();
    this.missedCallTimer = Executors.newScheduledThreadPool(MISSED_CALL_THREADS, runnable -> {
      Thread thread = new Thread(runnable, "webconferencing-missed-call-" + missedCallThreads.incrementAndGet());
      thread.setDaemon(true);
      return thread;
    });
    this.shareService = shareService;
    this.linkManager = linkManager;
    PropertiesParam recordingParam = initParams.getPropertiesParam(RECORDING_CONFIGURATION_PROPERTIES);
    this.recordingUploadLimitMB = readNonNegativeInt(recordingParam, RECORDING_UPLOAD_LIMIT_MB, 0);
    this.recordingGraceHours = capGraceHours(readNonNegativeInt(recordingParam,
                                                                RECORDING_OCCURRENCE_GRACE_HOURS,
                                                                DEFAULT_RECORDING_GRACE_HOURS));
    this.recordingStorage = new CallRecordingStorage(repositoryService,
                                                     nodeCreator,
                                                     linkManager,
                                                     readZone(recordingParam, RECORDING_RECORDER_TIME_ZONE));
    try {
      this.codec = codecInitializer.getCodec();
    } catch (Exception e) {
      LOG.error("Error initializing codecs", e);
    }
  }

  private static long readIncomingCallTimeout(InitParams initParams) {
    ValueParam param = initParams.getValueParam(INCOMING_CALL_TIMEOUT);
    if (param != null && StringUtils.isNotBlank(param.getValue())) {
      try {
        long timeout = Long.parseLong(param.getValue().trim());
        if (timeout > 0 && timeout <= MAX_INCOMING_CALL_TIMEOUT) {
          return timeout;
        }
      } catch (NumberFormatException e) {
        // logged below
      }
      LOG.warn("Wrong {} value '{}', using {} seconds", INCOMING_CALL_TIMEOUT, param.getValue(), DEFAULT_INCOMING_CALL_TIMEOUT);
    }
    return DEFAULT_INCOMING_CALL_TIMEOUT;
  }

  private static long readLeaveGraceTime(InitParams initParams) {
    ValueParam param = initParams.getValueParam(LEAVE_GRACE_TIME);
    if (param != null && StringUtils.isNotBlank(param.getValue())) {
      try {
        long graceTime = Long.parseLong(param.getValue().trim());
        if (graceTime >= 0 && graceTime <= MAX_INCOMING_CALL_TIMEOUT) {
          return graceTime;
        }
      } catch (NumberFormatException e) {
        // logged below
      }
      LOG.warn("Wrong {} value '{}', using {} seconds", LEAVE_GRACE_TIME, param.getValue(), DEFAULT_LEAVE_GRACE_TIME);
    }
    return DEFAULT_LEAVE_GRACE_TIME;
  }

  protected UserInfo userInfo(String id) throws IdentityStateException {
    User user;
    try {
      user = organization.getUserHandler().findUserByName(id, UserStatus.ANY);
    } catch (Exception e) {
      throw new IdentityStateException("Error finding user in organization service", e);
    }
    if (user != null) {
      // Check if user not disabled
      if (user.isEnabled()) {
        @SuppressWarnings("deprecation")
        org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                         socialIdentityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME,
                                                                                                                   id,
                                                                                                                   true);
        if (userIdentity != null) {
          Profile socialProfile = userIdentity.getProfile();

          UserInfo info = new UserInfo(user.getUserName(), user.getFirstName(), user.getLastName());
          info.setAvatarLink(socialProfile.getAvatarUrl());
          info.setProfileLink(LinkProvider.getUserProfileUri(id));
          return info;
        } else {
          LOG.warn("Social identity not found for " + user.getUserName() + " (" + user.getFirstName() + " " + user.getLastName()
              + ")");
        }
      } else if (LOG.isDebugEnabled()) {
        LOG.debug("Ignore disabled user (treat as not found): '" + id + "'");
      }
    } else if (LOG.isDebugEnabled()) {
      LOG.debug("User not found: '" + id + "'");
    }
    return null;
  }
  
  /**
   * Gets the user info.
   *
   * @param id the id
   * @return the user info
   * @throws IdentityStateException if error happened during searching the user in Organization Service
   */
  public UserInfo getUserInfo(String id) throws IdentityStateException {
    return userInfo(id);
  }

  /**
   * Gets the space info, it will return actual space members at the moment of invocation.
   *
   * @param spacePrettyName the space pretty name
   * @return the space info
   * @throws IdentityStateException if error reading space member in Organization Service
   * @throws StorageException if error reading saved group call ID associated with a space
   */
  public SpaceInfo getSpaceInfo(String spacePrettyName) throws IdentityStateException, StorageException {
    return getSpaceInfo(spacePrettyName, true);
  }

  /**
   * Gets the space info, with or without the space members.
   *
   * @param spacePrettyName the space pretty name
   * @param withMembers <code>true</code> for the actual space members at the moment of invocation,
   *          <code>false</code> for a space which holds no member, none being read
   * @return the space info, or <code>null</code> if the space is not found
   * @throws IdentityStateException if error reading space member in Organization Service
   * @throws StorageException if error reading saved group call ID associated with a space
   */
  public SpaceInfo getSpaceInfo(String spacePrettyName, boolean withMembers) throws IdentityStateException,
                                                                             StorageException {
    return spaceInfo(spacePrettyName, findSpaceCallId(spacePrettyName), withMembers);
  }

  /**
   * Tells whether {@link #getSpaceInfo(String)} answers a user among the members of a space, reading that user only.
   * The space may list the user in another case than the account's name, which is the one a member is answered
   * under.
   *
   * @param spacePrettyName the space pretty name
   * @param userName the user name
   * @return <code>true</code> if the space exists and lists the user, whose account is found, enabled, with a social
   *         identity, and named exactly <code>userName</code>
   * @throws IdentityStateException if error reading the user in Organization Service
   */
  public boolean isEnabledSpaceMember(String spacePrettyName, String userName) throws IdentityStateException {
    Space space = spaceService.getSpaceByPrettyName(spacePrettyName);
    if (space == null || space.getMembers() == null) {
      return false;
    }
    for (String member : space.getMembers()) {
      if (member.equalsIgnoreCase(userName)) {
        UserInfo user = userInfo(member);
        if (user != null && user.getId().equals(userName)) {
          return true;
        }
      }
    }
    return false;
  }
  
  /**
   * Gets the space event info for a requester, it will return actual event
   * participants at the moment of invocation. Even participants will be
   * resolved from the owner and given spaces' members plus given participants
   * IDs. The details are given only to a user who may change the event's web
   * conference; a given space the requester cannot view adds no member.
   *
   * @param requester the name of the user asking
   * @param spaceIdentityId the space identity id
   * @param partIds the participants IDs (attendees) added to the event directly
   * @param spacesPrettyName the Social spaces' pretty names for add its members as
   *          participants (attendees) to the event
   * @return the space event info, or {@code null} if the host is not found or
   *         the requester may not change the event's web conference: one who
   *         may neither add content to the host space nor manage it, or who
   *         may not create the events of the host user's calendars
   * @throws IdentityStateException the identity state exception
   * @throws StorageException the storage exception
   */
  public SpaceEventInfo getSpaceEventInfo(String requester,
                                          String spaceIdentityId,
                                          String[] partIds,
                                          String[] spacesPrettyName) throws IdentityStateException,
                                                                     StorageException {
    Identity host = socialIdentityManager.getIdentity(spaceIdentityId);
    if (host == null || requester == null || !canHostEventCall(host, requester)) {
      return null;
    }
    List<String> viewableSpaces = new ArrayList<>();
    for (String prettyName : spacesPrettyName) {
      Space space = spaceService.getSpaceByPrettyName(prettyName);
      if (space != null && spaceService.canViewSpace(space, requester)) {
        viewableSpaces.add(prettyName);
      }
    }
    return spaceEventInfo(spaceIdentityId,
                          findLastSpaceEventCallId(spaceIdentityId),
                          partIds,
                          viewableSpaces.toArray(new String[0]));
  }

  /**
   * Tells whether a user may create or change the web conference of an event, as the agenda decides who creates and
   * edits the events of a calendar: for a space event, one who may add content to the host space or who manages it;
   * for a personal event, its host user or a colleague the host shared a calendar with for editing.
   *
   * @param host the identity hosting the event
   * @param userName the user name
   * @return <code>true</code> if the user may create or change the event's web conference
   */
  private boolean canHostEventCall(Identity host, String userName) {
    if (host.isSpace()) {
      Space space = spaceService.getSpaceByPrettyName(host.getRemoteId());
      return space != null && (spaceService.canRedactOnSpace(space, userName) || spaceService.canManageSpace(space, userName));
    }
    return isEventHost(host, userName);
  }

  /**
   * Tells whether the agenda lets a user create the events of a host user's calendars, which an edit share on one of
   * them grants.
   *
   * @param host the user identity hosting the event
   * @param userName the user name
   * @return <code>true</code> if the user may create events in one of the host's calendars
   */
  private boolean canCreateEventsOf(Identity host, String userName) {
    if (!host.isUser() || host.getId() == null) {
      return false;
    }
    Identity user = socialIdentityManager.getOrCreateUserIdentity(userName);
    if (user == null || user.getId() == null) {
      return false;
    }
    long hostId = Long.parseLong(host.getId());
    long userId = Long.parseLong(user.getId());
    return canCreateEventIn(eventCalendarRights(), hostId, userId);
  }

  private boolean canCreateEventIn(EventCalendarRights rights, long hostId, long userId) {
    try {
      return rights.canCreateEventIn(hostId, userId);
    } catch (RuntimeException e) {
      LOG.warn("Cannot read whether identity {} may create events of identity {}, read as not", userId, hostId, e);
      return false;
    }
  }

  /**
   * Gets the rights over the events of the calendar add-on, found in the container each time: its Spring context
   * starts after this service, and it may not be installed.
   *
   * @return the calendar add-on's rights, {@link EventCalendarRights#NONE} when it is not installed or cannot be
   *         found, never <code>null</code>
   */
  EventCalendarRights eventCalendarRights() {
    try {
      EventCalendarRights rights = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(EventCalendarRights.class);
      return rights == null ? EventCalendarRights.NONE : rights;
    } catch (RuntimeException e) {
      LOG.warn("Could not read the calendar add-on's rights over the events, read as none", e);
      return EventCalendarRights.NONE;
    }
  }

  /**
   * Tells whether an event holds a call: one of the web conferences the calendar add-on gives the event links to it.
   * A link is the call's when a provider reads the call's id out of it ({@link CallProvider#findCallId(String)});
   * a link no provider reads names the call as its last path segment or as the whole value of one of its query
   * parameters.
   *
   * @param rights the calendar add-on's rights
   * @param eventId the event id
   * @param callId the call id
   * @return <code>true</code> if one of the event's web conferences links to the call
   */
  private boolean eventHoldsCall(EventCalendarRights rights, long eventId, String callId) {
    return eventConferenceUrls(rights, eventId).stream().anyMatch(url -> linksToCall(url, callId));
  }

  private List<String> eventConferenceUrls(EventCalendarRights rights, long eventId) {
    try {
      List<String> urls = rights.eventConferenceUrls(eventId);
      return urls == null ? Collections.emptyList() : urls;
    } catch (RuntimeException e) {
      LOG.warn("Cannot read the web conferences of event {}", eventId, e);
      return Collections.emptyList();
    }
  }

  private boolean linksToCall(String url, String callId) {
    if (StringUtils.isBlank(url) || StringUtils.isEmpty(callId)) {
      return false;
    }
    boolean answered = false;
    for (CallProvider registeredProvider : providers.values()) {
      CallProvider provider = getProvider(registeredProvider.getType());
      if (provider != null && provider.isActive()) {
        String found = provider.findCallId(url);
        if (found != null) {
          if (found.equals(callId)) {
            return true;
          }
          answered = true;
        }
      }
    }
    return !answered && linksTo(url, callId);
  }

  /**
   * Tells whether a link names a call's id as a whole token, either as the last segment of its path or as the whole
   * value of one of its query parameters.
   */
  static boolean linksTo(String url, String callId) {
    return Pattern.compile("(^|[/=])" + Pattern.quote(callId) + "($|[?&#])").matcher(url).find();
  }

  /**
   * Tells whether a user on a call may change it: update its information or participants, delete it or change its
   * invitations. The call of an event is changed only by whoever may change the event's web conference, as it is
   * created; any other call by anyone on it.
   *
   * @param call the call
   * @param userId the user id, may be <code>null</code>
   * @return <code>true</code> if the user may change the call
   */
  public boolean canChangeCall(CallInfo call, String userId) {
    return canChangeCall(call, userId, null);
  }

  /**
   * Tells whether a user on a call may change it, as {@link #canChangeCall(CallInfo, String)} does, for a change
   * coming from an event of the agenda: the call of an event is then changed by whoever may change the event's web
   * conference, and also by whoever the agenda lets edit that event, an event of the call's host one of whose web
   * conferences links to the call.
   *
   * @param call the call
   * @param userId the user id, may be <code>null</code>
   * @param eventId the id of the agenda event the change comes from, <code>null</code> when it comes from none
   * @return <code>true</code> if the user may change the call
   */
  public boolean canChangeCall(CallInfo call, String userId, String eventId) {
    IdentityInfo owner = call.getOwner();
    if (owner != null && OWNER_TYPE_SPACEEVENT.equals(owner.getType())) {
      return canHostEventCall(owner.getId(), userId, eventId, call.getId());
    }
    return true;
  }

  /**
   * Tells whether a user may create or change the web conference of the event hosted by an identity.
   *
   * @param hostIdentityId the id of the identity hosting the event
   * @param userName the user name, may be <code>null</code>
   * @param eventId the id of the agenda event the change comes from, <code>null</code> when it comes from none; an id
   *          that is <code>0</code> (a date of a series not saved on its own) or not a number is not looked up
   * @return <code>true</code> if the host exists and the user may create or change the event's web conference
   */
  private boolean canHostEventCall(String hostIdentityId, String userName, String eventId) {
    return canHostEventCall(hostIdentityId, userName, eventId, null);
  }

  /**
   * Tells whether a user may change the web conference of an event hosted by an identity, as
   * {@link #canHostEventCall(String, String, String)} does, for an existing call: the event the change comes from
   * gives its right only when one of its web conferences links to that call.
   *
   * @param hostIdentityId the id of the identity hosting the event
   * @param userName the user name, may be <code>null</code>
   * @param eventId the id of the agenda event the change comes from, <code>null</code> when it comes from none
   * @param callId the id of the call changed, <code>null</code> for a call no web conference of the event links to
   *          yet: a call the event creates, or an existing call given to the event's host
   * @return <code>true</code> if the host exists and the user may change the event's web conference
   */
  private boolean canHostEventCall(String hostIdentityId, String userName, String eventId, String callId) {
    if (userName == null) {
      return false;
    }
    Identity host = socialIdentityManager.getIdentity(hostIdentityId);
    if (host == null) {
      return false;
    }
    // whoever may edit the event, or create events in the host's calendar: an event deleted meanwhile, or moved to
    // another calendar by its save, still leaves the calendar rule
    if (eventId != null && eventId.matches("[1-9]\\d{0,17}")
        && canEditEventHoldingCall(host, Long.parseLong(eventId), userName, callId)) {
      return true;
    }
    return canHostEventCall(host, userName);
  }

  /**
   * Tells whether the calendar add-on lets a user edit an event of a calendar of the host, a user or a space: the
   * creator of the event and the attendees it lets update it may, as well as whoever may edit its calendar. For an
   * existing call, the add-on must also give the event a web conference linking to that call.
   */
  private boolean canEditEventHoldingCall(Identity host, long eventId, String userName, String callId) {
    if (host.getId() == null) {
      return false;
    }
    Identity user = socialIdentityManager.getOrCreateUserIdentity(userName);
    if (user == null || user.getId() == null) {
      return false;
    }
    long hostId = Long.parseLong(host.getId());
    long userId = Long.parseLong(user.getId());
    EventCalendarRights rights = eventCalendarRights();
    return canUpdateEvent(rights, eventId, hostId, userId) && (callId == null || eventHoldsCall(rights, eventId, callId));
  }

  private boolean canUpdateEvent(EventCalendarRights rights, long eventId, long hostId, long userId) {
    try {
      return rights.canUpdateEvent(eventId, hostId, userId);
    } catch (RuntimeException e) {
      LOG.warn("Cannot read whether identity {} may edit event {}, read as not", userId, eventId, e);
      return false;
    }
  }

  /**
   * Checks if the user hosts the event: a member of the host space, or, for a
   * personal event, its host user or a colleague the host shared a calendar
   * with for editing.
   */
  private boolean isEventHost(Identity host, String userName) {
    if (host.isSpace()) {
      Space space = spaceService.getSpaceByPrettyName(host.getRemoteId());
      return space != null && spaceService.isMember(space, userName);
    }
    return userName.equals(host.getRemoteId()) || canCreateEventsOf(host, userName);
  }

  /**
   * Gets the JWT secret key: the configured one when it is usable, otherwise the
   * one generated and stored for this installation, which is prepared once the
   * service is started. Waits 2 seconds at most.
   *
   * @return the secret key, or <code>null</code> when it is not available:
   *         nothing is to be signed or verified then
   */
  public String getSecretKey() {
    InstallationSecret secret = this.secretKey;
    String key = secret == null ? null : secret.get(SECRET_KEY_WAIT_SECONDS, TimeUnit.SECONDS);
    if (key == null && secretKeyMissingLogged.compareAndSet(false, true)) {
      LOG.warn("The secret key of the call sessions is not available yet");
    }
    return key;
  }

  /**
   * @return the secret key of {@link #getSecretKey()} when it is available,
   *         <code>null</code> otherwise: never waits
   */
  public String getSecretKeyIfReady() {
    InstallationSecret secret = this.secretKey;
    return secret == null ? null : secret.get();
  }

  private void prepareSecretKey() {
    this.secretKey = installationSecretService.prepare(SECRET_KEY_NAME, configuredSecretKey, SECRET_KEY_REFUSED_SHA256);
  }

  /**
   * Space info.
   *
   * @param spacePrettyName the space pretty name
   * @param callId the call id
   * @return the space info
   * @throws IdentityStateException if error reading space member in Organization Service
   */
  protected SpaceInfo spaceInfo(String spacePrettyName, String callId) throws IdentityStateException {
    return spaceInfo(spacePrettyName, callId, true);
  }

  /**
   * Space info, with or without the space members.
   *
   * @param spacePrettyName the space pretty name
   * @param callId the call id
   * @param withMembers <code>false</code> for a space which holds no member, none being read
   * @return the space info, or <code>null</code> if the space is not found
   * @throws IdentityStateException if error reading space member in Organization Service
   */
  private SpaceInfo spaceInfo(String spacePrettyName, String callId, boolean withMembers) throws IdentityStateException {
    Space socialSpace = spaceService.getSpaceByPrettyName(spacePrettyName);
    if (socialSpace != null) {
      SpaceInfo space = new SpaceInfo(socialSpace);
      if (withMembers) {
        for (String sm : socialSpace.getMembers()) {
          UserInfo user = userInfo(sm);
          if (user != null) {
            space.addMember(user);
          } else {
            LOG.debug("Skipped not found space member " + sm + " of " + spacePrettyName);
            // for space we have members from inside, thus if it is not found, we ignore him assuming space
            // should be consistent
          }
        }
      }
      space.setProfileLink(socialSpace.getUrl());
      space.setAvatarLink(socialSpace.getAvatarUrl());
      space.setCallId(callId);
      return space;
    }
    return null;
  }
  
  /**
   * Space event info.
   *
   * @param spaceIdentityId the space identity id
   * @param callId the call id
   * @param participants the participants user names
   * @param spaces an array of space pretty names
   * @return the space info
   * @throws IdentityStateException the identity state exception
   */
  protected SpaceEventInfo spaceEventInfo(String spaceIdentityId, String callId, String[] participants, String[] spaces) throws IdentityStateException {
    Identity spaceIdentity = socialIdentityManager.getIdentity(spaceIdentityId);
    if (spaceIdentity == null) {
      return null;
    }

    SpaceEventInfo spaceEvent = new SpaceEventInfo(spaceIdentity);
    
    // Merge the host space, given spaces and participants. A user hosts a
    // personal event: its name is not a space's.
    Set<String> allSpaces = new LinkedHashSet<>();
    String spacePrettyName = spaceIdentity.getRemoteId();
    if (spaceIdentity.isSpace()) {
      allSpaces.add(spacePrettyName);
    }
    allSpaces.addAll(Arrays.asList(spaces));
    // 1) host space & 2) invited spaces
    for (String s : allSpaces) {
      Space socialSpace = spaceService.getSpaceByPrettyName(s);
      if (socialSpace != null) {
        for (String sm : socialSpace.getMembers()) {
          UserInfo user = userInfo(sm);
          if (user != null) {
            spaceEvent.addMember(user);
          } else {
            LOG.debug("Skipped not found space member as participant " + sm + " for space event in " + spacePrettyName);
          }
        }
      } else {
        LOG.debug("Skipped not found space " + s + " for event in " + spacePrettyName);
      }
    }
    // 3) explicit parties go last to remain in the members with isDirect flag
    for (String p : participants) {
      UserInfo user = userInfo(p);
      if (user != null) {
        spaceEvent.addMember(user);
      } else {
        LOG.debug("Skipped not found participant " + p + " for space event in " + spacePrettyName);
      }
    }
    spaceEvent.setCallId(callId);
    return spaceEvent;
  }

  /**
   * Gets the room info.
   *
   * @param id the id
   * @param title the title
   * @param members the room members
   * @return the room info
   * @throws IdentityStateException if error reading room member in Organization Service
   * @throws StorageException if error reading saved group call ID associated with a room
   */
  public RoomInfo getRoomInfo(String id, String title, String[] members) throws IdentityStateException, StorageException {
    return roomInfo(id, title, members, findChatRoomCallId(id));
  }

  /**
   * Room info.
   *
   * @param id the id
   * @param title the title
   * @param members the members
   * @param callId the call id
   * @return the room info
   * @throws IdentityStateException if user cannot be read
   */
  protected RoomInfo roomInfo(String id, String title, String[] members, String callId) throws IdentityStateException {
    RoomInfo room = new RoomInfo(id, title);
    for (String userName : members) {
      UserInfo user = userInfo(userName);
      if (user != null) {
        room.addMember(user);
      } else {
        if (LOG.isDebugEnabled()) {
          LOG.debug("External room member " + userName + " for '" + title + "'");
        }
        // for chat room we have members from outside, if not eXo user - add it as external participant
        room.addMember(new ParticipantInfo(userName));
      }
    }
    room.setProfileLink(IdentityInfo.EMPTY);
    room.setAvatarLink(ROOM_DEFAULT_AVATAR_URL);
    room.setCallId(callId);
    return room;
  };

  /**
   * Adds the call to list of active and fires STARTED event.
   *
   * @param id the id of the call
   * @param ownerId the owner id of the call
   * @param ownerType the owner type
   * @param title the title of the call
   * @param providerType the provider type
   * @param partIds the participants IDs
   * @return the call info object of type {@link CallInfo}
   * @throws CallArgumentException if call argument has wrong value (failed validation)
   * @throws StorageException if error reading, adding or updating call information in persistent storage
   * @throws IdentityStateException if error reading room member in Organization Service
   * @throws CallConflictException if such call already exists and has active state (started and/or running)
   * @throws CallSettingsException if call entry has wrong settings (it's for Chat room call, the title -
   *           too long or has bad value)
   */
  public CallInfo addCall(String id,
                          String ownerId,
                          String ownerType,
                          String title,
                          String providerType,
                          Collection<String> partIds) throws CallArgumentException,
                                                    StorageException,
                                                    IdentityStateException,
                                                    CallConflictException,
                                                    CallSettingsException {
    return this.createCall(id, ownerId, ownerType, title, providerType, partIds, null, true, null, null);
  }
  
  /**
   * Create the call and add it to list of the existing in storage, optionally start the call and notify its participants.
   *
   * @param id the id of the call
   * @param ownerId the owner id of the call
   * @param ownerType the owner type
   * @param title the title of the call
   * @param providerType the provider type
   * @param partIds the original participants collection
   * @param spaces the original spaces (pretty names collection) with members allowed for participating the call
   * @param start the start flag, if <code>true</code> then the call will be started (listeners will be notified)
   * @return the call info object of type {@link CallInfo}
   * @throws CallArgumentException if call argument has wrong value (failed validation), or a one-to-one call is
   *           created by a user other than its owner or who is not among its participants, or the call of a space is
   *           created by a user who is not in that space, or the call of an event by a user who may not change its web
   *           conference
   * @throws StorageException if error reading, adding or updating call information in persistent storage
   * @throws IdentityStateException if error reading room member in Organization Service
   * @throws CallConflictException if such call already exists and has active state (started and/or running)
   * @throws CallSettingsException if call entry has wrong settings (it's for Chat room call, the title -
   *           too long or has bad value)
   */
  public CallInfo createCall(String id,
                             String ownerId,
                             String ownerType,
                             String title,
                             String providerType,
                             Collection<String> partIds,
                             Collection<String> spaces,
                             boolean start,
                             Date startDate,
                             Date endDate) throws CallArgumentException,
                                           StorageException,
                                           IdentityStateException,
                                           CallConflictException,
                                           CallSettingsException {
    return createCall(id, ownerId, ownerType, title, providerType, partIds, spaces, start, startDate, endDate, null);
  }

  /**
   * Creates the call as {@link #createCall(String, String, String, String, String, Collection, Collection, boolean, Date, Date)}
   * does, for a call created from an event of the agenda: the call of an event is then created by whoever the agenda
   * lets edit that event.
   *
   * @param id the id
   * @param ownerId the owner id
   * @param ownerType the owner type
   * @param title the title
   * @param providerType the provider type
   * @param partIds the participants
   * @param spaces the spaces
   * @param start the start flag
   * @param startDate the start date
   * @param endDate the end date
   * @param eventId the id of the agenda event the call is created for, <code>null</code> when it is for none
   * @return the call info
   * @throws CallArgumentException as the method above
   * @throws StorageException as the method above
   * @throws IdentityStateException as the method above
   * @throws CallConflictException as the method above
   * @throws CallSettingsException as the method above
   */
  public CallInfo createCall(String id,
                             String ownerId,
                             String ownerType,
                             String title,
                             String providerType,
                             Collection<String> partIds,
                             Collection<String> spaces,
                             boolean start,
                             Date startDate,
                             Date endDate,
                             String eventId) throws CallArgumentException,
                                           StorageException,
                                           IdentityStateException,
                                           CallConflictException,
                                           CallSettingsException {
    final long opStart = System.currentTimeMillis();
    final String currentUserId = currentUserId();

    if (isValidId(id)) {
      if (isValidId(ownerId)) {
        if (isNotNullArg(ownerType)) {
          if (isNotNullArg(providerType)) {
            if (isValidText(title)) {

              final boolean isUser = OWNER_TYPE_USER.equals(ownerType);
              final boolean isSpace = OWNER_TYPE_SPACE.equals(ownerType);
              final boolean isSpaceEvent = OWNER_TYPE_SPACEEVENT.equals(ownerType);
              final boolean isRoom = OWNER_TYPE_CHATROOM.equals(ownerType);
              final boolean isGroup = isSpace || isRoom || isSpaceEvent;

              // A one-to-one call is created only by its owner, who is one of its participants
              if (isUser) {
                if (!ownerId.equals(currentUserId)) {
                  throw new CallArgumentException("Not allowed to create a call for this user");
                }
                if (partIds == null || !partIds.contains(currentUserId)) {
                  throw new CallArgumentException("Not allowed to create a call the user is not on");
                }
              }
              // A space's call is created only by someone in the space, as every other action on it requires
              if (isSpace && !isInSpace(ownerId, currentUserId)) {
                throw new CallArgumentException("Not allowed to create a call for this space");
              }
              // An event's call is created only by whoever may change the event's web conference
              if (isSpaceEvent && !canHostEventCall(ownerId, currentUserId, eventId)) {
                throw new CallArgumentException("Not allowed to create a call for this event");
              }

              // A call started now needs its provider: refused before anything is stored or announced
              if (start && getProvider(providerType) == null) {
                throw new CallArgumentException("The provider of this call is not available");
              }

              // TODO find a way to create a call in a single transaction (everything including
              // cleanup/deletion of an outdated). As for this moment, it fails to create a new call if some
              // call ID was deleted prior. See comment for clearing storage session below in this method.

              // Check if group doesn't have a call with another ID assigned
              // But space events can have many calls
              if (isGroup && !isSpaceEvent) {
                // it's group call
                String prevId = findGroupCallId(ownerId);
                if (prevId != null && !prevId.equals(id)) {
                  // Only someone on the existing call replaces it
                  if (!canReplaceCall(prevId, currentUserId, false)) {
                    throw new CallConflictException("Call already created");
                  }
                  // XXX For a case when some client failed to delete an existing (but outdated etc.) call but
                  // already starting a new one.
                  // It's SfB usecase when browser client failed to delete outdated call (browser/plugin
                  // crashed in IE11) and then starts a new one.
                  deleteCall(prevId);
                  LOG.warn("Deleted outdated group call: " + prevId);
                }
              }

              // Ensure we can create this call: an existing record of this ID is replaced only by someone on it
              if (!canReplaceCall(id, currentUserId, true)) {
                throw new CallConflictException("Call already created");
              }
              invalidateCall(id, isGroup);

              IdentityInfo owner;
              if (start && isGroup) {
                // If call will start, we need the owner with resolved members (see below)
                GroupInfo group;
                if (isRoom) {
                  owner = group = roomInfo(ownerId, title, partIds.toArray(new String[partIds.size()]), id);
                } else if (isSpaceEvent) {
                  owner = group = spaceEventInfo(ownerId, id, partIds.toArray(new String[partIds.size()]), spaces.toArray(new String[spaces.size()]));
                } else if (isSpace) {
                  owner = group = spaceInfo(ownerId, id);
                } else {
                  throw new CallArgumentException("Unexpected call owner type: " + ownerType + " for " + ownerId);
                }
                if (owner == null) {
                  throw new CallArgumentException("Cannot find call's owner event space with identity id '%s'".formatted(ownerId));
                }

                // Group call starts with all parties LEAVED status, but the alerted ones INVITED
                boolean alerted = !isSpaceEvent;
                for (UserInfo m : group.getMembers().values()) {
                  m.setState(alerted && !currentUserId.equals(m.getId()) ? UserState.INVITED : UserState.LEAVED);
                }
              } else {
                // for just creating call, we use as it was - owner with empty members
                owner = createOwner(ownerId, ownerType, title, isUser, isSpace, isSpaceEvent, isRoom);
              }
              
              // Saving the call
              CallInfo call = new CallInfo(id,
                                           title,
                                           owner,
                                           providerType);
              // Track call's origins, but not participants
              call.addOrigins(createOrigins(providerType, partIds, spaces));
              
              call.setStartDate(startDate);
              call.setEndDate(endDate);

              if (start) {
                // Mark the call as started in DB 
                call.setState(CallState.STARTED);
                call.setLastDate(Calendar.getInstance().getTime());
                if (isAlertedCall(call)) {
                  call.setCallerId(currentUserId);
                }
                // XXX For starting 1-1 call add its participants from the beginning as it will not have such logic as
                // group calls have in syncMembersAndParticipants()
                if (isUser) {
                  call.addParticipants(createParticipants(providerType, partIds));
                  // The called peer is alerted of the call
                  call.getParticipants()
                      .stream()
                      .filter(part -> UserInfo.TYPE_NAME.equals(part.getType()) && !currentUserId.equals(part.getId()))
                      .forEach(part -> part.setState(UserState.INVITED));
                }
              } else {
                // XXX we need set date for non started call as it's required by the DB schema
                call.setLastDate(Calendar.getInstance().getTime());
              }

              // Create the call in storage, handle conflicts if required
              createCall(call);
              
              if (start) {
                // Notify *actual* participants (about started call)
                if (isGroup) {
                  // When call starts we need the following (should be similar to startCall()): 
                  // 1) resolve origins (owner's members of space/room) to actual participants (this should be done in createCall())
                  // 2) send them notifications if applicable (not for event calls)
                  // fire group's user listener for incoming, except of the caller
                  for (UserInfo part : call.getParticipants()) {
                    if (UserInfo.TYPE_NAME.equals(part.getType())) {
                      if (!currentUserId.equals(part.getId())) {
                        fireUserCallStateChanged(part.getId(), id, providerType, CallState.STARTED, ownerId, ownerType);
                      }
                    }
                  }
                } else if (isUser) {
                  // It's P2P call
                  notifyUserCallStateChanged(call, currentUserId, CallState.STARTED);
                }
                if (isAlertedCall(call)) {
                  scheduleMissedCall(id, currentUserId, call.getLastDate());
                }
              }

              broacastCallEvent(EVENT_CALL_CREATED, call, currentUserId, null);

              // Log metrics - call created
              // service=notifications operation=send-push-notification
              // parameters="user:thomas,token:xxxxxxxxxxxDLu-,type:android,pluginId:RelationshipReceivedRequestPlugin" status=ok
              // duration_ms=298
              LOG.info(metricMessage(currentUserId,
                                     call,
                                     OPERATION_CALL_ADDED,
                                     STATUS_OK,
                                     System.currentTimeMillis() - opStart,
                                     null,
                                     null));
              return call;
            } else {
              throw new CallArgumentException("Wrong call title");
            }
          } else {
            throw new CallArgumentException("Wrong provider");
          }
        } else {
          throw new CallArgumentException("Wrong owner type");
        }
      } else {
        throw new CallArgumentException("Wrong owner ID value");
      }
    } else {
      throw new CallArgumentException("Wrong call ID value");
    }
  }

  /**
   * Updates the existing call information and original settings (initial participants and spaces). 
   * Note: this method will not update the call actual participants states (who is running the call right now or leaved it),
   * see {@link #updateParticipants(String, List)} method for such work.
   *
   * @param callId the call id
   * @param ownerId the owner id
   * @param newOwnerType the owner type
   * @param newTitle the title
   * @param newProviderType the provider type
   * @param partIds the participants
   * @param spaces the spaces
   * @param startDate the start date
   * @param endDate the end date
   * @return the call info
   * @throws InvalidCallException the invalid call exception
   * @throws CallArgumentException the call argument exception, or the call is a one-to-one call, which is not
   *           updated, or the call is given to a space the user is not in or to an event whose web conference the
   *           user may not change
   * @throws CallSettingsException the call settings exception
   * @throws StorageException the storage exception
   * @throws CallNotFoundException the call not found exception
   * @throws IdentityStateException the identity state exception
   * @see #updateParticipants(String, List)
   */
  public CallInfo updateCall(String callId,
                             String ownerId,
                             String newOwnerType,
                             String newTitle,
                             String newProviderType,
                             List<String> partIds,
                             List<String> spaces,
                             Date startDate,
                             Date endDate) throws InvalidCallException,
                                             CallArgumentException,
                                             CallSettingsException,
                                             StorageException,
                                             CallNotFoundException,
                                             IdentityStateException,
                                             ParticipantNotFoundException {
    return updateCall(callId, ownerId, newOwnerType, newTitle, newProviderType, partIds, spaces, startDate, endDate, null);
  }

  /**
   * Updates the call as {@link #updateCall(String, String, String, String, String, List, List, Date, Date)} does, for
   * an update coming from an event of the agenda: the call is then given to an event by whoever may create its web
   * conference, and also by whoever the agenda lets edit that event.
   *
   * @param callId the call id
   * @param ownerId the owner id
   * @param newOwnerType the owner type
   * @param newTitle the title
   * @param newProviderType the provider type
   * @param partIds the participants
   * @param spaces the spaces
   * @param startDate the start date
   * @param endDate the end date
   * @param eventId the id of the agenda event the update comes from, <code>null</code> when it comes from none
   * @return the call info
   * @throws InvalidCallException as the method above
   * @throws CallArgumentException as the method above
   * @throws CallSettingsException as the method above
   * @throws StorageException as the method above
   * @throws CallNotFoundException as the method above
   * @throws IdentityStateException as the method above
   */
  public CallInfo updateCall(String callId,
                             String ownerId,
                             String newOwnerType,
                             String newTitle,
                             String newProviderType,
                             List<String> partIds,
                             List<String> spaces,
                             Date startDate,
                             Date endDate,
                             String eventId) throws InvalidCallException,
                                             CallArgumentException,
                                             CallSettingsException,
                                             StorageException,
                                             CallNotFoundException,
                                             IdentityStateException,
                                             ParticipantNotFoundException {
    if (isValidId(callId)) {
      CallInfo currentCall = getCall(callId);
      if (currentCall != null) {
        // A one-to-one call keeps the owner and the participants it was created with
        if (OWNER_TYPE_USER.equals(currentCall.getOwner().getType())) {
          throw new CallArgumentException("Not allowed to update a one-to-one call");
        }
        final String ownerType;
        if (isNotNullArg(newOwnerType)) {
          ownerType = newOwnerType;
        } else {
          ownerType = currentCall.getOwner().getType();
        }
        final boolean isUser = OWNER_TYPE_USER.equals(ownerType);
        final boolean isSpace = OWNER_TYPE_SPACE.equals(ownerType);
        final boolean isSpaceEvent = OWNER_TYPE_SPACEEVENT.equals(ownerType);
        final boolean isRoom = OWNER_TYPE_CHATROOM.equals(ownerType);
  
        final String title;
        if (isValidText(newTitle)) {
          title = newTitle;
        } else {
          title = currentCall.getTitle();
        }
  
        // An update gives the call another owner of the same kind, and only for whom the creation of that owner's call
        // is allowed: never another chat room's call
        if (isValidId(ownerId)
            && (!ownerId.equals(currentCall.getOwner().getId()) || !ownerType.equals(currentCall.getOwner().getType()))) {
          String currentUserId = currentUserId();
          if (!ownerType.equals(currentCall.getOwner().getType())) {
            throw new CallArgumentException("Not allowed to change the kind of the call owner");
          }
          if (isRoom) {
            throw new CallArgumentException("Not allowed to give the call to another chat room");
          }
          if (isSpace && !isInSpace(ownerId, currentUserId)) {
            throw new CallArgumentException("Not allowed to give the call to this space");
          }
          if (isSpaceEvent && !canHostEventCall(ownerId, currentUserId, eventId)) {
            throw new CallArgumentException("Not allowed to give the call to this event");
          }
        }

        // Collecting the call data
        final IdentityInfo owner;
        if (isValidId(ownerId)) {
          owner = createOwner(ownerId, ownerType, title, isUser, isSpace, isSpaceEvent, isRoom);
        } else {
          owner = currentCall.getOwner();
        }
  
        final String providerType;
        if (isNotNullArg(newProviderType)) {
          providerType = newProviderType;
        } else {
          providerType = currentCall.getProviderType();
        }
  
        // Updated call instance
        // TODO why not reuse existing call object and update only actually passed to this method?
        CallInfo call = new CallInfo(callId, title, owner, providerType);
        call.setLastDate(currentCall.getLastDate());
        call.setCallerId(currentCall.getCallerId());
        
        // We update origins not actual participants (they will be resolved on demand, e.g. in getCall())
        call.addOrigins(createOrigins(providerType, partIds, spaces));
        // We don't update actual participants here, see updateParticipants() method for such work.
        //call.addParticipants(currentCall.getParticipants()); 

        final Date newStartDate;
        if (startDate != null) {
          newStartDate = startDate;
        } else {
          newStartDate = currentCall.getStartDate();
        }
        call.setStartDate(newStartDate);

        final Date newEndDate;
        if (endDate != null) {
          newEndDate = endDate;
        } else {
          newEndDate = currentCall.getEndDate();
        }
        call.setEndDate(newEndDate);

        updateCallAndOrigins(call);
        return call;
      } else {
        throw new CallNotFoundException("Call not found " + callId);
      }
    } else {
      throw new CallArgumentException("Wrong call ID value");
    }
  }

  /**
   * Make call's direct participants from its IDs.
   *
   * @param providerType the provider type
   * @param partIds the participants IDs
   * @return the participants
   * @throws IdentityStateException the identity state exception
   * @throws CallArgumentException the call argument exception
   */
  protected Set<UserInfo> createParticipants(String providerType, Collection<String> partIds) throws IdentityStateException,
                                                                                                CallArgumentException {
    Set<UserInfo> participants = new LinkedHashSet<>();
    for (String pid : partIds) {
      if (isValidId(pid)) {
        UserInfo part = userInfo(pid);
        if (part != null) {
            // it's eXo user
          participants.add(part);
        } else {
          // external participant
          participants.add(part = new ParticipantInfo(providerType, pid));
        }
        // We start the call with all parts leaved, later call pages will update it to JOINED
        part.setState(UserState.LEAVED);
      } else {
        LOG.error("Cannot add call participant with too long ID: " + pid);
        throw new CallArgumentException("Wrong participant ID (" + pid + ")");
      }
    }
    return participants;
  }
  
  /**
   * Creates the origins.
   *
   * @param providerType the provider type
   * @param partIds the part ids
   * @param spacePrettyNames the spaces names
   * @return the sets of origins built from participants and spaces
   * @throws IdentityStateException the identity state exception
   * @throws CallArgumentException the call argument exception
   */
  protected Set<OriginInfo> createOrigins(String providerType, Collection<String> partIds, Collection<String> spacePrettyNames)
                                                                                                                          throws IdentityStateException,
                                                                                                                          CallArgumentException {
    Set<OriginInfo> origins = new LinkedHashSet<>();
    if (partIds != null) {
      for (String pid : partIds) {
        if (isValidId(pid)) {
          UserInfo userInfo = userInfo(pid);
          if (userInfo != null) {
            origins.add(new OriginInfo(pid, OWNER_TYPE_USER));
          } else {
            // if participant user not found, should we treat it as an external user in Chat?
            LOG.error("Cannot find call origin participant user: " + pid);
            throw new CallArgumentException("Wrong participant name (" + pid + ")");
          }
        } else {
          LOG.error("Cannot add call origin participant with too long name: " + pid);
          throw new CallArgumentException("Wrong participant name (" + pid + ")");
        }
      }
    }
    if (spacePrettyNames != null) {
      for (String gid : spacePrettyNames) {
        if (isValidId(gid)) {
          Space space = spaceService.getSpaceByPrettyName(gid);
          if (space != null) {
            origins.add(new OriginInfo(gid, OWNER_TYPE_SPACE));
          } else {
            LOG.error("Cannot find call origin space: " + gid);
            throw new CallArgumentException("Wrong space name (" + gid + ")");
          }
        } else {
          LOG.error("Cannot add call origin space with too long name: " + gid);
          throw new CallArgumentException("Wrong space name (" + gid + ")");
        }
      }
    }
    return origins;
  }

  /**
   * Creates call owner.
   *
   * @param ownerId the owner id
   * @param ownerType the owner type
   * @param title the title
   * @param isUser the is user
   * @param isSpace the is space
   * @param isSpaceEvent the is space event
   * @param isRoom the is room
   * @return the call owner
   * @throws CallArgumentException the call argument exception
   * @throws IdentityStateException the identity state exception
   */
  protected IdentityInfo createOwner(String ownerId,
                                     String ownerType,
                                     String title,
                                     boolean isUser,
                                     boolean isSpace,
                                     boolean isSpaceEvent,
                                     boolean isRoom) throws CallArgumentException, IdentityStateException {
    final IdentityInfo owner;
    if (isUser) {
      UserInfo userInfo = userInfo(ownerId);
      if (userInfo != null) {
        owner = userInfo;
        owner.setProfileLink(userInfo.getProfileLink());
        String avatar = userInfo.getAvatarLink();
        avatar = avatar != null ? avatar : LinkProvider.PROFILE_DEFAULT_AVATAR_URL;
        owner.setAvatarLink(avatar);
      } else {
        // if owner user not found, should we treat it as an external user in Chat, thus assume it is a chat room?
        LOG.error("Cannot find call's owner user: " + ownerId);
        //owner = new RoomInfo(ownerId, title);
        //owner.setAvatarLink(LinkProvider.PROFILE_DEFAULT_AVATAR_URL);
        // or for space/room as below
        //owner.setAvatarLink(LinkProvider.SPACE_DEFAULT_AVATAR_URL);
        throw new CallArgumentException("Wrong call owner (" + ownerId + ")");
      }
    } else if (isSpace) {
      Space space = spaceService.getSpaceByPrettyName(ownerId);
      if (space != null) {
        owner = new SpaceInfo(space);
        owner.setProfileLink(space.getUrl());
        String avatar = space.getAvatarUrl();
        avatar = avatar != null ? avatar : LinkProvider.SPACE_DEFAULT_AVATAR_URL;
        owner.setAvatarLink(avatar);
      } else {
        LOG.error("Cannot find call's owner space: " + ownerId);
        throw new CallArgumentException("Wrong call owner (" + ownerId + ")");
      }
    } else if (isSpaceEvent) {
      Identity spaceIdentity = socialIdentityManager.getIdentity(ownerId);
      if (spaceIdentity != null) {
        owner = new SpaceEventInfo(spaceIdentity);
      } else {
        LOG.error("Cannot find call's owner event space: " + ownerId);
        throw new CallArgumentException("Wrong call owner (" + ownerId + ")");
      }
    } else if (isRoom) {
      owner = new RoomInfo(ownerId, title);
      owner.setAvatarLink(LinkProvider.SPACE_DEFAULT_AVATAR_URL);
    } else {
      throw new CallArgumentException("Wrong call owner type: " + ownerType);
    }
    return owner;
  }

  /**
   * Gets an active call info.
   *
   * @param id the id
   * @return the call info or <code>null</code> if call not found
   * @throws InvalidCallException if call in erroneous state, see cause exception for details
   */
  public CallInfo getCall(String id) throws InvalidCallException {
    try {
      return findCallById(id, true);
    } catch (CallSettingsException | CallOwnerException | StorageException | IdentityStateException e) {
      throw new InvalidCallException("Error getting call: " + id, e);
    }
  }

  /**
   * initialize all saved started calls state.
   */
  public void initializeStartedCallsState() {
    try {
      List<CallEntity> savedCalls = callStorage.findGroupCallsByState(CallState.STARTED);
      savedCalls.stream().forEach(callEntity -> leaveParticipants(callEntity.getId()));
      int calls = callStorage.updateStartedCallState(CallState.STOPPED);
      LOG.info("{} Calls state were updated to {} ", calls, CallState.STOPPED);
    } catch (Exception e) {
      LOG.error("Error while getting saved started calls");
    }
  }

  /**
   * Ends, in a cluster, what a previous run left of the calls last started before this server started. A call to
   * whose channel no client is subscribed, on this server or on another, is stopped, the participants of a group one
   * set leaved, as {@link #initializeStartedCallsState()} does. In a group call a client is subscribed to, each joined
   * participant keeps only their clients subscribed to it, and the ones left with none are set leaved. A group call in
   * which no participant then stays joined is ended as one no client is subscribed to; one whose participants cannot be
   * read or updated is kept. No user listener is notified. A call started since is not changed. A client that
   * subscribes or joins after the clients were read and before the statements run is not seen: the call can be
   * stopped, or the participant set leaved, although they are in it. A call started again meanwhile is not stopped,
   * but when a client was subscribed to it before, a participant who joined it, or was invited to it, since can be set
   * leaved. It runs in a request of the portal container.
   *
   * @param heldClients the clients subscribed to calls, by call id then user id
   */
  public void endCallsLeftStarted(Map<String, Map<String, Set<String>>> heldClients) {
    RequestLifeCycle.begin(PortalContainer.getInstance());
    try {
      // A storage keeping whole seconds may read a call's start a second later or earlier than it was
      Date latestStart = new Date(serverStart.getTime() - LAST_DATE_PRECISION);
      Set<String> keptCallIds = new HashSet<>(heldClients.keySet());
      for (CallEntity call : callStorage.findGroupCallsByState(CallState.STARTED)) {
        if (call.getLastDate() == null || call.getLastDate().before(latestStart)) {
          Map<String, Set<String>> clients = heldClients.get(call.getId());
          if (clients == null || !keepSubscribedClients(call.getId(), clients)) {
            leaveParticipants(call.getId(), latestStart);
            keptCallIds.remove(call.getId());
          }
        }
      }
      int calls = callStorage.updateStartedCallState(CallState.STOPPED, latestStart, keptCallIds);
      LOG.info("{} Calls state were updated to {} ", calls, CallState.STOPPED);
    } catch (Exception e) {
      LOG.warn("Error ending the calls left started", e);
    } finally {
      RequestLifeCycle.end();
    }
  }

  /**
   * Keeps, for each joined participant of a call, only the clients subscribed to its channel, and sets those left
   * with none leaved.
   *
   * @param callId the call id
   * @param clients the clients subscribed to the channel of the call, by user id
   * @return <code>false</code> when no participant stays joined, <code>true</code> when one does or when the
   *         participants cannot be read or updated
   */
  private boolean keepSubscribedClients(String callId, Map<String, Set<String>> clients) {
    try {
      boolean stillJoined = false;
      for (ParticipantEntity part : participantsStorage.findCallParts(callId)) {
        if (UserState.JOINED.equals(part.getState())) {
          Set<String> subscribed = clients.getOrDefault(part.getId(), Collections.emptySet());
          String kept = UserInfo.retainClientIds(part.getClientId(), subscribed);
          if (kept == null) {
            part.setState(UserState.LEAVED);
          }
          if (kept == null || !kept.equals(part.getClientId())) {
            part.setClientId(kept);
            participantsStorage.update(part);
          }
          stillJoined |= kept != null;
        }
      }
      return stillJoined;
    } catch (Exception e) {
      LOG.error(PARTICIPANTS_STATE_ERROR, e);
      return true;
    }
  }

  /**
   * Sets the participants of a call leaved.
   *
   * @param callId the call id
   */
  private void leaveParticipants(String callId) {
    try {
      int parts = participantsStorage.updateParticipantStateByCallId(UserState.LEAVED, callId);
      LOG.info("State of {} participants of call {} were updated to {} ", parts, callId, UserState.LEAVED);
    } catch (Exception e) {
      LOG.error(PARTICIPANTS_STATE_ERROR, e);
    }
  }

  /**
   * Sets the participants of a call leaved, only while the call is still started and was last started before a date,
   * or has no start date.
   *
   * @param callId the call id
   * @param latestStart the participants of a call last started at this date or later are not changed
   */
  private void leaveParticipants(String callId, Date latestStart) {
    try {
      int parts = participantsStorage.updateParticipantStateByCallId(UserState.LEAVED, callId, latestStart);
      LOG.info("State of {} participants of call {} were updated to {} ", parts, callId, UserState.LEAVED);
    } catch (Exception e) {
      LOG.error(PARTICIPANTS_STATE_ERROR, e);
    }
  }

  /**
   * Removes the call info from active and fires STOPPED event. The stop is attributed to the current user, or to
   * the caller of the call when it runs with no user (see {@link #stoppingUserId(CallInfo)}).
   *
   * @param callId the call id
   * @param remove the remove
   * @return the call info object of type {@link CallInfo}
   * @throws CallNotFoundException if call not found
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   */
  public CallInfo stopCall(String callId, boolean remove) throws CallNotFoundException, InvalidCallException {
    final long opStart = System.currentTimeMillis();
    CallInfo call = getCall(callId);
    if (call != null) {
      String userId = stoppingUserId(call);
      try {
        stopCall(call, userId, remove);
        broacastCallEvent(EVENT_CALL_STOPPED, call, userId, null);

        if (remove) {
          // Log metrics - call deleted
          LOG.info(metricMessage(userId, call, OPERATION_CALL_DELETED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
        } else {
          // Log metrics - call stopped
          LOG.info(metricMessage(userId, call, OPERATION_CALL_STOPPED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
        }
        return call;
      } catch (StorageException e) {
        throw new InvalidCallException("Error stopping call: " + callId, e);
      }
    } else {
      throw new CallNotFoundException("Call not found: " + callId);
    }
  }

  /**
   * Returns the user a stop is attributed to, in the call stopped event and its metrics: the current user, or,
   * when the stop runs with no user or as the anonymous one, as when a provider's server reports that its
   * meeting ended, the caller of the call.
   *
   * @param call the call to stop
   * @return the user id, <code>null</code> or {@link IdentityConstants#ANONIM} when there is neither a current
   *         user nor a caller
   */
  protected String stoppingUserId(CallInfo call) {
    String userId = currentUserId();
    if ((userId == null || IdentityConstants.ANONIM.equals(userId)) && call.getCallerId() != null) {
      return call.getCallerId();
    }
    return userId;
  }

  /**
   * Stop call.
   *
   * @param call the call
   * @param userId the user id
   * @param remove the remove
   * @throws StorageException if persistence exception happen
   */
  protected void stopCall(CallInfo call, String userId, boolean remove) throws StorageException {
    List<String> invitedIds = call.getParticipants()
                                  .stream()
                                  .filter(part -> UserInfo.TYPE_NAME.equals(part.getType())
                                      && UserState.INVITED.equals(part.getState()))
                                  .map(UserInfo::getId)
                                  .toList();
    if (remove && call.getCallerId() != null) {
      // A removed call, 1:1 or group (an instant visio room deleted before anyone joined), loses its
      // participants: they are marked before, while the call is still started, in batches of
      // PARTICIPANTS_BATCH_SIZE, at most two queries each
      invitedIds = markRemovedCallMissed(call, invitedIds);
    }
    // The incoming call alert closes with the call: a removed call loses its participants, its declines are
    // marked before; those of a stopped call are marked once it stopped (see markDeclinesClosedOnStop)
    List<String> declinerIds = remove ? markDeclinesClosedOnStop(call) : List.of();
    boolean stopped = false;
    try {
      // Stop the call in DB
      txStopCall(call, remove);
      // Then notify users
      if (call.getOwner().isGroup()) {
        String callId = call.getId();
        for (UserInfo part : call.getParticipants()) {
          if (UserInfo.TYPE_NAME.equals(part.getType()) || GuestInfo.TYPE_NAME.equals(part.getType())) {
            // It's eXo user: fire user listener for stopped call: we notify to all participants.
            fireUserCallStateChanged(part.getId(),
                                     callId,
                                     call.getProviderType(),
                                     CallState.STOPPED,
                                     call.getOwner().getId(),
                                     call.getOwner().getType());
          }
        }
      } else {
        notifyUserCallStateChanged(call, userId, CallState.STOPPED);
      }
      stopped = true;
      if (!remove) {
        declinerIds = markDeclinesClosedOnStop(call);
      }
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error stopping call " + call.getId(), e);
    } finally {
      // The participants of a removed call are already marked: they missed it even when the removal failed
      if ((stopped || remove) && !invitedIds.isEmpty() && call.getCallerId() != null) {
        scheduleStoppedMissedCall(call, invitedIds, remove);
      }
      // The marked declines are reported whatever the stop's outcome: no later check finds them declined. A call
      // whose stop failed is still started: the timer of its start reports its declines
      if (!declinerIds.isEmpty()) {
        scheduleStoppedDeclinesClosed(call, declinerIds);
      }
    }
  }
  
  /**
   * Starts existing call and fires STARTED event. It's actual for group calls.
   *
   * @param callId the call id
   * @param clientId the client id
   * @return the call info object of type {@link CallInfo}
   * @throws CallNotFoundException if call not found
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   */
  public CallInfo startCall(String callId, String clientId) throws CallNotFoundException, InvalidCallException {
    final long opStart = System.currentTimeMillis();
    CallInfo call = getCall(callId);
    if (call != null) {
      try {
        // TODO use current user from the request (Comet) not an one system
        String userId = currentUserId();
        startCall(call, userId, clientId, true);

        broacastCallEvent(EVENT_CALL_STARTED, call, userId, null);

        // Log metrics - call started
        LOG.info(metricMessage(userId, call, OPERATION_CALL_STARTED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
        return call;
      } catch (StorageException | ParticipantNotFoundException | CallSettingsException e) {
        throw new InvalidCallException("Error starting call: " + callId, e);
      }
    } else {
      throw new CallNotFoundException("Call not found: " + callId);
    }
  }

  /**
   * Start existing call.
   *
   * @param call the call
   * @param partId the participant id who started the call
   * @param clientId the client id
   * @param notifyStarted if <code>true</code> then all participants will be notified about the started call
   * @throws ParticipantNotFoundException if call or its participants not found in storage
   * @throws CallSettingsException if call entry has wrong settings (room title, owner type etc), or if the
   *           call's provider is not registered
   * @throws StorageException if storage exception happen
   * @throws CallNotFoundException if call not found in storage
   */
  protected void startCall(CallInfo call, String partId, String clientId, boolean notifyStarted) throws ParticipantNotFoundException,
                                                                          CallSettingsException,
                                                                          StorageException,
                                                                          CallNotFoundException {
    if (getProvider(call.getProviderType()) == null) {
      throw new CallSettingsException("The provider of this call is not available");
    }
    // TODO exception if user not a participant?
    String callId = call.getId();

    // We save call in a single tx, thus logic split on gathering the changes and saving them at the end
    call.setState(CallState.STARTED);
    call.setLastDate(Calendar.getInstance().getTime());

    // Sync call participants (actual for groups only) - this will happen in a dedicated DB tx
    syncMembersAndParticipants(call);

    // On call start the other parts are INVITED when alerted of the call, LEAVED otherwise, and each of them
    // will be marked JOINED in joinCall()
    boolean alerted = notifyStarted && isAlertedCall(call);
    call.setCallerId(alerted ? partId : null);
    for (UserInfo part : call.getParticipants()) {
      if (UserInfo.TYPE_NAME.equals(part.getType()) && partId.equals(part.getId())) {
        part.setState(UserState.JOINED);
        if (notifyStarted) {
          // Started from a page, which is not in the call: the user joins it from another client
          part.setStarterClientId(clientId);
        } else {
          // Started by a join, from a client in the call
          part.setClientId(null);
          part.addClientId(clientId);
        }
      } else {
        part.setState(alerted && UserInfo.TYPE_NAME.equals(part.getType()) ? UserState.INVITED : UserState.LEAVED);
        part.setClientId(null);
      }
    }
    updateCallAndParticipants(call);
    if (alerted) {
      scheduleMissedCall(callId, partId, call.getLastDate());
    }

    // Dec 3, 2020: Optionally notify the call started
    if (notifyStarted) {
      // Inform all group members about the call
      // For P2P call we need only inform another peer and this loop does the work perfectly
      Collection<UserInfo> parts = call.getOwner().isGroup() ? GroupInfo.class.cast(call.getOwner()).getMembers().values()
                                                             : call.getParticipants();
      for (UserInfo part : parts) {
        fireUserCallStateChanged(part.getId(),
                                 callId,
                                 call.getProviderType(),
                                 CallState.STARTED,
                                 call.getOwner().getId(),
                                 call.getOwner().getType());
      }
    }
  }

  /**
   * Update participants of the call.
   * Used to update current participants of call with provided user IDs. 
   * Use this method to sycn a group call associated with external apps like eXo Chat.
   *
   * @param callId the call id
   * @param partIds the participants ids
   * @return the call info
   * @throws CallNotFoundException the call not found exception
   * @throws InvalidCallException the invalid call exception
   * @throws StorageException the storage exception
   * @throws CallArgumentException if the call is a one-to-one call, whose participants are those it was created with
   */
  public CallInfo updateParticipants(String callId, List<String> partIds) throws CallNotFoundException,
                                                                           InvalidCallException,
                                                                           StorageException,
                                                                           CallArgumentException {

    if (partIds == null || partIds.isEmpty()) {
      throw new IllegalArgumentException("Participants cannot be null or empty");
    }
    List<UserInfo> userInfos = new ArrayList<>();
    for (String userId : partIds) {
      try {
        UserInfo userInfo = userInfo(userId);
        if (userInfo != null) {
          userInfos.add(userInfo);
        }
      } catch (IdentityStateException e) {
        LOG.warn("Cannot get userInfo for " + userId, e);
      }
    }
    try {
      CallInfo call = findCallById(callId, false); // don't read participants and add all new below
      if (call != null) {
        // A one-to-one call keeps the owner and the participants it was created with
        if (OWNER_TYPE_USER.equals(call.getOwner().getType())) {
          throw new CallArgumentException("Not allowed to change the participants of a one-to-one call");
        }
        try {
          txUpdateParticipants(call, userInfos);
        } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
          throw new StorageException("Error updating participants of the call " + callId, e);
        }
        return call;
      } else {
        throw new CallNotFoundException("Call not found: " + callId);
      }
    } catch (CallSettingsException | CallOwnerException | IdentityStateException e) {
      throw new StorageException("Error reading the call " + callId, e);
    }
  }
  
  /**
   * Adds the participant to existing call.
   *
   * @param callId the call id
   * @param partId the part id
   * @throws StorageException the storage exception
   * @throws CallNotFoundException the call not found exception
   * @throws InvalidCallException the invalid call exception
   * @throws IdentityStateException the identity state exception
   * @throws CallArgumentException if participant cannot be found
   */
  public void addParticipant(String callId, String partId) throws StorageException,
                                                           CallNotFoundException,
                                                           InvalidCallException,
                                                           IdentityStateException, 
                                                           CallArgumentException {
    UserInfo userInfo = userInfo(partId);
    if (userInfo != null) {
      try {
        txAddParticipant(callId, userInfo);
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        throw new StorageException("Error adding participant to call " + callId, e);
      }
    } else {
      throw new CallArgumentException("Participant user cannot be found: " + partId);
    }
  }

  /**
   * Adds the guest to call.
   * Adds guest as a participant to the call. The guest of a one-to-one call can only be the current user.
   *
   * @param callIId the call id
   * @param guestId the guest id
   * @return the call info
   * @throws StorageException the storage exception
   * @throws CallNotFoundException the call not found exception
   * @throws InvalidCallException the invalid call exception
   * @throws IdentityStateException the identity state exception
   * @throws CallArgumentException if the call is a one-to-one call and the guest is not the current user
   */
  public CallInfo addGuest(String callIId, String guestId) throws StorageException,
                                                      CallNotFoundException,
                                                      InvalidCallException,
                                                      IdentityStateException,
                                                      CallArgumentException {
    UserInfo userInfo = userInfo(guestId);
    GuestInfo guestInfo = userInfo == null ? new GuestInfo(guestId) : new GuestInfo(userInfo);
    CallInfo call = getCall(callIId);
    if (call != null) {
      if (OWNER_TYPE_USER.equals(call.getOwner().getType())) {
        String currentUserId = currentUserId();
        if (currentUserId == null || !currentUserId.equals(guestId)) {
          throw new CallArgumentException("Not allowed to add someone else to a one-to-one call");
        }
      }
      try {
        txAddParticipant(callIId, guestInfo);
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        throw new StorageException("Error adding guest to call " + callIId, e);
      }
      call.addParticipant(guestInfo);
      return call;
    } else {
      throw new CallNotFoundException("Call not found: " + callIId);
    }
  }
  
  /**
   * Update invites.
   * Updates list of invited users/groups for the call that can join by invite link.
   *
   * @param callId the call id
   * @param identities the invites
   * @return the call info
   * @throws CallNotFoundException the call not found exception
   * @throws InvalidCallException the invalid call exception
   * @throws StorageException the storage exception
   */
  public CallInfo updateInvites(String callId, List<InvitedIdentity> identities) throws CallNotFoundException,
                                                                                 InvalidCallException,
                                                                                 StorageException {
    CallInfo call = getCall(callId);
    if (call != null) {
      try {
        txUpdateInvites(callId, identities);
        return call;
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        throw new StorageException("Error updating invites of call " + callId, e);
      }
    } else {
      throw new CallNotFoundException("Call not found: " + callId);
    }
  }

  /**
   * Join a call if it is started or start already stopped one.
   *
   * @param callId the call id
   * @param partId the participant id
   * @param clientId the client id
   * @return the call info object of type {@link CallInfo}
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   * @throws CallNotFoundException if call not found
   * @throws IdentityStateException the identity state exception
   * @throws CallArgumentException if participant cannot be found
   */
  public CallInfo joinCall(String callId, String partId, String clientId) throws InvalidCallException, CallNotFoundException, IdentityStateException, CallArgumentException {
    final long opStart = System.currentTimeMillis();
    CallInfo call = getCall(callId);
    if (call != null) {
      try {
        if (CallState.STARTED.equals(call.getState())) {
          // Call already started - join the participant to it
          UserInfo joined = null;
          // save Joined first
          for (UserInfo part : call.getParticipants()) {
            if ((UserInfo.TYPE_NAME.equals(part.getType()) || GuestInfo.TYPE_NAME.equals(part.getType()))
                && partId.equals(part.getId())) {
              part.setState(UserState.JOINED);
              part.addClientId(clientId);
              joined = part;
              break;
            }
          }
          // then save if have the joined (it should but we preserve the logic)
          if (joined != null) {
            // First save the call with joined participant (in single tx)
            try {
              updateParticipant(callId, joined);
            } catch(ParticipantNotFoundException e) {
              // XXX check if this participant not from group's origins
              if (call.getOwner().isGroup() && GroupInfo.class.cast(call.getOwner()).getMembers().keySet().contains(partId)) {
                addParticipant(callId, partId);
              } else {
                throw new ParticipantNotFoundException("Cannot join the call with not allowed participant: " + partId 
                                                       + ", call: " + callId, e);
              }
            }
            // Then fire this user joined to all parts, including the user itself
            for (UserInfo part : call.getParticipants()) {
              fireUserCallJoined(callId,
                                 call.getProviderType(),
                                 call.getOwner().getId(),
                                 call.getOwner().getType(),
                                 partId,
                                 part.getId());
            }
            broacastCallEvent(EVENT_CALL_JOINDED, call, partId, null);

            // Log metrics - call joined
            LOG.info(metricMessage(partId, call, OPERATION_CALL_JOINED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
          } else {
            LOG.warn("Call join invoked but no participant was found for given user. Call ID: " + callId + ", participant: " + partId);
          }
        } else {
          // Auto-start logic here, if someone joins a not started call - we start the call, but do this without notification of its parties.
          // TODO check should we use partId instead of the current user for the start
          // the partId it's current exo user in the request (Comet)
          String userId = currentUserId();
          startCall(call, userId, clientId, false); // We will not notify parties about the auto-start

          broacastCallEvent(EVENT_CALL_JOINDED, call, userId, null);

          // Log metrics - call started
          LOG.info(metricMessage(userId, call, OPERATION_CALL_STARTED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
        }
      } catch (CallSettingsException | ParticipantNotFoundException | StorageException e) {
        throw new InvalidCallException("Error joining call: " + callId, e);
      }
      return call;
    } else {
      throw new CallNotFoundException("Call not found: " + callId);
    }
  }

  /**
   * If call started, then notify all its parties that given participant leaved. If call not found then
   * <code>null</code> will be returned. A participant in the call from several clients (devices or browser
   * tabs) leaves it only with the last of them: the leave of another client only removes that client, and a
   * leave from a client the participant is not in the call from changes nothing. A leave with no client id
   * makes the participant leave from all their clients.
   *
   * @param callId the call id
   * @param partId the participant id
   * @param clientId the client id
   * @return the call info or <code>null</code> if call not found
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   */
  public CallInfo leaveCall(String callId, String partId, String clientId) throws InvalidCallException {
    final long opStart = System.currentTimeMillis();
    CallInfo call = getCall(callId);
    if (call != null) {
      try {
        if (CallState.STARTED.equals(call.getState()) || CallState.PAUSED.equals(call.getState())) {
          if (isInCallFromAnotherClient(call, partId, clientId) || hasLeftAlready(call, partId, clientId)) {
            return call;
          }
          UserInfo leaved = null;
          boolean isGuestLeaved = false;
          int leavedNum = 0;
          for (UserInfo part : call.getParticipants()) {
            boolean partIsGuest = GuestInfo.TYPE_NAME.equals(part.getType());
            if (UserInfo.TYPE_NAME.equals(part.getType()) || partIsGuest) {
              // Users will leave the call, but guests will go (removed) from participants
              if (partId.equals(part.getId())) {
                // Leave should not be called on a call session started after stopping an one previous of this call.
                part.setState(UserState.LEAVED);
                part.setClientId(null);
                leaved = part;
                if (partIsGuest) {
                  isGuestLeaved = true; 
                }
                leavedNum++;
              } else {
                // if null - user hasn't joined
                if (isGone(part)) {
                  leavedNum++;
                }
              }
            }
          }
          // then save if someone leaved
          if (leaved != null) {
            // First update the call with leaved participant
            if (isGuestLeaved) {
              removeParticipant(callId, leaved);
            } else {
              updateParticipant(callId, leaved);
            }
            // Fire user leaved to all parts, including the user itself
            for (UserInfo part : call.getParticipants()) {
              // Fire user leaved to all parts, including the user itself
              fireUserCallLeaved(callId,
                                 call.getProviderType(),
                                 call.getOwner().getId(),
                                 call.getOwner().getType(),
                                 partId,
                                 part.getId());
            }

            broacastCallEvent(EVENT_CALL_LEFT, call, partId, null);
            // Log metrics - call leaved
            LOG.info(metricMessage(partId, call, OPERATION_CALL_LEAVED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
            // Check if don't need stop the call if all parts leaved already
            if (call.getOwner().isGroup()) {
              if (leavedNum == call.getParticipants().size() || call.getParticipants().size() == 0
                  || call.getParticipants()
                         .stream()
                         .allMatch(p -> p.getType().equals(GuestInfo.TYPE_NAME) || isGone(p))
                  /*|| call.getParticipants().stream().allMatch(p -> p.getType() == GuestInfo.TYPE_NAME)*/) {
                // Stop when all group members leave the call
                // TODO it would be better UX when we let guest to run the call even without exo users,
                // but then need find a proper way of stopping the call if guests will not leave finally via API (network errors, server crashes etc).
                call.getParticipants()
                    .stream()
                    .filter(participant -> participant.getType().equals(GuestInfo.TYPE_NAME)
                        && participant.getState().equals(UserState.JOINED))
                    .forEach(guest -> fireUserCallStateChanged(guest.getId(),
                                             callId,
                                             call.getProviderType(),
                                             CallState.STOPPED,
                                             call.getOwner().getId(),
                                             call.getOwner().getType()));
                stopCall(call, partId, false);
                broacastCallEvent(EVENT_CALL_STOPPED, call, partId, null);
                // Log metrics - call stopped
                LOG.info(metricMessage(partId,
                                       call,
                                       OPERATION_CALL_STOPPED,
                                       STATUS_OK,
                                       System.currentTimeMillis() - opStart,
                                       null,
                                       null));
              }
            } else if (call.getParticipants().size() - leavedNum <= 1) {
              // For P2P we remove the call when one of parts stand alone
              stopCall(call, partId, true);

              broacastCallEvent(EVENT_CALL_STOPPED, call, partId, null);
              // Log metrics - call deleted
              LOG.info(metricMessage(partId,
                                     call,
                                     OPERATION_CALL_DELETED,
                                     STATUS_OK,
                                     System.currentTimeMillis() - opStart,
                                     null,
                                     null));
            }
          } // else, if no one leaved, we don't need any action (it may be leaved an user of already stopped
            // call, see comments above)
        } // It seems has no big sense to return error for already stopped call
      } catch (StorageException | ParticipantNotFoundException e) {
        throw new InvalidCallException("Error leaving call: " + callId, e);
      }
    } else {
      LOG.warn("Call " + callId + " not found to leave it " + partId);
    }
    return call;
  }

  /**
   * Leaves a call from a client whose connection to it ended, only when the participant is in the call from
   * that client: a leave applied late, once the leave grace time passed (see {@link #getLeaveGraceTime()}),
   * changes nothing on a call started again since, which the participant is not in from that client.
   *
   * @param callId the call id
   * @param partId the participant id
   * @param clientId the client whose connection ended
   * @return the call info or <code>null</code> if call not found
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   */
  public CallInfo leaveCallFromClient(String callId, String partId, String clientId) throws InvalidCallException {
    CallInfo call = getCall(callId);
    if (call != null && call.getParticipants()
                            .stream()
                            .anyMatch(part -> partId.equals(part.getId()) && part.hasSameClientId(clientId))) {
      return leaveCall(callId, partId, clientId);
    }
    LOG.debug("Participant {} is not in the call {} from client {}, its leave changes nothing", partId, callId, clientId);
    return call;
  }

  /**
   * Marks a user participant of a started call as having declined it. The call goes on for its other
   * participants, a P2P one included: its state is unchanged and it is never stopped here. Only the user
   * listeners of the decliner are notified, as having left the call, so that the incoming call alert closes
   * on every client of that user. A participant read as joined is left untouched: the decline comes from an
   * alert still shown after a join from another client. On a call that alerted nobody, the read and the write take
   * no lock, as in {@link #joinCall(String, String, String)} and {@link #leaveCall(String, String, String)}: a
   * join of the same user committed between them is overwritten. The decliner can still join the call later. On a call that
   * alerted its participants (see {@link CallInfo#getCallerId()}), a participant declines while still invited
   * and the call still started, both checked by the storage when the participant is marked, and the decline is
   * broadcast as {@link #EVENT_CALL_DECLINED} once committed: a decline racing the missed call check, a join or
   * the stop of the call is broadcast only when it is marked first. The decline of a participant who already
   * declined, missed the call or left it, from an alert still shown on another client, changes nothing but that
   * alert. On another call, a participant who did not decline yet is marked declined.
   *
   * @param callId the call id
   * @param partId the participant id, the user declining the call
   * @param clientId the client id
   * @return the call info
   * @throws CallNotFoundException if call not found
   * @throws ParticipantNotFoundException if the user is not a participant of the call
   * @throws InvalidCallException if call in erroneous state and cannot be used, details are in caused
   *           exception
   */
  public CallInfo declineCall(String callId, String partId, String clientId) throws CallNotFoundException,
                                                                             ParticipantNotFoundException,
                                                                             InvalidCallException {
    final long opStart = System.currentTimeMillis();
    CallInfo call = getCall(callId);
    if (call == null) {
      throw new CallNotFoundException("Call not found: " + callId);
    }
    UserInfo declined = call.getParticipants()
                            .stream()
                            .filter(part -> UserInfo.TYPE_NAME.equals(part.getType()) && part.getId().equals(partId))
                            .findFirst()
                            .orElseThrow(() -> new ParticipantNotFoundException("Cannot decline the call with not allowed participant: "
                                + partId + ", call: " + callId));
    if (CallState.STARTED.equals(call.getState()) && !UserState.JOINED.equals(declined.getState())) {
      // On a call that alerted its participants, only a participant still alerted declines it, checked by the
      // storage: one who already declined, missed the call or left it keeps the state the caller was notified of
      boolean alerted = call.getCallerId() != null && !call.getCallerId().equals(partId);
      boolean reported = false;
      if (alerted) {
        if (UserState.INVITED.equals(declined.getState()) && markParticipantDeclined(callId, partId)) {
          declined.setState(UserState.DECLINED);
          declined.setClientId(null);
          reported = true;
        }
      } else if (!isDeclined(declined)) {
        declined.setState(UserState.DECLINED);
        declined.setClientId(null);
        try {
          updateParticipant(callId, declined);
        } catch (StorageException e) {
          throw new InvalidCallException("Error declining call: " + callId, e);
        }
      }
      fireUserCallLeaved(callId, call.getProviderType(), call.getOwner().getId(), call.getOwner().getType(), partId, partId);
      LOG.info(metricMessage(partId, call, OPERATION_CALL_DECLINED, STATUS_OK, System.currentTimeMillis() - opStart, null, null));
      if (reported) {
        broadcastCallDeclined(call, partId);
      }
    }
    return call;
  }

  private boolean markParticipantDeclined(String callId, String partId) throws InvalidCallException {
    try {
      return participantsStorage.markParticipantDeclined(callId, partId) > 0;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new InvalidCallException("Error declining call: " + callId, e);
    }
  }

  /**
   * Tells if a call participant declined the call, whether the caller was already sent the email grouping the
   * declines or not.
   *
   * @param part the participant
   * @return <code>true</code> if the participant declined the call
   */
  protected boolean isDeclined(UserInfo part) {
    return UserState.DECLINED.equals(part.getState()) || UserState.DECLINED_NOTIFIED.equals(part.getState());
  }

  private void broadcastCallDeclined(CallInfo call, String partId) {
    Map<String, String> info = new HashMap<>();
    info.put(EVENT_DATA_USER_ID, call.getCallerId());
    info.put(EVENT_DATA_DECLINER_ID, partId);
    info.put("status", STATUS_OK);
    try {
      listenerService.broadcast(EVENT_CALL_DECLINED, call, info);
    } catch (Exception e) {
      LOG.warn("Error broadcasting the decline of call {} by {}", call.getId(), partId, e);
    }
  }

  /**
   * Removes a client the participant leaves the call from, and tells if the participant is still in the call
   * from another client. A client the participant is not in the call from is not removed, and still tells so
   * while the participant has other clients. The remaining clients are saved when the leaving one was removed.
   * The client the participant started the call from does not count as one they are in the call from. The
   * clients are read, changed and saved with no lock, as the state in {@link #leaveCall(String, String, String)}:
   * two clients of one user leaving at once can each save the other's client, which keeps the user in the call.
   *
   * @param call the call
   * @param partId the participant id
   * @param clientId the client the participant leaves from, <code>null</code> to leave from all their clients
   * @return <code>true</code> if the participant is still in the call from another client
   * @throws ParticipantNotFoundException if the participant cannot be found in storage
   * @throws StorageException if storage exception happen
   */
  protected boolean isInCallFromAnotherClient(CallInfo call, String partId, String clientId) throws ParticipantNotFoundException,
                                                                                                StorageException {
    if (clientId == null) {
      return false;
    }
    for (UserInfo part : call.getParticipants()) {
      if ((UserInfo.TYPE_NAME.equals(part.getType()) || GuestInfo.TYPE_NAME.equals(part.getType())) && partId.equals(part.getId())
          && part.hasJoinedClientIds()) {
        boolean removed = part.removeClientId(clientId);
        if (!part.hasJoinedClientIds()) {
          return false;
        }
        if (removed) {
          updateParticipant(call.getId(), part);
        }
        LOG.debug("Participant {} left the call {} from client {} and is still in it from another client",
                  partId,
                  call.getId(),
                  clientId);
        return true;
      }
    }
    return false;
  }

  /**
   * Tells if a leave from a client repeats one already applied: the user left the call and has no client in it,
   * as when a call window leaves the call and then its subscription to the call ends.
   *
   * @param call the call
   * @param partId the participant id
   * @param clientId the client the participant leaves from, <code>null</code> to leave from all their clients
   * @return <code>true</code> if the user already left the call from all their clients
   */
  protected boolean hasLeftAlready(CallInfo call, String partId, String clientId) {
    return clientId != null && call.getParticipants()
                                   .stream()
                                   .anyMatch(part -> UserInfo.TYPE_NAME.equals(part.getType()) && partId.equals(part.getId())
                                       && UserState.LEAVED.equals(part.getState()) && part.getClientId() == null);
  }

  /**
   * Tells if a call participant is not in the call: never joined, left or declined it.
   *
   * @param part the participant
   * @return <code>true</code> if the participant is not in the call
   */
  protected boolean isGone(UserInfo part) {
    return part.getState() == null || UserState.LEAVED.equals(part.getState()) || isDeclined(part)
        || UserState.INVITED.equals(part.getState()) || UserState.MISSED.equals(part.getState());
  }

  /**
   * Tells if starting a call alerts its participants of an incoming call: any call but the one of a planned
   * event.
   *
   * @param call the call
   * @return <code>true</code> if the participants are alerted when the call starts
   */
  protected boolean isAlertedCall(CallInfo call) {
    return !OWNER_TYPE_SPACEEVENT.equals(call.getOwner().getType());
  }

  /**
   * Schedules the missed call check of a call that just started, for when its incoming call alert timed out
   * on every client (see {@link #getMissedCallCheckDelay()}). The check runs on this server only: a restart
   * stops every started call anyway (see {@link #initializeStartedCallsState()}), but in a cluster, where a call
   * somebody is still in keeps running, its participants who missed it being notified when it stops (see
   * {@link #endCallsLeftStarted(Map)}). A participant who answered the alert but whose join reaches the server
   * after the check still gets the missed call notification.
   *
   * @param callId the call id
   * @param callerId the user who started the call
   * @param startedAt the start date of the call
   */
  protected void scheduleMissedCall(String callId, String callerId, Date startedAt) {
    missedCallTimer.schedule(() -> checkMissedCall(callId, callerId, startedAt), getMissedCallCheckDelay(), TimeUnit.MILLISECONDS);
  }

  /**
   * Marks as missed, before the call is removed with its participants, the participants still invited to it:
   * among the missed call check of the same start, a join or a decline, a participant is marked once. The
   * participants are marked in batches of {@link #PARTICIPANTS_BATCH_SIZE}, each batch locking its still invited
   * participants and marking them in one transaction, which returns the ones this call marked: a batch costs at most two
   * queries whatever the participants a call holds when it is removed (its start, a participants update, a
   * guest: for a space call, up to the members of the space).
   *
   * @param call the call to remove
   * @param invitedIds the participants invited to the call
   * @return the participants marked missed by this call, to notify once the call is removed, or when its
   *         removal fails: the missed call check of the same start no longer finds them invited
   */
  protected List<String> markRemovedCallMissed(CallInfo call, List<String> invitedIds) {
    Date latestStart = new Date(call.getLastDate().getTime() + LAST_DATE_PRECISION);
    List<String> markedIds = new ArrayList<>();
    for (int from = 0; from < invitedIds.size(); from += PARTICIPANTS_BATCH_SIZE) {
      List<String> batch = invitedIds.subList(from, Math.min(from + PARTICIPANTS_BATCH_SIZE, invitedIds.size()));
      try {
        markedIds.addAll(participantsStorage.markParticipantsMissed(call.getId(), batch, latestStart));
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        LOG.warn("Cannot mark {} participants of removed call {} as missed, they are not notified", batch.size(), call.getId(), e);
      }
    }
    return markedIds;
  }

  /**
   * Notifies, out of the request that stopped the call, the participants a call stopped before they answered
   * its incoming call alert, whatever stopped it: the caller hanging up, every other participant leaving, a
   * client stopping or deleting the call, or its call channel ending. A call stopped when the
   * server starts (see {@link #initializeStartedCallsState()} and {@link #endCallsLeftStarted(Map)}) or deleted
   * as outdated does not get here.
   *
   * @param call the stopped call, as it was when it stopped
   * @param invitedIds the participants still invited when the call stopped
   * @param removed <code>true</code> when the call was removed with its participants
   */
  protected void scheduleStoppedMissedCall(CallInfo call, List<String> invitedIds, boolean removed) {
    missedCallTimer.execute(() -> checkStoppedMissedCall(call, invitedIds, removed));
  }

  /**
   * Runs {@link #notifyStoppedMissedCall(CallInfo, List, boolean)} from the missed call timer, within a request
   * of the portal container.
   *
   * @param call the stopped call, as it was when it stopped
   * @param invitedIds the participants still invited when the call stopped
   * @param removed <code>true</code> when the call was removed with its participants
   */
  protected void checkStoppedMissedCall(CallInfo call, List<String> invitedIds, boolean removed) {
    RequestLifeCycle.begin(PortalContainer.getInstance());
    try {
      notifyStoppedMissedCall(call, invitedIds, removed);
    } catch (Exception e) {
      LOG.warn("Error notifying the participants who missed stopped call {}", call.getId(), e);
    } finally {
      RequestLifeCycle.end();
    }
  }

  /**
   * Marks as missed the participants still invited to a call when it stopped, and broadcasts
   * {@link #EVENT_CALL_MISSED} for each of them, as the user who started the call (see
   * {@link CallInfo#getCallerId()}), with {@link #EVENT_DATA_CALL_ENDED} for a group call. A participant of a
   * group call is marked only while still invited and the call still stopped, from a start not later than the
   * stopped one by more than {@link #LAST_DATE_PRECISION}, checked by the storage when the participant is
   * marked: with the missed call check of the same start, a join or a later start, the event is broadcast at
   * most once per participant. The participants of a removed call were marked before it was removed (see
   * {@link #markRemovedCallMissed(CallInfo, List)}): they are notified without a mark. The event of a
   * participant is broadcast after the mark is committed: a call started again in between does not withhold
   * it. A participant who cannot be marked is logged and not notified.
   *
   * @param call the stopped call, as it was when it stopped
   * @param invitedIds the participants still invited when the call stopped
   * @param removed <code>true</code> when the call was removed with its participants
   */
  protected void notifyStoppedMissedCall(CallInfo call, List<String> invitedIds, boolean removed) {
    String callId = call.getId();
    Date latestStart = new Date(call.getLastDate().getTime() + LAST_DATE_PRECISION);
    boolean ended = call.getOwner().isGroup();
    for (String partId : invitedIds) {
      try {
        if (removed || markParticipantMissedAtStop(callId, partId, latestStart)) {
          broadcastCallMissed(call, partId, call.getCallerId(), ended);
          LOG.info(metricMessage(partId, call, OPERATION_CALL_MISSED, STATUS_OK, 0L, null, null));
        }
      } catch (StorageException e) {
        LOG.warn("Cannot mark participant {} of stopped call {} as missed, the participant is not notified", partId, callId, e);
      }
    }
  }

  /**
   * Gets how long after a call starts its missed call check runs: the incoming call timeout, plus
   * {@link #MISSED_CALL_CHECK_MARGIN} for the clients that started their alert later.
   *
   * @return the delay in milliseconds
   */
  protected long getMissedCallCheckDelay() {
    return TimeUnit.SECONDS.toMillis(incomingCallTimeout + MISSED_CALL_CHECK_MARGIN);
  }

  /**
   * Runs {@link #notifyMissedCall(String, String, Date)} from the missed call timer, within a request of the
   * portal container.
   *
   * @param callId the call id
   * @param callerId the user who started the call
   * @param startedAt the start date of the call
   */
  protected void checkMissedCall(String callId, String callerId, Date startedAt) {
    RequestLifeCycle.begin(PortalContainer.getInstance());
    try {
      try {
        notifyMissedCall(callId, callerId, startedAt);
      } catch (Exception e) {
        LOG.warn("Error notifying the participants who missed call {}", callId, e);
      }
      try {
        notifyDeclinesClosed(callId, callerId, startedAt);
      } catch (Exception e) {
        LOG.warn("Error notifying the caller of the declines of call {}", callId, e);
      }
    } finally {
      RequestLifeCycle.end();
    }
  }

  /**
   * Reports to the caller, once the incoming call alert of a call start timed out, the participants who declined
   * it: they are marked as notified, and {@link #EVENT_CALL_DECLINES_CLOSED} is broadcast with them, when there
   * is at least one. Nothing is done for a call no longer started, or started again after the given start date,
   * the declines of that later start being its own: a call stopped meanwhile marked its declines once it
   * stopped (see {@link #stopCall(CallInfo, String, boolean)}), so that the caller gets one email; a removed call
   * marked those read before its removal, a decline marked meanwhile is in none. Each participant is marked
   * only while still declined and the call still from that start, checked by the storage: with the report of a
   * stop running at the same time, a participant is reported once.
   *
   * @param callId the call id
   * @param callerId the user who started the call
   * @param startedAt the start date of the call the check was scheduled for
   * @throws InvalidCallException if the call cannot be read
   */
  protected void notifyDeclinesClosed(String callId, String callerId, Date startedAt) throws InvalidCallException {
    Date latestStart = new Date(startedAt.getTime() + LAST_DATE_PRECISION);
    CallInfo call = getCall(callId);
    if (call == null || !CallState.STARTED.equals(call.getState()) || call.getLastDate() == null
        || call.getLastDate().after(latestStart)) {
      return;
    }
    // Read from the database: the missed call check of this request loaded the participants before its marks
    List<String> declinerIds = markDeclinesClosed(call, participantsStorage.findDeclinedParticipantIds(callId), latestStart);
    if (!declinerIds.isEmpty()) {
      broadcastCallDeclinesClosed(call, callerId, declinerIds);
    }
  }

  /**
   * Reports to the caller, out of the request that stopped the call, the participants who declined it before
   * it stopped and were marked by the stop (see {@link #notifyDeclinesClosed(String, String, Date)}).
   *
   * @param call the stopped call, as it was when it stopped
   * @param declinerIds the participants marked as notified of their decline when the call stopped
   */
  protected void scheduleStoppedDeclinesClosed(CallInfo call, List<String> declinerIds) {
    missedCallTimer.execute(() -> broadcastCallDeclinesClosed(call, call.getCallerId(), declinerIds));
  }

  /**
   * Marks as notified the participants who declined a call that alerted its participants, when it is stopped or
   * removed: read from the database, each marked only while still declined and the call still from that start. A
   * stopped call is marked once it stopped, in the request that stopped it, when no decline can be marked any more
   * (see {@link #declineCall(String, String, String)}), but for a decline marked against the call still started
   * and committed after this read, its transaction overlapping the stop: the storage does not order the two, the
   * stop writing the call alone. A removed call loses its participants and is marked before its removal: a decline
   * marked after this read, before the removal, is in no report.
   *
   * @param call the call stopped or to remove
   * @return the participants marked, to report to the caller
   */
  protected List<String> markDeclinesClosedOnStop(CallInfo call) {
    if (call.getCallerId() == null || call.getLastDate() == null) {
      return List.of();
    }
    return markDeclinesClosed(call, findStoppedCallDeclinerIds(call), new Date(call.getLastDate().getTime() + LAST_DATE_PRECISION));
  }

  /**
   * Reads from the database the participants who declined a call being stopped or removed: the participants
   * this request loaded before may be outdated. A read that fails is logged and reports no decline, so that the
   * stop or the removal goes on.
   *
   * @param call the call being stopped or removed
   * @return the ids of the participants who declined the call and whose caller was not notified yet
   */
  protected List<String> findStoppedCallDeclinerIds(CallInfo call) {
    try {
      return participantsStorage.findDeclinedParticipantIds(call.getId());
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      LOG.warn("Cannot read the declines of stopped call {}, they are not reported", call.getId(), e);
      return List.of();
    }
  }

  /**
   * Marks as notified of their decline the given participants of a call, each only while still declined and the
   * call still from a start not later than the given date. The participants are marked in batches of
   * {@link #PARTICIPANTS_BATCH_SIZE}, each batch locking its still declined participants and marking them in one
   * transaction, which returns the ones this call marked, so that a decline is reported to the caller once
   * whatever the concurrent writers. A batch costs at most two queries.
   *
   * @param call the call
   * @param declinerIds the participants who declined the call
   * @param latestStart the latest start date of the call the participants may be marked for
   * @return the participants marked by this call, to report to the caller
   */
  protected List<String> markDeclinesClosed(CallInfo call, List<String> declinerIds, Date latestStart) {
    List<String> markedIds = new ArrayList<>();
    for (int from = 0; from < declinerIds.size(); from += PARTICIPANTS_BATCH_SIZE) {
      List<String> batch = declinerIds.subList(from, Math.min(from + PARTICIPANTS_BATCH_SIZE, declinerIds.size()));
      try {
        markedIds.addAll(participantsStorage.markParticipantsDeclinedNotified(call.getId(), batch, latestStart));
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        LOG.warn("Cannot mark the decline of {} participants of call {} as notified, they are not reported", batch.size(), call.getId(), e);
      }
    }
    return markedIds;
  }

  private void broadcastCallDeclinesClosed(CallInfo call, String callerId, List<String> declinerIds) {
    Map<String, String> info = new HashMap<>();
    info.put(EVENT_DATA_USER_ID, callerId);
    info.put(EVENT_DATA_DECLINER_IDS, String.join(",", declinerIds));
    info.put("status", STATUS_OK);
    try {
      listenerService.broadcast(EVENT_CALL_DECLINES_CLOSED, call, info);
    } catch (Exception e) {
      LOG.warn("Error reporting the declines of call {} to its caller", call.getId(), e);
    }
  }

  /**
   * Marks as missed the participants still invited to a call whose incoming call alert timed out, and
   * broadcasts {@link #EVENT_CALL_MISSED} for each of them. Nothing is done when the call is over, or was
   * started again after the given start date, that later start having its own check. Each participant is
   * marked only while still invited and the call still started from that start, both checked by the storage
   * when the participant is marked: among concurrent checks, with a join or a decline committed meanwhile, or
   * the call stopped or started again meanwhile, the event is broadcast at most once per participant, and
   * never for a start later than the checked one by more than {@link #LAST_DATE_PRECISION}, the precision of
   * a start date stored in whole seconds: a call started again within that second has its invitees marked by
   * this check, up to a second before its own alert times out. The event of a participant is broadcast after
   * the mark is committed: a join, a decline or a stop committed in between does not withhold it. A participant
   * who cannot be marked is logged and not notified, and the check goes on with the other participants.
   *
   * @param callId the call id
   * @param callerId the user who started the call
   * @param startedAt the start date of the call the check was scheduled for
   * @throws InvalidCallException if the call cannot be read
   */
  protected void notifyMissedCall(String callId, String callerId, Date startedAt) throws InvalidCallException {
    Date latestStart = new Date(startedAt.getTime() + LAST_DATE_PRECISION);
    CallInfo call = getCall(callId);
    if (call == null || !CallState.STARTED.equals(call.getState()) || call.getLastDate() == null
        || call.getLastDate().after(latestStart)) {
      return;
    }
    for (UserInfo part : call.getParticipants()) {
      if (UserInfo.TYPE_NAME.equals(part.getType()) && UserState.INVITED.equals(part.getState())) {
        try {
          if (markParticipantMissed(callId, part.getId(), latestStart)) {
            part.setState(UserState.MISSED);
            broadcastCallMissed(call, part.getId(), callerId, false);
            LOG.info(metricMessage(part.getId(), call, OPERATION_CALL_MISSED, STATUS_OK, 0L, null, null));
          }
        } catch (StorageException e) {
          LOG.warn("Cannot mark participant {} of call {} as missed, the participant is not notified", part.getId(), callId, e);
        }
      }
    }
  }

  private boolean markParticipantMissed(String callId, String partId, Date latestStart) throws StorageException {
    try {
      return participantsStorage.markParticipantMissed(callId, partId, latestStart) > 0;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error marking participant " + partId + " of call " + callId + " as missed", e);
    }
  }

  private boolean markParticipantMissedAtStop(String callId, String partId, Date latestStart) throws StorageException {
    try {
      return participantsStorage.markParticipantMissedAtStop(callId, partId, latestStart) > 0;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error marking participant " + partId + " of stopped call " + callId + " as missed", e);
    }
  }

  private void broadcastCallMissed(CallInfo call, String partId, String callerId, boolean ended) {
    try {
      Map<String, String> info = new HashMap<>();
      info.put(EVENT_DATA_USER_ID, partId);
      info.put(EVENT_DATA_CALLER_ID, callerId);
      if (ended) {
        info.put(EVENT_DATA_CALL_ENDED, Boolean.TRUE.toString());
      }
      info.put("status", STATUS_OK);
      listenerService.broadcast(EVENT_CALL_MISSED, call, info);
    } catch (Exception e) {
      LOG.error("Error while broadcasting event '{}' for user '{}'", EVENT_CALL_MISSED, partId, e);
    }
  }

  /**
   * Gets the user calls.
   *
   * @param userId the user id
   * @return the user call states
   * @throws StorageException if persistence error happen
   */
  public CallState[] getUserCalls(String userId) throws StorageException {
    // TODO it's not efficient to read whole Call info when we need only its ID and state
    CallState[] states =
                       findUserGroupCalls(userId).stream()
                                                 .map(c -> new CallState(c.getId(),
                                                                         c.getState() != null ? c.getState() : CallState.STOPPED))
                                                 .toArray(size -> new CallState[size]);
    return states;
  }

  /**
   * Adds the user listener.
   *
   * @param listener the listener
   */
  public void addUserCallListener(UserCallListener listener) {
    final String userId = listener.getUserId();
    userListeners.computeIfAbsent(userId, k -> new LinkedHashSet<>()).add(listener);
  }

  /**
   * Removes the user listener.
   *
   * @param listener the listener
   */
  public void removeUserCallListener(UserCallListener listener) {
    final String userId = listener.getUserId();
    Set<UserCallListener> listeners = userListeners.get(userId);
    if (listeners != null) {
      listeners.remove(listener);
    }
  }

  /**
   * Fire user call state.
   *
   * @param userId the user id
   * @param callId the call id
   * @param providerType the provider type
   * @param callState the call state
   * @param ownerId the caller id
   * @param ownerType the caller type
   */
  protected void fireUserCallStateChanged(String userId,
                                          String callId,
                                          String providerType,
                                          String callState,
                                          String ownerId,
                                          String ownerType) {
    // Synchronize on userListeners to have a consistent list of listeners to fire
    Set<UserCallListener> listeners = userListeners.get(userId);
    if (listeners != null) {
      for (UserCallListener listener : listeners) {
        listener.onCallStateChanged(callId, providerType, callState, ownerId, ownerType);
      }
    }
  }

  /**
   * Fire user call joined a new part.
   *
   * @param callId the call id
   * @param providerType the provider type
   * @param ownerId the owner id
   * @param ownerType the owner type
   * @param partId the part id
   * @param userId the user id
   */
  protected void fireUserCallJoined(String callId,
                                    String providerType,
                                    String ownerId,
                                    String ownerType,
                                    String partId,
                                    String userId) {
    Set<UserCallListener> listeners = userListeners.get(userId);
    if (listeners != null) {
      for (UserCallListener listener : listeners) {
        listener.onPartJoined(callId, providerType, ownerId, ownerType, partId);
      }
    }
  }

  /**
   * Fire user call part leaved.
   *
   * @param callId the call id
   * @param providerType the provider type
   * @param ownerId the owner id
   * @param ownerType the owner type
   * @param partId the part id
   * @param userId the user id
   */
  protected void fireUserCallLeaved(String callId,
                                    String providerType,
                                    String ownerId,
                                    String ownerType,
                                    String partId,
                                    String userId) {
    Set<UserCallListener> listeners = userListeners.get(userId);
    if (listeners != null) {
      for (UserCallListener listener : listeners) {
        listener.onPartLeaved(callId, providerType, ownerId, ownerType, partId);
      }
    }
  }

  /**
   * Adds a provider plugin. This method is safe in runtime: if configured provider is not an instance of
   * {@link CallProvider} then it will log a warning and let server continue the start.
   *
   * @param plugin the plugin
   */
  public void addPlugin(ComponentPlugin plugin) {
    Class<CallProvider> pclass = CallProvider.class;
    if (pclass.isAssignableFrom(plugin.getClass())) {
      addProvider(pclass.cast(plugin));
    } else {
      LOG.warn("Web Conferencing provider plugin is not an instance of " + pclass.getName() + ". Skipped plugin: " + plugin);
    }
  }

  /**
   * Adds the provider.
   *
   * @param provider the provider
   */
  public void addProvider(CallProvider provider) {
    for (String type : provider.getSupportedTypes()) {
      CallProvider existing = providers.putIfAbsent(type, provider);
      if (existing != null) {
        LOG.warn("Web Conferencing provider type '" + existing.getType() + "' already registered. Skipped plugin: " + provider);
      }
    }
  }

  /**
   * Check invite.
   *
   * @param callId the call id
   * @param inviteId the invite id
   * @param identity the identity
   * @return true, if successful
   * @throws Exception the exception
   */
  public boolean checkInvite(String callId, String inviteId, String identity) throws Exception {
    for (InviteEntity invite : inviteStorage.findCallInvites(callId)) {
      if (invite.getInvitationId().equals(inviteId)) {
        if (invite.getIdentity().equals(ALL_USERS)) {
          return true;
        }
        if (USER.equals(invite.getIdentityType()) && invite.getIdentity().equals(identity)) {
          return true;
        }
        if (GROUP.equals(invite.getIdentityType())) {
          Collection<Membership> membersips = organization.getMembershipHandler()
                                                          .findMembershipsByUserAndGroup(identity, invite.getIdentity());
          return !membersips.isEmpty();
        }
      }
    }
    return false;
  }

  /**
   * Gets the provider.
   *
   * @param type the type
   * @return the provider
   */
  public CallProvider getProvider(String type) {
    CallProvider p = providers.get(type);
    if (p != null) {
      try {
        // Apply saved configurations (via Admin UI etc)
        CallProviderConfiguration conf = readProviderConfig(p.getType());
        if (conf != null) {
          p.setActive(conf.isActive());
        } else {
          p.setActive(true);
        }
      } catch (Exception e) {
        LOG.warn("Error reading provider configuration " + p.getType(), e);
        p.setActive(true);
      }
    }
    return p;
  }

  /**
   * Gets the provider configurations.
   *
   * @param locale the locale to apply to provider description, if <code>null</code> a default one will be
   *          used
   * @return the provider configurations
   */
  public Set<CallProviderConfiguration> getProviderConfigurations(Locale locale, String remoteId, boolean ignoreEnabled) {
    Set<CallProvider> allProviders = new LinkedHashSet<>();
    boolean isVideoConferenceEnabled = true;
    if (remoteId != null) {
      Space space = spaceService.getSpaceByPrettyName(remoteId);
      if (space!=null) {
        isVideoConferenceEnabled = isVideoConferenceEnabled(space.getId());
      }
    }
    // Collect all registered providers via configuration
    if (ignoreEnabled || isVideoConferenceEnabled) {
      allProviders.addAll(providers.values());
    }
    // Read configurations saved in storage for each of them
    Set<CallProviderConfiguration> allConfs = new LinkedHashSet<>();
    for (Iterator<CallProvider> piter = allProviders.iterator(); piter.hasNext();) {
      CallProvider p = piter.next();
      boolean addDefault = false;
      try {
        CallProviderConfiguration conf = readProviderConfig(p.getType());
        if (conf != null) {
          conf.setTitle(p.getTitle());
          conf.setDescription(p.getDescription(locale));
          conf.setLogEnabled(p.isLogEnabled());
          if (remoteId!=null) {
            conf.setConfigured(getProvider(conf.getType()).isConfiguredForIdentity(remoteId));
          }
          allConfs.add(conf);
        } else {
          addDefault = true;
        }
      } catch (Exception e) {
        LOG.warn("Error reading providers configuration " + p.getType(), e);
        addDefault = true; // this way we let read and re-save the erroneous config
      }
      if (addDefault) {
        CallProviderConfiguration defaultConf = CallProviderConfiguration.fromProvider(p, locale);
        allConfs.add(defaultConf);
      }
    }
    return allConfs;
  }

  /**
   * Gets the provider configurations.
   *
   * @return the provider configurations
   */
  public Set<CallProviderConfiguration> getProviderConfigurations() {
    return this.getProviderConfigurations(Locale.getDefault(), null, false);
  }

  /**
   * Gets the provider configuration.
   *
   * @param providerType the provider type
   * @param locale the locale to apply to provider description, if <code>null</code> a default one will be
   *          used
   * @return the provider configuration or <code>null</code> if provider not found
   */
  public CallProviderConfiguration getProviderConfiguration(String providerType, Locale locale) {
    CallProvider p = getProvider(providerType);
    if (p != null) {
      CallProviderConfiguration conf = readProviderConfig(p.getType());
      if (conf == null) {
        conf = CallProviderConfiguration.fromProvider(p, locale);
      } else {
        conf.setTitle(p.getTitle());
        conf.setDescription(p.getDescription(locale));
        conf.setLogEnabled(p.isLogEnabled());
      }
      return conf;
    }
    return null; // not found
  }

  /**
   * Save provider configuration.
   *
   * @param conf the configuration to save
   * @throws UnsupportedEncodingException if UTF8 not supported
   * @throws JSONException if cannot serialize to JSON
   */
  public void saveProviderConfiguration(CallProviderConfiguration conf,
                                        String spaceId) throws UnsupportedEncodingException,
                                                        JSONException,
                                                        ObjectNotFoundException {
    if (spaceId == null) {
      final String initialGlobalId = Scope.GLOBAL.getId();
      try {
        JSONObject json = providerConfigToJson(conf);
        String safeType = URLEncoder.encode(conf.getType(), "UTF-8");
        settingService.set(Context.GLOBAL, Scope.GLOBAL.id(PROVIDER_SCOPE_NAME), safeType, SettingValue.create(json.toString()));
      } finally {
        Scope.GLOBAL.id(initialGlobalId);
      }
    } else {
      requireProvider(conf.getType()).setConfiguredForIdentity(spaceId, conf.active);
    }
  }

  /**
   * Find groups and users.
   *
   * @param name the name
   * @return the list
   * @throws Exception the exception
   */
  public List<IdentityData> findGroupsAndUsers(String name) throws Exception {
    List<IdentityData> identitiesData = findUsers(name, MAX_RESULT_SIZE / 2);
    int remain = MAX_RESULT_SIZE - identitiesData.size();
    identitiesData.addAll(findGroups(name, remain));
    Collections.sort(identitiesData, new Comparator<IdentityData>() {
      public int compare(IdentityData s1, IdentityData s2) {
        return s1.getDisplayName().compareTo(s2.getDisplayName());
      }
    });
    return identitiesData;
  }

  /**
   * Find users.
   *
   * @param name the name
   * @param count the count
   * @return the list
   * @throws Exception the exception
   */
  protected List<IdentityData> findUsers(String name, int count) throws Exception {
    List<IdentityData> results = new ArrayList<>();
    ProfileFilter identityFilter = new ProfileFilter();
    identityFilter.setName(name);
    ListAccess<Identity> identitiesList = socialIdentityManager.getIdentitiesByProfileFilter(OrganizationIdentityProvider.NAME,
                                                                                             identityFilter,
                                                                                             false);
    int size = identitiesList.getSize() >= count ? count : identitiesList.getSize();
    if (size > 0) {
      Identity[] identities = identitiesList.load(0, size);
      for (Identity id : identities) {
        Profile profile = id.getProfile();
        String fullName = profile.getFullName();
        String userName = (String) profile.getProperty(Profile.USERNAME);
        String avatarUrl = profile.getAvatarUrl() != null ? profile.getAvatarUrl() : LinkProvider.PROFILE_DEFAULT_AVATAR_URL;
        results.add(new IdentityData(userName, fullName, USER, avatarUrl));
      }
    }
    return results;
  }

  /**
   * Find groups.
   *
   * @param name the name
   * @param count the count
   * @return the list
   * @throws Exception the exception
   */
  protected List<IdentityData> findGroups(String name, int count) throws Exception {
    List<IdentityData> results = new ArrayList<>();
    ListAccess<Group> groupsAccess = organization.getGroupHandler().findGroupsByKeyword(name);
    int size = groupsAccess.getSize() >= count ? count : groupsAccess.getSize();
    if (size > 0) {
      Group[] groups = groupsAccess.load(0, size);
      for (Group group : groups) {
        Space space = spaceService.getSpaceByGroupId(group.getId());
        if (space != null) {
          String avatarUrl = space.getAvatarUrl() != null ? space.getAvatarUrl() : LinkProvider.SPACE_DEFAULT_AVATAR_URL;
          results.add(new IdentityData(space.getGroupId(), space.getDisplayName(), GROUP, avatarUrl));
        } else {
          results.add(new IdentityData(group.getId(), group.getLabel(), GROUP, LinkProvider.SPACE_DEFAULT_AVATAR_URL));
        }
      }
    }
    return results;
  }

  /**
   * Upload recording of the call. The upload is bounded by
   * {@code exo.webconferencing.recording.uploadLimitMB} only, unlimited by
   * default, never by the platform's generic upload limit.
   *
   * @param uploadInfo the upload info
   * @param request the request
   * @throws UploadFileException the upload recording exception
   * @throws RepositoryException the repository exception
   */
  public void uploadFile(UploadFileInfo uploadInfo, HttpServletRequest request) throws UploadFileException, RepositoryException {
    final long opStart = System.currentTimeMillis();
    // final long opStart = System.currentTimeMillis();
    // Unguessable: the unlimited recording limit is registered under this id in
    // the platform's shared upload-limit map, which any upload can name
    String uploadId = UUID.randomUUID().toString();
    // The recording upload has its own limit, unlimited by default: the
    // platform's generic one refuses a long meeting's recording
    uploadService.addUploadLimit(uploadId, recordingUploadLimitMB);
    try {
      uploadService.createUploadResource(uploadId, request);
    } catch (FileUploadException e) {
      uploadService.removeUploadLimit(uploadId);
      LOG.error("Cannot create upload resource: " + e.getMessage());
      throw new UploadFileException("Cannot create upload resource", e);
    } catch (RuntimeException e) {
      uploadService.removeUploadLimit(uploadId);
      throw e;
    }
    UploadResource resource = uploadService.getUploadResource(uploadId);
    CallInfo call = null;
    try {
      call = getCall(uploadInfo.getCallId());
      if (resource.getStatus() == UploadResource.UPLOADED_STATUS) {
        final String uploadingUser = uploadInfo.getUser();
        String owner = null;
        // Owner is user if it's not a space, otherwise use space identity
        if (!uploadInfo.getType().equals(OWNER_TYPE_SPACEEVENT) && !uploadInfo.getType().equals(OWNER_TYPE_SPACE) && !uploadInfo.getIdentity().equals(uploadingUser)) {
          owner = uploadingUser;
        } else {
          owner = uploadInfo.getIdentity();
        }
        Node rootNode = getRootFolderNode(owner, uploadInfo.getType());
        // If it's 1-1 or chat-room call, we pass participants to share the file.
        // Otherwise we just upload to the space docs
        if (uploadInfo.getType().equals(OWNER_TYPE_CHATROOM) || uploadInfo.getType().equals(USER)) {
          saveFile(rootNode, resource, uploadingUser, uploadInfo.getParticipants(), call, uploadInfo);
        } else {
          saveFile(rootNode, resource, uploadingUser, null, call, uploadInfo);
        }
        broacastCallEvent(EVENT_CALL_RECORDED, call, uploadingUser, resource.getUploadedSize(),resource.getFileName(), uploadInfo, STATUS_OK);
        LOG.info(metricMessage(uploadingUser, call, OPERATION_CALL_RECORDED, STATUS_OK, System.currentTimeMillis() - opStart, null, resource.getUploadedSize()));
      } else {
        if (uploadService.isLimited(resource, resource.getEstimatedSize())) {
          UploadService.UploadLimit limitUpload = uploadService.getLimitForResource(resource);
          String limit = "";
          limit = " ("+limitUpload.getLimit() + " " + limitUpload.getUnit()+")";
          broacastCallEvent(EVENT_CALL_RECORDED, call, uploadInfo.getUser(), resource.getEstimatedSize(), null, uploadInfo, STATUS_NOT_OK);
          LOG.info(metricMessage(uploadInfo.getUser(),
                                 call,
                                 OPERATION_CALL_RECORDED,
                                 STATUS_NOT_OK,
                                 System.currentTimeMillis() - opStart,
                                 "Record size limit exceed the upload limit"+limit,
                                 resource.getEstimatedSize()));
          LOG.error("Failed while uploading the record : record size exceed the upload limit"+limit);
      } else {
          throw new UploadFileException("The file " + resource.getFileName() + " cannot be uploaded. Status: " + resource.getStatus());
        }
      }
    } catch (InvalidCallException e) {
      LOG.warn("Failed to build metric for " + OPERATION_CALL_RECORDED, e);
    } catch (Exception e) {
      broacastCallEvent(EVENT_CALL_RECORDED, call, uploadInfo.getUser(), resource.getEstimatedSize(), null, uploadInfo, STATUS_NOT_OK);
      LOG.info(metricMessage(uploadInfo.getUser(),
                             call,
                             OPERATION_CALL_RECORDED,
                             STATUS_NOT_OK,
                             System.currentTimeMillis() - opStart,
                             null,
                             resource.getEstimatedSize()));
      LOG.error("Failed while saving the uploaded file " + e.getMessage(), e);
    } finally {
      uploadService.removeUploadResource(uploadId);
      uploadService.removeUploadLimit(uploadId);
    }
  }

  /**
   * Save recording to JCR, stamped with the call it belongs to and titled
   * after it.
   *
   * @param parent the parent
   * @param resource the recording
   * @param user the user
   * @param shareToUsers the users to share file with
   * @param call the call recorded, or <code>null</code> when it could not be
   *          read
   * @param uploadInfo the upload info the upload token carries
   * @throws RepositoryException the repository exception
   * @throws UploadFileException the upload file exception
   */
  void saveFile(Node parent,
                UploadResource resource,
                String user,
                List<String> shareToUsers,
                CallInfo call,
                UploadFileInfo uploadInfo) throws RepositoryException, UploadFileException {
    if (parent == null) {
      throw new UploadFileException("Cannot save the file because parent node empty for user: " + user);
    }
    if (resource == null) {
      throw new UploadFileException("Cannot save the file because upload resources are empty for user: " + user);
    }
    if (user == null) {
      throw new UploadFileException("Cannot save the file because user is undefined");
    }
    // The thread's conversation state is the caller's: it is restored in the end
    ConversationState previousState = ConversationState.getCurrent();
    // Opened for the named user only, never taken from the thread's slot: the
    // provider logs in as the conversation state current when it opens the
    // session, so the state is set first
    SessionProvider userSessionProvider = null;
    try {
      ConversationState state;
      try {
        state = createState(user);
      } catch (Exception e) {
        LOG.error("Cannot set conversation state for user: " + user, e);
        throw new UploadFileException("Cannot set conversation state for user: " + user, e);
      }
      if (state == null) {
        throw new UploadFileException("Identity not found for user: " + user);
      }
      ConversationState.setCurrent(state);
      SessionProvider sessionProvider;
      if (isRecordedWithSystemRights(parent, user)) {
        sessionProvider = sessionProviders.getSystemSessionProvider(null);
      } else {
        userSessionProvider = new SessionProvider(state);
        sessionProvider = userSessionProvider;
      }
      writeRecording(parent, resource, user, shareToUsers, call, uploadInfo, sessionProvider);
    } finally {
      if (userSessionProvider != null) {
        userSessionProvider.close();
      }
      ConversationState.setCurrent(previousState);
    }
  }

  /**
   * Tells if a recording in the given folder is written with the system
   * session: the Documents folder of a space which the user is not a member of.
   *
   * @param parent the folder
   * @param user the user
   * @return true, if the system session is used
   * @throws RepositoryException the repository exception
   */
  private boolean isRecordedWithSystemRights(Node parent, String user) throws RepositoryException {
    if (parent.getPath().contains("Groups/spaces")) {
      Space space = spaceService.getSpaceByGroupId(parent.getPath().split("/Groups")[1].split("/Documents")[0]);
      // If user is not member of the space we use system session
      return space == null || !spaceService.isMember(space, user);
    }
    return false;
  }

  /**
   * Writes the recording with the given session provider.
   *
   * @param parent the parent
   * @param resource the recording
   * @param user the user
   * @param shareToUsers the users to share file with
   * @param call the call the recording belongs to
   * @param uploadInfo the upload info the upload token carries
   * @param sessionProvider the session provider to open the session with
   * @throws RepositoryException the repository exception
   * @throws UploadFileException the upload file exception
   */
  private void writeRecording(Node parent,
                              UploadResource resource,
                              String user,
                              List<String> shareToUsers,
                              CallInfo call,
                              UploadFileInfo uploadInfo,
                              SessionProvider sessionProvider) throws RepositoryException, UploadFileException {
    ManageableRepository repository = repositoryService.getCurrentRepository();
    Session session = sessionProvider.getSession(repository.getConfiguration().getDefaultWorkspaceName(), repository);
    Node folder = (Node) session.getItem(parent.getPath());
    Node recordingsFolder = getRecordingsFolder(folder);

    if (recordingsFolder != null) {
      Node fileNode = recordingsFolder.addNode(resource.getFileName(), "nt:file");
      if (!fileNode.hasProperty(EXO_TITLE_PROP)) {
        fileNode.addMixin(EXO_RSS_ENABLE_PROP);
      }
      fileNode.setProperty(EXO_TITLE_PROP, resource.getFileName());
      Node content = fileNode.addNode(JCR_CONTENT, NT_RESOURCE);
      try (FileInputStream fis = new FileInputStream(resource.getStoreLocation())) {
        content.setProperty(JCR_DATA, fis);
      } catch (IOException e) {
        LOG.error("Cannot set JCR_DATA to created node.", e.getMessage());
        throw new UploadFileException("Cannot set JCR_DATA for file node " + resource.getFileName());
      }
      content.setProperty(JCR_MIME_TYPE, resource.getMimeType());
      Calendar recordedDate = new GregorianCalendar();
      content.setProperty(JCR_LAST_MODIFIED_PROP, recordedDate);
      recordingStorage.stamp(fileNode,
                             uploadInfo.getCallId(),
                             call,
                             uploadInfo,
                             recordedDate,
                             Mp4DurationReader.readSeconds(resource.getStoreLocation()));
      folder.save();
      String perm = new StringBuilder(PermissionType.READ).append(",")
                                                          .append(PermissionType.ADD_NODE)
                                                          .append(",")
                                                          .append(PermissionType.SET_PROPERTY)
                                                          .append(",")
                                                          .append(PermissionType.REMOVE)
                                                          .toString();
      try {
        if (PermissionUtil.canChangePermission(fileNode)) {
          setUserPermission(fileNode, user, perm.split(","));
        }
      } catch (Exception e) {
        LOG.error("Cannot set user permission to file node.", e.getMessage());
      }
      // Share file to other users
      if (shareToUsers != null) {
        for (String participant : shareToUsers) {
          if (!participant.equals(user)) {
            shareRecordToUser(participant, fileNode, perm);
          }
        }
      }
    } else {
      throw new UploadFileException("Cannot get the node for recorings folder to upload the record (" + resource.getFileName()
          + ") for user:" + user);
    }
  }

  /**
   * Gets recordings folder (create if it's absent).
   *
   * @param folder the folder
   * @return the recordings folder
   * @throws RepositoryException the repository exception
   */
  private Node getRecordingsFolder(Node folder) throws RepositoryException {
    Node recordingsFolder = null;
    if (!folder.hasNode("recordings")) {
      recordingsFolder = addRecordingsFolder(folder);
    } else {
      recordingsFolder = folder.getNode("recordings");
      if (recordingsFolder.isNodeType("nt:unstructured") || recordingsFolder.isNodeType("nt:folder")) {
        recordingsFolder.addMixin("exo:recordingsFolder");
      } else {
        /*
         * try to add "recordings" node if any other node exists with the same name but
         * wrong type and handle errors
         */
        try {
          recordingsFolder = addRecordingsFolder(folder);
        } catch (Exception e) {
          LOG.warn("An error occured while adding the recordings folder when the 'recordings' node already exists", e);
        }
      }
    }
    return recordingsFolder;
  }

  /**
   * Add recordings folder node.
   *
   * @param folder the folder
   * @return the node
   */
  private Node addRecordingsFolder(Node folder) throws RepositoryException {
    Node recordingsFolder = folder.addNode("recordings", "nt:folder");
    recordingsFolder.setProperty("exo:title", "Recordings");
    recordingsFolder.addMixin("exo:recordingsFolder");
    return recordingsFolder;
  }

  /**
   * Gets private user node.
   *
   * @param sessionProvider the session provider
   * @param user the user
   * @return the private user node
   * @throws Exception the exception
   * @throws PathNotFoundException the path not found exception
   * @throws RepositoryException the repository exception
   */
  private Node getPrivateUserNode(SessionProvider sessionProvider,
                                  String user) throws Exception, PathNotFoundException, RepositoryException {
    String privateRelativePath = nodeCreator.getJcrPath("userPrivate");
    Node userNode = nodeCreator.getUserNode(sessionProvider, user);
    return userNode.getNode(privateRelativePath);
  }

  /**
   * Share to user records: a link in the user's private recordings folder,
   * titled as the recording is.
   *
   * @param user the user
   * @param recordNode the record node
   * @param perm the perm
   */
  private void shareRecordToUser(String user, Node recordNode, String perm) {
    Node userPrivateNode = null;
    try {
      SessionProvider sessionProvider = sessionProviders.getSystemSessionProvider(null);
      ManageableRepository repository = repositoryService.getCurrentRepository();
      Session session = sessionProvider.getSession(repository.getConfiguration().getDefaultWorkspaceName(), repository);
      // add symlink to destination user
      userPrivateNode = getPrivateUserNode(sessionProvider, user);
      Node recordingsFolder = getRecordingsFolder(userPrivateNode);
      if (recordNode.isNodeType(NodetypeConstant.EXO_SYMLINK))
        recordNode = linkManager.getTarget(recordNode);
      // Update permission
      String tempPerms = perm.toString();// Avoid ref back to UIFormSelectBox options
      if (!tempPerms.equals(PermissionType.READ))
        tempPerms = PermissionType.READ + "," + PermissionType.ADD_NODE + "," + PermissionType.SET_PROPERTY + ","
            + PermissionType.REMOVE;
      if (PermissionUtil.canChangePermission(recordNode)) {
        setUserPermission(recordNode, user, tempPerms.split(","));
      } else if (PermissionUtil.canRead(recordNode)) {
        SessionProvider systemSessionProvider = SessionProvider.createSystemProvider();
        Session systemSession = systemSessionProvider.getSession(session.getWorkspace().getName(), repository);
        Node _node = (Node) systemSession.getItem(recordNode.getPath());
        setUserPermission(_node, user, tempPerms.split(","));
      }
      recordNode.getSession().save();
      Node link = linkManager.createLink(recordingsFolder, recordNode);
      String nodeMimeType = org.exoplatform.wcm.ext.component.activity.listener.Utils.getMimeType(recordNode);
      link.addMixin(NodetypeConstant.MIX_FILE_TYPE);
      link.setProperty(NodetypeConstant.EXO_FILE_TYPE, nodeMimeType);
      if (!link.hasProperty(EXO_TITLE_PROP)) {
        link.addMixin(EXO_RSS_ENABLE_PROP);
      }
      link.setProperty(EXO_TITLE_PROP,
                       recordNode.hasProperty(EXO_TITLE_PROP) ? recordNode.getProperty(EXO_TITLE_PROP).getString()
                                                              : recordNode.getName());
      userPrivateNode.save();
    } catch (RepositoryException e) {
      if (LOG.isErrorEnabled()) {
        LOG.error(e.getMessage(), e);
      }
    } catch (Exception e) {
      if (LOG.isErrorEnabled()) {
        LOG.error(e.getMessage(), e);
      }
    }
  }

  /**
   * Grant view for parent folder when share a document We need grant assess right
   * for parent in case editing the shared documents
   * 
   * @param currentNode
   * @param username
   * @param permissions
   * @throws Exception
   */
  private void setUserPermission(Node currentNode, String username, String[] permissions) throws Exception {
    ExtendedNode node = (ExtendedNode) currentNode;
    if (node.canAddMixin(MIX_PRIVILEGEABLE)) {
      node.addMixin(MIX_PRIVILEGEABLE);
    }
    node.setPermission(username, permissions);
    node.save();
  }

  /**
   * Gets the root folder node.
   *
   * @param identity the identity
   * @param type the type
   * @return the root folder node
   * @throws RepositoryException the repository exception
   */
  Node getRootFolderNode(String identity, String type) throws RepositoryException {
    Node folderNode = null;
    ManageableRepository repository = repositoryService.getCurrentRepository();
    // TODO use the user session, not a system session
    SessionProvider sessionProvider = sessionProviders.getSystemSessionProvider(null);
    Session session = sessionProvider.getSession(repository.getConfiguration().getDefaultWorkspaceName(), repository);
    if (OWNER_TYPE_SPACE.equals(type)) {
      Node rootSpace = null;
      Space space = spaceService.getSpaceByPrettyName(identity);
      rootSpace = (Node) session.getItem(nodeCreator.getJcrPath(CMS_GROUPS_PATH) + space.getGroupId());
      folderNode = rootSpace.getNode(SPACE_DOCUMENTS_FOLDER);
    } else if (OWNER_TYPE_SPACEEVENT.equals(type)) {
      Identity hostIdentity = socialIdentityManager.getIdentity(identity);
      if (hostIdentity.isSpace()) {
        Space space = spaceService.getSpaceByPrettyName(hostIdentity.getRemoteId());
        if (space == null) {
          throw new RepositoryException("Cannot find the space hosting the event: " + hostIdentity.getRemoteId());
        }
        Node rootSpace = (Node) session.getItem(nodeCreator.getJcrPath(CMS_GROUPS_PATH) + space.getGroupId());
        folderNode = rootSpace.getNode(SPACE_DOCUMENTS_FOLDER);
      } else {
        // A user hosts the event (personal event): its private folder holds the recording
        folderNode = getUserPrivateFolderNode(sessionProvider, hostIdentity.getRemoteId());
      }
    } else {
      folderNode = getUserPrivateFolderNode(sessionProvider, identity);
    }
    return folderNode;
  }

  /**
   * Gets the private folder node of a user.
   *
   * @param sessionProvider the session provider
   * @param userName the user name
   * @return the user's private folder node
   * @throws RepositoryException the repository exception
   */
  private Node getUserPrivateFolderNode(SessionProvider sessionProvider, String userName) throws RepositoryException {
    String privateRelativePath = nodeCreator.getJcrPath("userPrivate");
    Node userNode = null;
    try {
      userNode = nodeCreator.getUserNode(sessionProvider, userName);
    } catch (Exception e) {
      LOG.error("Cannot find user node by id: " + userName, e.getMessage());
      throw new RepositoryException("Cannot find user node by id: " + userName, e);
    }
    return userNode.getNode(privateRelativePath);
  }

  /**
   * Creates the state.
   *
   * @param userId the user id
   * @return the conversation state
   */
  private ConversationState createState(String userId) {
    org.exoplatform.services.security.Identity userIdentity = userIdentity(userId);

    if (userIdentity != null) {
      ConversationState state = new ConversationState(userIdentity);
      // Keep subject as attribute in ConversationState.
      state.setAttribute(ConversationState.SUBJECT, userIdentity.getSubject());
      return state;
    }
    LOG.warn("User identity not found " + userId + " for setting conversation state");
    return null;
  }

  /**
   * Find or create user identity.
   *
   * @param userId the user id
   * @return the identity can be null if not found and cannot be created via
   *         current authenticator
   */
  protected org.exoplatform.services.security.Identity userIdentity(String userId) {
    org.exoplatform.services.security.Identity userIdentity = identityRegistry.getIdentity(userId);
    if (userIdentity == null) {
      // We create user identity by authenticator, but not register it in the
      // registry
      try {
        if (LOG.isDebugEnabled()) {
          LOG.debug("User identity not registered, trying to create it for: " + userId);
        }
        userIdentity = authenticator.createIdentity(userId);
      } catch (Exception e) {
        LOG.warn("Failed to create user identity: " + userId, e);
      }
    }
    return userIdentity;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void start() {
    if (secretKey == null) {
      prepareSecretKey();
    }

    // XXX we need reference SpaceService after the container start only, otherwise the servr startup fails
    this.spaceService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(SpaceService.class);

    // For a case when calls was active and server stopped, then calls wasn't marked as Stopped and need
    // remove them.
    LOG.info("Web Conferencing service started.");
    PortalContainer container = PortalContainer.getInstance();
    RequestLifeCycle.begin(container);
    try {
      int cleaned = deleteAllUserCalls();
      if (cleaned > 0) {
        LOG.info("Cleaned " + cleaned + " expired user calls.");
      }
      // In a cluster a started call may run on another server: the CometD service ends those no server holds
      if (!ExoContainer.hasProfile("cluster")) {
        initializeStartedCallsState();
      }
    } catch (Throwable e) {
      LOG.warn("Error cleaning calls from previous server execution", e);
    } finally {
      RequestLifeCycle.end();
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void stop() {
    missedCallTimer.shutdownNow();
  }

  /**
   * Gets how long, in seconds, a started call alerts its participants. Past it, a participant who neither
   * joined nor declined the call missed it.
   *
   * @return the incoming call timeout in seconds
   */
  public long getIncomingCallTimeout() {
    return incomingCallTimeout;
  }

  /**
   * Gets how long, in seconds, the leave of a call window whose connection to its call ended waits before it
   * applies, counted from when Cometd detected that end (its session expiry for a window that unloaded without a
   * word, about 10 seconds over WebSocket): a window reloaded that joins the call again meanwhile from a new
   * client, or a window reconnected that subscribed to the call again with the same client, keeps its user in the
   * call. <code>0</code> applies the leave once that end is detected.
   *
   * @return the leave grace time in seconds
   */
  public long getLeaveGraceTime() {
    return leaveGraceTime;
  }

  /**
   * Checks if is space member.
   *
   * @param userName the user name
   * @param spacePrettyName the space pretty name
   * @return true, if is space member
   */
  protected boolean isSpaceMember(String userName, String spacePrettyName) {
    return getSpaceMembers(spacePrettyName).contains(userName);
  }

  /**
   * Gets the space members.
   *
   * @param spacePrettyName the space pretty name
   * @return the space members
   */
  protected Set<String> getSpaceMembers(String spacePrettyName) {
    Space space = spaceService.getSpaceByPrettyName(spacePrettyName);
    Set<String> spaceMembers = new HashSet<String>();
    for (String sm : space.getMembers()) {
      spaceMembers.add(sm);
    }
    return spaceMembers;
  }

  /**
   * Json to provider config.
   *
   * @param json the json
   * @return the call provider configuration
   * @throws JSONException the JSON exception
   */
  protected CallProviderConfiguration jsonToProviderConfig(JSONObject json) throws JSONException {
    String type = json.getString("type");
    boolean active = json.getBoolean("active");

    CallProviderConfiguration conf = new CallProviderConfiguration();
    conf.setActive(active);
    conf.setType(type);

    return conf;
  }

  /**
   * Provider config to json.
   *
   * @param conf the conf
   * @return the JSON object
   * @throws JSONException the JSON exception
   */
  protected JSONObject providerConfigToJson(CallProviderConfiguration conf) throws JSONException {
    JSONObject json = new JSONObject();

    json.put("type", conf.getType());
    json.put("active", conf.isActive());

    return json;
  }

  /**
   * Read saved call provider configuration.
   *
   * @param type the type
   * @return the configuration
   */
  protected CallProviderConfiguration readProviderConfig(String type) {
    final String initialGlobalId = Scope.GLOBAL.getId();
    try {
      String safeType = URLEncoder.encode(type, "UTF-8");
      SettingValue<?> val = settingService.get(Context.GLOBAL, Scope.GLOBAL.id(PROVIDER_SCOPE_NAME), safeType);
      String str;
      if (val == null) {
        str="{\"active\":true,\"type\":\""+type+"\"}";
      } else {
        str = String.valueOf(val.getValue());
      }
      if (str.startsWith("{")) {
        // Assuming it's JSON
        CallProviderConfiguration conf = jsonToProviderConfig(new JSONObject(str));
        return conf;
      } else {
        LOG.warn("Cannot parse saved CallProviderConfiguration: " + str);
      }
    } catch (UnsupportedEncodingException e) {
      LOG.warn("UTF8 encoding required to read provider config", e);
    } catch (JSONException e) {
      LOG.warn("Error reading provider config", e);
    } finally {
      Scope.GLOBAL.id(initialGlobalId);
    }
    return null;
  }

  /**
   * Current user id.
   *
   * @return the string
   */
  protected String currentUserId() {
    ConversationState contextState = ConversationState.getCurrent();
    if (contextState != null) {
      return contextState.getIdentity().getUserId();
    }
    return null; // IdentityConstants.ANONIM
  }

  /**
   * Notify user call state changed.
   *
   * @param call the call
   * @param initiatorId the initiator id
   * @param state the state
   */
  protected void notifyUserCallStateChanged(CallInfo call, String initiatorId, String state) {
    for (UserInfo part : call.getParticipants()) {
      if (UserInfo.TYPE_NAME.equals(part.getType()) || GuestInfo.TYPE_NAME.equals(part.getType())) {
        // We notify to other part, and in case of deletion including to one who may caused the update
        // for a case if several user clients listening.
        if (initiatorId == null || !initiatorId.equals(part.getId()) || CallState.STOPPED.equals(state)) {
          fireUserCallStateChanged(part.getId(),
                                   call.getId(),
                                   call.getProviderType(),
                                   state,
                                   call.getOwner().getId(),
                                   call.getOwner().getType());
        }
      }
    }
  }

  // ******* Call storage ******

  /**
   * Read call entity.
   *
   * @param savedCall the saved call
   * @param withParticipants the with participants
   * @return the call info
   * @throws CallSettingsException if call entry has wrong settings (Chat room call
   *           title too long or has bad value)
   * @throws IdentityStateException if error reading call owner or participant
   * @throws CallOwnerException if call owner is of wrong type or cannot be found (as an identity)
   */
  protected CallInfo readCallEntity(CallEntity savedCall, boolean withParticipants) throws CallSettingsException,
          IdentityStateException,
          CallOwnerException {
    if (savedCall == null) {
      return null;
    }
    String callId = savedCall.getId();
    IdentityInfo owner;
    String ownerId = savedCall.getOwnerId();
    List<ParticipantEntity> savedParticipants = null;
    if (OWNER_TYPE_CHATROOM.equals(savedCall.getOwnerType())) {
      String settings = savedCall.getSettings(); // we expect JSON here
      try {
        JSONObject json = new JSONObject(settings);
        String roomTitle = json.optString("roomTitle");
        if (roomTitle != null && roomTitle.length() > 0) {
          // XXX In case of chat room we read participants storage ahead (see below code on withParticipants=true)
          // This could be improved by reviewing and separating logic of participants/origins
          savedParticipants = participantsStorage.findCallParts(callId);
          // Filter only room members without guests which aren't actual room members here
          String[] members = savedParticipants.stream()
                  .filter(p -> !GuestInfo.TYPE_NAME.equals(p.getType()))
                  .map(p -> p.getId())
                  .toArray(String[]::new);
          if (members.length == 0) {
            // A room created without starting it has no participant row yet:
            // txCreateCall() only syncs members and participants of a group call
            // created already started, and addCall() builds the owner with empty
            // members otherwise. Reading its members back from those same rows
            // therefore returns nobody, and the one who opened the room is
            // refused entry to it. Falling back to the origins is what the space
            // event branch below already does, and the note it carries — that
            // origins would be useful for all types of calls — is exactly this
            // case.
            members = originsStorage.findCallOrigins(callId, OWNER_TYPE_USER)
                    .stream()
                    .map(o -> o.getId())
                    .toArray(String[]::new);
          }
          owner = roomInfo(ownerId, roomTitle, members, callId);
        } else {
          LOG.warn("Saved call doesn't have room settings: '" + settings + "'");
          throw new CallSettingsException("Saved call doesn't have room settings");
        }
      } catch (JSONException e) {
        LOG.warn("Saved call has wrong room settings format (bad JSON syntax): '" + settings + "'", e);
        throw new CallSettingsException("Saved call has wrong room settings format", e);
      }
    } else if (OWNER_TYPE_SPACEEVENT.equals(savedCall.getOwnerType())) {
      // XXX We work with origins only for space events for the moment, but the origins would be useful for all types of calls.
      String[] eventParticipants = originsStorage.findCallOrigins(callId, OWNER_TYPE_USER)
              .stream()
              .map(p -> p.getId())
              .toArray(String[]::new);
      String[] eventSpaces = originsStorage.findCallOrigins(callId, OWNER_TYPE_SPACE)
              .stream()
              .map(p -> p.getId())
              .toArray(String[]::new);
      owner = spaceEventInfo(ownerId, callId, eventParticipants, eventSpaces);
    } else if (OWNER_TYPE_SPACE.equals(savedCall.getOwnerType())) {
      owner = spaceInfo(ownerId, callId);
    } else if (OWNER_TYPE_USER.equals(savedCall.getOwnerType())) {
      owner = userInfo(ownerId);
    } else {
      throw new CallOwnerException("Unexpected call owner type: " + savedCall.getOwnerType() + " for " + ownerId);
    }
    if (owner == null) {
      LOG.warn("Call owner cannot be found: " + ownerId + " of call " + callId);
      try {
        // delete the call if it's owner is not recognized (renamed space can be a reason)
        LOG.info("Proceed to delete call: {}", callId);
        deleteCall(callId);
      } catch (StorageException e) {
        LOG.error("Error while deleting call: {}", callId);
      }
      return null;
    }
    CallInfo call = new CallInfo(callId, savedCall.getTitle(), owner, savedCall.getProviderType());
    call.setState(savedCall.getState());
    call.setLastDate(savedCall.getLastDate());
    call.setStartDate(savedCall.getStartDate());
    call.setEndDate(savedCall.getEndDate());
    call.setCallerId(savedCall.getCallerId());
    try {
      String inviteId = getInviteId(callId);
      if (inviteId != null) {
        call.setInviteId(inviteId);
      } else {
        // This should not happen in normal circumstances as invite will be
        // created within the call or on call start,
        // see also txCreateCall(), txUpdateCallAndParticipants()
        if (CallState.STARTED.equals(call.getState())) {
          LOG.warn("Cannot find inviteId for started call {}", callId);
        } else if (LOG.isDebugEnabled()) {
          LOG.debug("An inviteId not found for call {}", callId);
        }
      }
    } catch (StorageException e) {
      LOG.warn("Cannot get inviteId for call {} : {}", callId, e.getMessage());
    }

    if (withParticipants) {
      if (savedParticipants == null) {
        savedParticipants = participantsStorage.findCallParts(callId);
      } // otherwise reuse room's participants
      // 1) read actually added participants for call already or being running with their current states from DB
      // this way we add the ones who exist also in the origins with their actual state (e.g. JOINED for those who are already in the call).
      for (ParticipantEntity p : savedParticipants) {
        if (UserInfo.TYPE_NAME.equals(p.getType()) || GuestInfo.TYPE_NAME.equals(p.getType())) {
          UserInfo user = userInfo(p.getId());
          if (user == null) {
            // external guest or undefined participant
            user = GuestInfo.TYPE_NAME.equals(p.getType()) ? new GuestInfo(p.getId())
                    : new ParticipantInfo(savedCall.getProviderType(), p.getId());
          } else if (GuestInfo.TYPE_NAME.equals(user.getType())) {
            // eXo user as guest
            user = new GuestInfo(user);
          }
          user.setState(p.getState());
          user.setClientId(p.getClientId());
          call.addParticipant(user);
        } else {
          LOG.warn("Non user participant skipped for call " + savedCall.getId() + ": " + p.getId() + " (" + p.getType() + ")");
        }
      }
      // 2) resolve allowed participants from call origins (actual for space event calls)
      if (savedCall.isGroup()) {
        // Resolve actual participants from the owner members with LEAVED state (members may come from the origins above)
        Set<UserInfo> members = new HashSet<>(GroupInfo.class.cast(owner).getMembers().values());
        members.stream().forEach(m -> m.setState(UserState.LEAVED));
        call.addParticipants(members);
      } // Otherwise it's 1-1 call and its participants already added in createCall() if start parameter was set to true
    }
    return call;
  }

  /**
   * Gets the invite id.
   *
   * @param callId the call id
   * @return the invite id
   * @throws StorageException the storage exception
   */
  protected String getInviteId(String callId) throws StorageException {
    try {
      List<InviteEntity> invites = inviteStorage.findCallInvites(callId);
      if (!invites.isEmpty()) {
        // Assume inviationId is the same for all invites in this call.
        return invites.get(0).getInvitationId();
      }
      return createInvite(callId);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error getting invite Id for call " + callId, e);
    }
  }

  /**
   * Create invite with given identity, type and ID.
   *
   * @param callId the call ID
   * @param identity the identity
   * @param type the type
   * @param inviteId the invite ID
   * @return the invite ID
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  private void createInvite(String callId, String identity, String type, String inviteId) throws IllegalArgumentException,
                                                             IllegalStateException,
                                                             PersistenceException {
    inviteStorage.create(new InviteEntity(callId, identity, type, inviteId));
  }
  
  /**
   * Creates a new invite ID (of group type for all users) for the call.
   *
   * @param callId the call id
   * @return the string with new invite ID
   */
  private String createInvite(String callId) {
    String inviteId = codec.encode(callId);
    if (inviteId.length()>32) {
      inviteId = inviteId.substring(0, 32);
    }
    byte[] inviteIdBytes = Base64.getDecoder().decode(inviteId);
    inviteId = Base64.getUrlEncoder().withoutPadding().encodeToString(inviteIdBytes);

    createInvite(callId, ALL_USERS, GROUP, inviteId);
    return inviteId;
  }

  /**
   * Creates the call entity.
   *
   * @param call the call
   * @return the call entity
   * @throws CallSettingsException if call entry has wrong settings (chat room title)
   */
  protected CallEntity createCallEntity(CallInfo call) throws CallSettingsException {
    CallEntity entity = new CallEntity();
    // set ID (PK in DB) only for a new call entity
    entity.setId(call.getId());
    syncCallEntity(call, entity);
    return entity;
  }

  /**
   * Update call entity from given CallInfo instance.
   *
   * @param call the call
   * @param entity the entity
   * @throws CallSettingsException if call entry has wrong settings (room title)
   */
  protected void syncCallEntity(CallInfo call, CallEntity entity) throws CallSettingsException {
    if (call != null) {
      entity.setProviderType(call.getProviderType());
      entity.setTitle(call.getTitle());
      IdentityInfo owner = call.getOwner();
      entity.setOwnerId(owner.getId());
      entity.setOwnerType(owner.getType());
      entity.setState(call.getState());
      entity.setLastDate(call.getLastDate());
      entity.setStartDate(call.getStartDate());
      entity.setEndDate(call.getEndDate());
      entity.setCallerId(call.getCallerId());

      if (OWNER_TYPE_CHATROOM.equals(owner.getType())) {
        entity.setIsGroup(true);
        entity.setIsUser(false);
        RoomInfo room = RoomInfo.class.cast(owner);
        try {
          JSONObject json = new JSONObject();
          json.put("roomTitle", room.getTitle());
          String settings = json.toString();
          if (isValidData(settings)) {
            entity.setSettings(settings);
          } else {
            LOG.warn("Call settings too long: '" + settings + "'. Max value is " + DATA_MAX_LENGTH + " bytes in UTF8 encoding.");
            throw new CallSettingsException("Call settings too long (room title)");
          }
        } catch (UnsupportedEncodingException e) {
          throw new CallSettingsException("Cannot save call settings (UTF8 encoding required)", e);
        } catch (JSONException e) {
          throw new CallSettingsException("Cannot save call settings (title should be a text)", e);
        }
      } else if (OWNER_TYPE_SPACEEVENT.equals(owner.getType())) {
        entity.setIsGroup(true);
        entity.setIsUser(false);
      } else if (OWNER_TYPE_SPACE.equals(owner.getType())) {
        entity.setIsGroup(true);
        entity.setIsUser(false);
      } else {
        entity.setIsGroup(false);
        entity.setIsUser(true);
      }
    } else {
      throw new NullPointerException("Call info is null");
    }
  }

  /**
   * Creates the participant entity.
   *
   * @param callId the call id
   * @param user the user
   * @return the participant entity
   */
  protected ParticipantEntity createParticipantEntity(String callId, UserInfo user) {
    ParticipantEntity part = new ParticipantEntity();
    part.setId(user.getId());
    part.setCallId(callId);
    part.setType(user.getType());
    part.setState(user.getState());
    part.setClientId(user.getClientId());
    return part;
  }
  
  /**
   * Creates the origin entity.
   *
   * @param callId the call id
   * @param origin the origin
   * @return the origin entity
   */
  protected OriginEntity createOriginEntity(String callId, OriginInfo origin) {
    OriginEntity orig = new OriginEntity();
    orig.setId(origin.getId());
    orig.setCallId(callId);
    orig.setType(origin.getType());
    //orig.setState(origin.getState()); // TODO we don't work with origin's state currently
    return orig;
  }

  /**
   * Find cause exception of given type.
   *
   * @param <C> the generic type
   * @param pe the pe
   * @param causeClass the cause class
   * @return the c
   */
  protected <C extends SQLException> C exceptionCause(PersistenceException pe, Class<C> causeClass) {
    Throwable e = pe;
    do {
      if (e != null && causeClass.isAssignableFrom(e.getClass())) {
        return causeClass.cast(e);
      } else {
        Throwable c = e.getCause();
        e = c != null && c != e ? c : null;
      }
    } while (e != null);

    return null;
  }

  // >>>>>>> Call storage: ExoTransactional managed

  /**
   * Creates the call in a single transaction.
   *
   * @param call the call
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException if persistence exception happen
   * @throws CallSettingsException if call entry has wrong settings (chat room title)
   * @see ExoTransactional
   */
  @ExoTransactional
  protected void txCreateCall(CallInfo call) throws IllegalArgumentException,
                                             IllegalStateException,
                                             PersistenceException,
                                             CallSettingsException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txCreateCall: " + call.getId());
    }
    callStorage.create(createCallEntity(call));
    String callId = call.getId();
    if (call.getOwner().isGroup()) {
      // For starting (on creation) group call we need sync (and save) its
      // members and parties immediately
      if (CallState.STARTED.equals(call.getState())) {
        txSyncMembersAndParticipants(call);
      }
    } else {
      // For 1-1 call we save its parties from the beginning
      for (UserInfo p : call.getParticipants()) {
        participantsStorage.create(createParticipantEntity(callId, p));
      }
    }
    for (OriginInfo o : call.getOrigins()) {
      originsStorage.create(createOriginEntity(callId, o));
    }
    CallProvider provider = getProvider(call.providerType);
    if (provider != null && provider.canInvite()) {
      // Check if invitation for this call exist
      List<InviteEntity> invites = inviteStorage.findCallInvites(callId);
      if (invites.isEmpty()) {
        call.setInviteId(createInvite(callId));
      }
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txCreateCall: " + call.getId());
    }
  }

  /**
   * Tx add participant.
   *
   * @param callId the call id
   * @param participant the participant
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected void txAddParticipant(String callId, UserInfo participant) throws IllegalArgumentException,
                                                                       IllegalStateException,
                                                                       PersistenceException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txAddParticipant: " + participant.getId() + "@" + callId);
    }
    addParticipant(callId, participant);
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txAddParticipant: " + participant.getId() + "@" + callId);
    }
  }
  
  private void addParticipant(String callId, UserInfo participant) throws IllegalArgumentException,
                                                                   IllegalStateException,
                                                                   PersistenceException {
    if (participantsStorage.find(new ParticipantId(participant.getId(), callId)) == null) {
      participantsStorage.create(createParticipantEntity(callId, participant));
    } else {
      LOG.warn("Cannot add participant with id {} for call {}. Participant already exists", participant.getId(), callId);
    }
  }

  /**
   * Save call. For use in {@link #updateCall(CallInfo)} and
   * {@link #updateCallAndParticipant(CallInfo, UserInfo)}.
   *
   * @param call the call
   * @throws CallNotFoundException if call not found
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws CallSettingsException if call entry has wrong settings (room call title)
   */
  private void saveCall(CallInfo call) throws CallNotFoundException,
                                       IllegalArgumentException,
                                       IllegalStateException,
                                       PersistenceException,
                                       CallSettingsException {
    CallEntity entity = callStorage.find(call.getId());
    if (entity != null) {
      syncCallEntity(call, entity);
      callStorage.update(entity);
    } else {
      throw new CallNotFoundException("Call not found: " + call.getId());
    }
  }
  
  /**
   * Tx stop call.
   *
   * @param call the call
   * @param remove the remove
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected void txStopCall(CallInfo call, boolean remove) throws IllegalArgumentException, IllegalStateException, PersistenceException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txStopCall: " + call.getId());
    }
    // Delete or update in single tx
    call.setState(CallState.STOPPED);
    if (remove) {
      // Delete the call with all its parties/origins/invitations
      txDeleteCall(call.getId());
      // Call removal cancels all invitation - reflect this 
      call.setInviteId(null);
    } else {
      // we don't update each participant with LEAVED state here as the call state already shows this,
      // see also startCall()
      try {
        saveCall(call);
        // Remove all invitations and existing guests at the end of call stop
        removeInvites(call.getId());
        call.setInviteId(null);
        removeGuests(call);
      } catch (CallNotFoundException | CallSettingsException e) {
        LOG.warn("Failed to save stopped call: " + call.getId(), e);
      }
    }
    call.setInviteId(null);
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txStopCall: " + call.getId());
    }
  }

  /**
   * Update existing call (mark it started, stopped etc) in a single transaction.
   *
   * @param call the call
   * @throws CallNotFoundException if call not found in storage
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws CallSettingsException if call entry has wrong settings (room call title)
   */
  @ExoTransactional
  protected void txUpdateCall(CallInfo call) throws CallNotFoundException,
                                             IllegalArgumentException,
                                             IllegalStateException,
                                             PersistenceException,
                                             CallSettingsException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateCall: " + call.getId());
    }
    saveCall(call);
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateCall: " + call.getId());
    }
  }

  /**
   * Tx update invites.
   *
   * @param callId the id
   * @param identities the identities
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected void txUpdateInvites(String callId, List<InvitedIdentity> identities) throws IllegalArgumentException,
                                                                                  IllegalStateException,
                                                                                  PersistenceException {
    // INFO This method doesn't used as for Jan of 2021.
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateInvites: " + callId);
    }
    identities = identities.stream().distinct().collect(Collectors.toList());
    List<InviteEntity> invites = inviteStorage.findCallInvites(callId);
    String inviteId = !invites.isEmpty() ? invites.get(0).getInvitationId() : RandomStringUtils.randomAlphabetic(12);
    for (InviteEntity invite : invites) {
      inviteStorage.delete(invite);
    }
    for (InvitedIdentity identity : identities) {
      // TODO: add check GROUP/USER in org service
      createInvite(callId, identity.getIdentity(), identity.getType(), inviteId);
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateInvites: " + callId);
    }
  }

  /**
   * Save participant, for use in {@link #updateParticipant(String, UserInfo)} and
   * {@link #updateCallAndParticipant(CallInfo, UserInfo)}.
   *
   * @param callId the call id
   * @param user the participant user
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws ParticipantNotFoundException if participant not found in storage
   */
  private void saveParticipant(String callId, UserInfo user) throws IllegalArgumentException,
                                                                    IllegalStateException,
                                                                    PersistenceException,
                                                                    ParticipantNotFoundException {
    // Update participant
    ParticipantEntity part = participantsStorage.find(new ParticipantId(user.getId(), callId));
    if (part != null) {
      part.setState(user.getState());
      part.setClientId(user.getClientId());
      participantsStorage.update(part);
    } else {
      throw new ParticipantNotFoundException("Call participant " + user.getId() + " not found for " + callId);
    }
  }

  /**
   * Update call participant (for joined or leaved state) in a single transaction.
   *
   * @param callId the call id
   * @param participant the participant
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws ParticipantNotFoundException if call participant not found in storage
   */
  @ExoTransactional
  protected void txUpdateParticipant(String callId, UserInfo participant) throws IllegalArgumentException,
                                                                          IllegalStateException,
                                                                          PersistenceException,
                                                                          ParticipantNotFoundException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateParticipant: " + participant.getId() + "@" + callId);
    }
    saveParticipant(callId, participant);
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateParticipant: " + participant.getId() + "@" + callId);
    }
  }
  
  /**
   * Sync group members and participants.
   *
   * @param call the call
   */
  @ExoTransactional
  protected void txSyncMembersAndParticipants(CallInfo call) {
    if (call.getOwner().isGroup()) {
      // When call starts we need the following (should be similar to startCall()): 
      // resolve origins (parts, owner's members and groups/spaces) to actual
      // participants - read the origins and use them all as call's new
      // participants (replace all existing in the DB).
      if (LOG.isDebugEnabled()) {
        LOG.debug(">> txSyncMembersAndParticipants: " + call.getId());
      }
      // Take a snapshot of current members of the group (an event call should include all related users already).
      Set<UserInfo> members = new LinkedHashSet<>(GroupInfo.class.cast(call.getOwner()).getMembers().values());
      Set<UserInfo> participants = call.getParticipants();
      // 1) Ensure participants contain only members (excluding existing external guests)
      Set<UserInfo> deleteParties = new LinkedHashSet<>(participants); // we need a copy of the set as it will be modified below
      // Filter current parties (remove users already in group members), to remove not members next
      deleteParties.removeAll(members);
      for (UserInfo p : deleteParties) {
        if (!GuestInfo.TYPE_NAME.equals(p.getType())) {
          // Remove this part as it's not a member of the group
          ParticipantEntity entity = participantsStorage.find(new ParticipantId(p.getId(), call.getId()));
          if (entity != null) {
            participantsStorage.delete(entity);
          }          
          call.removeParticipant(p);
        } // Otherwise, it's a guest - should be removed explicitly
      }
      // 2) Ensure all members are participants as well
      // Filter current members (remove ones not already in parties), to add members not yet participating the call
      members.removeAll(participants);
      for (UserInfo m : members) {
        // save only not already existing
        ParticipantEntity entity = participantsStorage.find(new ParticipantId(m.getId(), call.getId()));
        if (entity == null) {
          participantsStorage.create(createParticipantEntity(call.getId(), m));
        }
        call.addParticipant(m); // add also to the actual parties
      }
      if (LOG.isDebugEnabled()) {
        LOG.debug("<< txSyncMembersAndParticipants: " + call.getId());
      }
    }
  }

  /**
   * Remove all call guests.
   *
   * @param call the call
   */
  private void removeGuests(CallInfo call) {
    List<ParticipantEntity> participants = participantsStorage.findCallParts(call.getId());
    participants.stream().filter(part -> part.getType().equals(GuestInfo.TYPE_NAME)).forEach(g -> {
      participantsStorage.delete(g);
      call.removeParticipant(new GuestInfo(g.getId()));
    });
  }
  
  /**
   * Remove call participant.
   *
   * @param callId the call id
   * @param partId the participant id
   * @throws ParticipantNotFoundException if participant not found
   */
  @ExoTransactional
  protected void txRemoveParticipant(String callId, String partId) throws ParticipantNotFoundException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txRemoveParticipant: " + partId + "@" + callId);
    }
    ParticipantEntity entity = participantsStorage.find(new ParticipantId(partId, callId));
    if (entity != null) {
      participantsStorage.delete(entity);
    } else {
      throw new ParticipantNotFoundException("Call participant " + partId + " not found for " + callId);
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txRemoveParticipant: " + partId + "@" + callId);
    }
  }

  /**
   * Removes the invites in DB.
   *
   * @param callId the call id
   */
  private void removeInvites(String callId) {
    List<InviteEntity> savedInvites = inviteStorage.findCallInvites(callId);
    for (InviteEntity i : savedInvites) {
      inviteStorage.delete(i);
    }
  }

  /**
   * Update call and all its participants in a single transaction.
   *
   * @param call the call
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws CallNotFoundException if call or its participants not found in storage
   * @throws CallSettingsException if call entry has wrong settings (room call title)
   * @throws ParticipantNotFoundException if call participant not found in storage
   */
  @ExoTransactional
  protected void txUpdateCallAndParticipants(CallInfo call) throws IllegalArgumentException,
                                                            IllegalStateException,
                                                            PersistenceException,
                                                            CallNotFoundException,
                                                            CallSettingsException,
                                                            ParticipantNotFoundException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateCallAndParticipants: " + call.getId());
    }
    // Update call
    saveCall(call);
    if (CallState.STARTED.equals(call.getState()) && call.getInviteId() == null) {
      // If it's started call - generate a new invite ID
      call.setInviteId(createInvite(call.getId()));
    }
    // Update participants
    String callId = call.getId();
    for (UserInfo p : call.getParticipants()) {
      try {
        saveParticipant(callId, p);
      } catch(ParticipantNotFoundException e) {
        // Check if this participant not from group's origins
        if (call.getOwner().isGroup() && GroupInfo.class.cast(call.getOwner()).getMembers().keySet().contains(p.getId())) {
          addParticipant(callId, p);
        } else {
          throw new ParticipantNotFoundException("Cannot update the call with not allowed participant: " + p.getId() 
                                                 + ", call: " + callId, e);
        }
      }
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateCallAndParticipants: " + call.getId());
    }
  }

  /**
   * Tx update call and its origins.
   *
   * @param call the call
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   * @throws CallNotFoundException the call not found exception
   * @throws CallSettingsException the call settings exception
   * @throws ParticipantNotFoundException the participant not found exception
   */
  @ExoTransactional
  protected void txUpdateCallAndOrigins(CallInfo call) throws IllegalArgumentException,
                                                       IllegalStateException,
                                                       PersistenceException,
                                                       CallNotFoundException,
                                                       CallSettingsException,
                                                       ParticipantNotFoundException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateCallAndOrigins: " + call.getId());
    }
    // Update call
    saveCall(call);
    String callId = call.getId();
    // Update all origins of the call
    // Instead of deleting and adding the all, we figure out what actually
    // to add/remove to deal better with DB transactions and JPA caches state.
    List<OriginEntity> savedOrigins = Stream.concat(originsStorage.findCallOrigins(callId, OWNER_TYPE_USER).stream(),
                                                    originsStorage.findCallOrigins(callId, OWNER_TYPE_SPACE).stream())
                                            .collect(Collectors.toCollection(ArrayList::new));
    // Add newly added origins
    next: for (OriginInfo o : call.getOrigins()) {
      for (Iterator<OriginEntity> oiter = savedOrigins.iterator(); oiter.hasNext();) {
        OriginEntity oe = oiter.next();
        if (oe.getType().equals(o.getType()) && oe.getId().equals(o.getId())) {
          // This origin already exists - do nothing but remove from already
          // saved (see removal below)
          oiter.remove();
          continue next;
        }
      }
      originsStorage.create(createOriginEntity(callId, o));
    }
    // Remove not actual origins
    for (OriginEntity oe : savedOrigins) {
      originsStorage.delete(oe);
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateCallAndOrigins: " + call.getId());
    }
  }

  /**
   * Delete call within a transaction.
   *
   * @param id the call id
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected void txDeleteCall(String id) throws IllegalArgumentException, IllegalStateException, PersistenceException {
    CallEntity entity = callStorage.find(id);
    if (entity != null) {
      if (LOG.isDebugEnabled()) {
        LOG.debug(">> txDeleteCall: " + id);
      }
      callStorage.delete(entity);
      // Cancel all invitations on the call removal
      // NOTE: already existing guests will be removed by the DB's FK cascade 
      removeInvites(id);
      if (LOG.isDebugEnabled()) {
        LOG.debug("<< txDeleteCall: " + id);
      }
    }
  }

  /**
   * Tx update participants.
   *
   * @param call the call
   * @param participants the participants
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected void txUpdateParticipants(CallInfo call, List<UserInfo> participants) throws IllegalArgumentException,
                                                                                  IllegalStateException,
                                                                                  PersistenceException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txUpdateParticipants: " + call.getId());
    }
    if (participants != null && !participants.isEmpty()) {
      // Instead of deleting and adding the all, we figure out whom actually 
      // to add/remove to deal better with DB transactions from other requests (e.g. from client via CometD/REST).
      Set<String> partIds = participants.stream().map(UserInfo::getId).collect(Collectors.toSet());
      List<ParticipantEntity> savedParts = participantsStorage.findCallParts(call.getId());
      Set<String> savedPartIds = savedParts.stream().map(ParticipantEntity::getId).collect(Collectors.toSet());
      for (ParticipantEntity p : savedParts) {
        if (!partIds.contains(p.getId())) {
          participantsStorage.delete(p);
          savedPartIds.remove(p.getId());
        }
      }
      for (UserInfo p : participants) {
        if (!savedPartIds.contains(p.getId())) {
          participantsStorage.create(createParticipantEntity(call.getId(), p));
        }
        call.addParticipant(p); // just add a party as this call instance has not parts fetched from the DB (see caller method)
      }
    }
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txUpdateParticipants: " + call.getId());
    }
  }

  /**
   * Delete all user calls (not group ones) within a single transaction.
   *
   * @return number of deleted calls
   * @throws IllegalArgumentException the illegal argument exception
   * @throws IllegalStateException the illegal state exception
   * @throws PersistenceException the persistence exception
   */
  @ExoTransactional
  protected int txDeleteAllUserCalls() throws IllegalArgumentException, IllegalStateException, PersistenceException {
    if (LOG.isDebugEnabled()) {
      LOG.debug(">> txDeleteAllUserCalls");
    }
    int r = callStorage.deleteAllUsersCalls();
    if (LOG.isDebugEnabled()) {
      LOG.debug("<< txDeleteAllUserCalls: " + r);
    }
    return r;
  }
  
  
  /**
   * Clear JPA storage from stale/cached objects.
   *
   */
  @Deprecated
  protected void clearStorage() {
    //Clear storage session:
    // XXX It is REQUIRED stuff (actual when something were deleted above), otherwise
    // ExoTx/Hibernate will fail to enter into the transaction in createCall() with an exception:
    // jakarta.persistence.EntityExistsException: a different object with the same identifier value
    // was already associated with the session, e.g.:
    // [org.exoplatform.webconferencing.domain.ParticipantEntity#org.exoplatform.webconferencing.domain.ParticipantId@4aa63de3]
    try {
      //originsStorage.clear();
      //participantsStorage.clear();
      //inviteStorage.clear();
      callStorage.clear(); // it's single entity manager for all DAOs - clean it once 
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      LOG.warn("Call storage cleanup failed", e);
    }
  }

  /**
   * Delete call.
   *
   * @param id the id
   * @throws StorageException if storage error happens
   */
  protected void deleteCall(String id) throws StorageException {
    try {
      txDeleteCall(id);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error deleting call " + id, e);
    }
  }

  /**
   * Delete all user calls. This will not touch any group call. For use on server start to cleanup the
   * storage.
   *
   * @return number of deleted calls
   * @throws StorageException if storage error happens
   * 
   */
  protected int deleteAllUserCalls() throws StorageException {
    try {
      return txDeleteAllUserCalls();
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error deleting all user calls", e);
    }
  }

  /**
   * Update call and all its participants.
   *
   * @param call the call
   * @throws StorageException if storage exception happen
   * @throws ParticipantNotFoundException if call or its participants not found in storage
   * @throws CallSettingsException if call entry has wrong settings (room call title)
   * @throws CallNotFoundException if call not found in storage
   */
  protected void updateCallAndParticipants(CallInfo call) throws StorageException,
                                                          ParticipantNotFoundException,
                                                          CallSettingsException,
                                                          CallNotFoundException {
    try {
      txUpdateCallAndParticipants(call);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error updating call and participants: " + call.getId(), e);
    }
  }
  
  /**
   * Update call and its origins.
   *
   * @param call the call
   * @throws StorageException the storage exception
   * @throws ParticipantNotFoundException the participant not found exception
   * @throws CallSettingsException the call settings exception
   * @throws CallNotFoundException the call not found exception
   */
  protected void updateCallAndOrigins(CallInfo call) throws StorageException,
                                                          ParticipantNotFoundException,
                                                          CallSettingsException,
                                                          CallNotFoundException {
    try {
      txUpdateCallAndOrigins(call);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error updating call and origins: " + call.getId(), e);
    }
  }

  /**
   * Sync group members and participants.
   *
   * @param call the call
   * @throws StorageException the storage exception
   */
  protected void syncMembersAndParticipants(CallInfo call) throws StorageException {
    try {
      txSyncMembersAndParticipants(call);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error sync call members and participants: " + call.getId(), e);
    }
  }

  /**
   * Update call participant (for joined or leaved state) in a single transaction.
   *
   * @param callId the call id
   * @param participant the participant
   * @throws ParticipantNotFoundException if call participant not found in storage
   * @throws StorageException if storage exception happen
   */
  protected void updateParticipant(String callId, UserInfo participant) throws ParticipantNotFoundException, StorageException {
    try {
      txUpdateParticipant(callId, participant);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error updating participant " + participant.getId() + " of call " + callId, e);
    }
  }
  
  /**
   * Remove call participant (for leaved state) in a single transaction.
   *
   * @param callId the call id
   * @param participant the participant
   * @throws ParticipantNotFoundException if call participant not found in storage
   * @throws StorageException if storage exception happen
   */
  protected void removeParticipant(String callId, UserInfo participant) throws ParticipantNotFoundException, StorageException {
    try {
      txRemoveParticipant(callId, participant.getId());
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error removing participant " + participant.getId() + " from call " + callId, e);
    }
  }

  /**
   * Update existing call (mark it started, stopped etc).
   *
   * @param call the call
   * @throws CallNotFoundException if call not found in storage
   * @throws CallSettingsException if call entry has wrong settings (room call title)
   * @throws StorageException if storage exception happen
   */
  protected void updateCall(CallInfo call) throws CallNotFoundException, CallSettingsException, StorageException {
    // TODO this method not used currently but may be useful in future if need
    // update only a call entity (w/o its participants, origins or invites)
    try {
      txUpdateCall(call);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error updating call " + call.getId(), e);
    }
  }

  /**
   * Find call in storage by its ID.
   *
   * @param id the id
   * @param withParticipants also read participants from the DB
   * @return the call info
   * @throws IdentityStateException if error reading call owner or participant
   * @throws StorageException if persistent error happens
   * @throws CallSettingsException if call entry has wrong settings (Chat room call
   *           title too long or has bad value)
   * @throws CallOwnerException if call owner type of unknown type
   */
  protected CallInfo findCallById(String id, boolean withParticipants) throws IdentityStateException,
                                             StorageException,
                                             CallSettingsException,
                                             CallOwnerException {
    try {
      CallEntity savedCall = callStorage.find(id);
      return readCallEntity(savedCall, withParticipants);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading call " + id, e);
    }
  }

  /**
   * Find a call, owned by group with given ID, in calls storage.
   *
   * @param ownerId the owner id
   * @return the string or <code>null</code> if no call found
   * @throws StorageException the storage exception
   */
  protected String findGroupCallId(String ownerId) throws StorageException {
    // TODO it's not efficient read the whole entity when we need only an ID (or null)
    try {
      CallEntity savedCall = callStorage.findGroupCallByOwnerId(ownerId);
      if (savedCall != null) {
        return savedCall.getId();
      }
      return null;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading owner group call ID by " + ownerId, e);
    }
  }
  
  /**
   * Find a call, owned by a space with given ID, in calls storage.
   *
   * @param spaceId the owner id
   * @return the string or <code>null</code> if no call found
   * @throws StorageException the storage exception
   */
  protected String findSpaceCallId(String spaceId) throws StorageException {
    // TODO it's not efficient read the whole entity when we need only an ID (or null)
    try {
      CallEntity savedCall = callStorage.findGroupCallByOwnerTypeId(spaceId, OWNER_TYPE_SPACE);
      if (savedCall != null) {
        return savedCall.getId();
      }
      return null;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading space call ID by " + spaceId, e);
    }
  }
  
  /**
   * Find a call, owned by a space with given ID, in calls storage.
   *
   * @param roomId the room id
   * @return the string or <code>null</code> if no call found
   * @throws StorageException the storage exception
   */
  protected String findChatRoomCallId(String roomId) throws StorageException {
    // TODO it's not efficient read the whole entity when we need only an ID (or null)
    try {
      CallEntity savedCall = callStorage.findGroupCallByOwnerTypeId(roomId, OWNER_TYPE_CHATROOM);
      if (savedCall != null) {
        return savedCall.getId();
      }
      return null;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading chat room call ID by " + roomId, e);
    }
  }
  
  /**
   * Find last space event call id.
   *
   * @param ownerId the owner id
   * @return the string
   * @throws StorageException the storage exception
   */
  protected String findLastSpaceEventCallId(String ownerId) throws StorageException {
    // TODO it's not efficient read the whole entity when we need only an ID (or null)
    try {
      CallEntity savedCall = callStorage.findGroupCallByOwnerTypeId(ownerId, OWNER_TYPE_SPACEEVENT);
      if (savedCall != null) {
        return savedCall.getId();
      }
      return null;
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading space event call ID by " + ownerId, e);
    }
  }

  /**
   * Find user group calls in calls storage.
   *
   * @param userId the user id
   * @return the collection
   * @throws StorageException if persistence error happen
   */
  protected Collection<CallInfo> findUserGroupCalls(String userId) throws StorageException {
    try {
      List<CallEntity> savedCalls = callStorage.findUserGroupCalls(userId);
      List<CallInfo> calls = new ArrayList<>();
      for (CallEntity c : savedCalls) {
        try {
          CallInfo callEntity = readCallEntity(c, false);
          if (callEntity != null) {
            calls.add(callEntity);
          }
        } catch (CallInfoException | IdentityStateException e) {
          // In this context we can skip erroneous calls abd let user to know only about valid ones
          // IdentityStateException if error reading call participant
          // CallInfoException if call has wrong settings (type or room settings)
          LOG.warn("Error reading user group call: " + c.getId(), e);
        } catch (IllegalStateException e) {
          // Rethrown unless the call is a space event whose host space is gone:
          // that call cannot be shown, whatever the failure that surfaced it.
          boolean gone;
          try {
            gone = isSpaceEventHostGone(c);
          } catch (RuntimeException ex) {
            e.addSuppressed(ex);
            throw e;
          }
          if (!gone) {
            throw e;
          }
          LOG.debug("Skipped call {}: the space hosting its event does not exist anymore", c.getId());
        }
      }
      return Collections.unmodifiableCollection(calls);
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading user group calls by " + userId, e);
    }
  }

  /**
   * Tells whether a saved call is a space event call hosted by a space that
   * does not exist anymore. A call hosted by a user (a personal event) never is.
   *
   * @param savedCall the saved call
   * @return <code>true</code> when the host is a space identity whose space is not found
   */
  private boolean isSpaceEventHostGone(CallEntity savedCall) {
    if (!OWNER_TYPE_SPACEEVENT.equals(savedCall.getOwnerType())) {
      return false;
    }
    Identity hostIdentity = socialIdentityManager.getIdentity(savedCall.getOwnerId());
    return hostIdentity != null && hostIdentity.isSpace()
        && spaceService.getSpaceByPrettyName(hostIdentity.getRemoteId()) == null;
  }

  /**
   * Create the call in storage with all its participants. If such call (by ID) already exists a
   * {@link CallConflictException} will be raised.
   *
   * @param call the call info
   * @throws StorageException if storage exception happen
   * @throws CallConflictException the call conflicts with another (same ID) call
   * @throws CallSettingsException the call settings wrong (chat room title)
   */
  protected void createCall(CallInfo call) throws StorageException, CallConflictException, CallSettingsException {
    try {
      // Persist the call with all its participants
      txCreateCall(call);
    } catch (IllegalArgumentException | IllegalStateException e) {
      throw new StorageException("Error creating call " + call.getId(), e);
    } catch (PersistenceException pe) {
      // Check if it's not already existing call, inform user accordingly
      SQLIntegrityConstraintViolationException constEx = exceptionCause(pe, SQLIntegrityConstraintViolationException.class);
      if (constEx != null && constEx.getMessage().indexOf("PK_WBC_CALLID") >= 0) {
        CallEntity conflictedCallEntity = callStorage.find(call.getId());
        if (conflictedCallEntity != null) {
          // We can fail from here or return this already created, in second case we may return not
          // exactly what was originally requested (by data and participants).
          // Taking in account a check for existence in invalidateCall(), that should be used before this
          // method, we raise an error to the caller with details.
          if (CallState.STARTED.equals(call.getState())) {
            for (UserInfo savedPart : call.getParticipants()) {
              Set<UserCallListener> ulisteners = userListeners.get(savedPart.getId());
              if (ulisteners != null) {
                for (UserCallListener ul : ulisteners) {
                  if (savedPart.hasSameClientId(ul.getClientId())) {
                    // this part already joined and runs in the call
                    if (LOG.isDebugEnabled()) {
                      LOG.debug("Call already started and running: " + call.getId(), pe);
                    }
                    throw new CallConflictException("Call already started and running");
                  }
                }
              }
            }
            if (LOG.isDebugEnabled()) {
              LOG.debug("Call already started: " + call.getId(), pe);
            }
            throw new CallConflictException("Call already started");
          } else {
            if (LOG.isDebugEnabled()) {
              LOG.debug("Call already created with state " + conflictedCallEntity.getState() + ": " + call.getId(), pe);
            }
            throw new CallConflictException("Call already created");
          }
        } else {
          LOG.warn("Call ID already found but cannot read the call: " + call.getId(), pe);
          throw new CallConflictException("Call ID already found", pe);
        }
      } else {
        // We cannot create this call
        LOG.error("Error creating call: " + call.getId(), pe);
        throw new StorageException("Error creating call", pe);
      }
    }
  }

  /**
   * Tells whether a user may replace the stored call of an ID: there is none, it is in an erroneous state (a record
   * with a wrong owner or settings, which the creation removes), or the user is on it as a member, as
   * {@link #isOnCallAsMember(CallInfo, String)} tells, and may change it, as {@link #canChangeCall(CallInfo, String)} tells: a
   * guest of the call does not replace it, nor does an attendee of an event's call who may not change it. A call that the
   * store fails to read is replaced only when the caller says so: the creation of a call of the same ID reads it
   * again and removes nothing it cannot read, while the replacement of a group's previous call removes it.
   *
   * @param callId the call id
   * @param userId the user creating a call of this id, <code>null</code> when no user is known
   * @param unreadReplaceable whether a call that the store fails to read may be replaced
   * @return <code>true</code> if the stored call of this ID, if any, may be replaced
   * @throws StorageException if the call's identities or the user's admission on it cannot be read
   */
  protected boolean canReplaceCall(String callId, String userId, boolean unreadReplaceable) throws StorageException {
    CallInfo existing;
    try {
      existing = findCallById(callId, true);
    } catch (CallSettingsException | CallOwnerException e) {
      LOG.warn("Call in erroneous state: " + callId, e);
      return true;
    } catch (StorageException e) {
      LOG.warn("Error reading call by ID: " + callId, e);
      return unreadReplaceable;
    } catch (IdentityStateException e) {
      throw new StorageException("Error reading call " + callId, e);
    }
    return existing == null
        || (userId != null && isOnCallAsMember(existing, userId) && canChangeCall(existing, userId));
  }

  /**
   * Tells whether a user is on a call: its owner, one of its participants (the members of a space, a chat room or a
   * space event are participants of its call), or one admitted by {@link #isAdmittedOnCall(CallInfo, String)}.
   *
   * @param call the call
   * @param userId the user id
   * @return <code>true</code> if the user is on the call
   * @throws StorageException if the call's origins cannot be read
   */
  public boolean isOnCall(CallInfo call, String userId) throws StorageException {
    return isOwnerOrParticipant(call, userId) || isAdmittedOnCall(call, userId);
  }

  /**
   * Tells whether a user is the owner of a call, a member of its group owner or one of its participants. Guests are
   * participants of the call they were added to.
   *
   * @param call the call
   * @param userId the user id
   * @return <code>true</code> if the user is the owner, a member of the owner or a participant
   */
  public static boolean isOwnerOrParticipant(CallInfo call, String userId) {
    return isOwnerOrMember(call, userId) || call.getParticipants().stream().anyMatch(p -> userId.equals(p.getId()));
  }

  /**
   * Tells whether a user is on a call as more than a guest: as {@link #isOnCall(CallInfo, String)} tells, but not only
   * as a guest the call's invitation added. A guest joins and leaves the call; it sends none of the commands that
   * start, stop, delete or change it, nor adds someone else to it. A participant is a guest when the call holds them
   * as a guest or when their stored row says so: a platform user the invitation added is read back with the call as a
   * user, and only the stored row tells them apart.
   *
   * @param call the call
   * @param userId the user id
   * @return <code>true</code> if the user is on the call other than as a guest
   * @throws StorageException if the call's origins or the user's participant row cannot be read
   */
  public boolean isOnCallAsMember(CallInfo call, String userId) throws StorageException {
    return isOwnerOrMember(call, userId)
        || (call.getParticipants().stream().anyMatch(p -> userId.equals(p.getId()) && !(p instanceof GuestInfo))
            && !isStoredAsGuest(call.getId(), userId))
        || isAdmittedOnCall(call, userId);
  }

  /**
   * Tells whether the stored participant row of a user on a call says the user is a guest of it.
   *
   * @param callId the call id
   * @param userId the user id
   * @return <code>true</code> if the user's participant row on the call has the guest type
   * @throws StorageException if the participant row cannot be read
   */
  private boolean isStoredAsGuest(String callId, String userId) throws StorageException {
    try {
      ParticipantEntity row = participantsStorage.find(new ParticipantId(userId, callId));
      return row != null && GuestInfo.TYPE_NAME.equals(row.getType());
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      throw new StorageException("Error reading participant " + userId + " of call " + callId, e);
    }
  }

  /**
   * Tells whether a user is the owner of a call or a member of its group owner.
   */
  private static boolean isOwnerOrMember(CallInfo call, String userId) {
    IdentityInfo owner = call.getOwner();
    if (owner == null) {
      return false;
    }
    return (OWNER_TYPE_USER.equals(owner.getType()) && userId.equals(owner.getId()))
        || (owner.isGroup() && GroupInfo.class.cast(owner).getMembers().containsKey(userId));
  }

  /**
   * Tells whether a user is admitted on a call without being its owner or a participant: the host of a space event
   * (a member of the host space, or the host user of a personal event or a colleague the host shared a calendar with
   * for editing), a manager or super manager of the space of a
   * space call or of a space event's host space, who can edit its calendar in the agenda, and the users an unstarted
   * one-to-one call was created for, who are its origins and not yet participants.
   *
   * @param call the call
   * @param userId the user id
   * @return <code>true</code> if the user is admitted on the call
   * @throws StorageException if the call's origins cannot be read
   */
  public boolean isAdmittedOnCall(CallInfo call, String userId) throws StorageException {
    IdentityInfo owner = call.getOwner();
    if (owner == null) {
      return false;
    }
    String ownerType = owner.getType();
    if (OWNER_TYPE_SPACEEVENT.equals(ownerType)) {
      Identity host = socialIdentityManager.getIdentity(owner.getId());
      if (host != null && (isEventHost(host, userId) || (host.isSpace() && canManageSpace(host.getRemoteId(), userId)))) {
        return true;
      }
    }
    if (OWNER_TYPE_SPACE.equals(ownerType) && canManageSpace(owner.getId(), userId)) {
      return true;
    }
    if (OWNER_TYPE_USER.equals(ownerType)) {
      try {
        return originsStorage.findCallOrigins(call.getId(), OWNER_TYPE_USER).stream().anyMatch(o -> userId.equals(o.getId()));
      } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
        throw new StorageException("Error reading origins of call " + call.getId(), e);
      }
    }
    return false;
  }

  /**
   * Tells whether a user is in a space: a member, a manager or a super manager of it.
   *
   * @param spacePrettyName the space pretty name
   * @param userId the user id, may be <code>null</code>
   * @return <code>true</code> if the space exists and the user is in it
   */
  private boolean isInSpace(String spacePrettyName, String userId) {
    if (userId == null) {
      return false;
    }
    Space space = spaceService.getSpaceByPrettyName(spacePrettyName);
    return space != null && (spaceService.isMember(space, userId) || spaceService.canManageSpace(space, userId));
  }

  /**
   * Tells whether a user manages a space as the agenda decides who edits its calendar: a manager of the space or a
   * super manager of it.
   *
   * @param spacePrettyName the space pretty name
   * @param userId the user id
   * @return <code>true</code> if the space exists and the user manages it
   */
  private boolean canManageSpace(String spacePrettyName, String userId) {
    Space space = spaceService.getSpaceByPrettyName(spacePrettyName);
    return space != null && spaceService.canManageSpace(space, userId);
  }

  /**
   * Invalidate a call by an ID. If such call (by ID) already found and, it's P2P call but not active -
   * it will be removed, otherwise {@link CallConflictException} will be thrown. This method designed to be
   * called just before {@link #createCall(CallInfo)}.
   *
   * @param id the id
   * @param isGroup the is group
   * @throws CallConflictException if call conflict found and existing call cannot be removed
   * @throws StorageException if storage exception happen
   */
  protected void invalidateCall(String id, boolean isGroup) throws CallConflictException, StorageException {
    try {
      CallEntity existingCallEntity = callStorage.find(id);
      if (existingCallEntity != null) {
        if (isGroup) {
          // Group call: already exists, we return an error - it needs read/start existing call
          throw new CallConflictException("Call already created");
        } else {
          // P2P call: need check if it is STARTED and does someone already joined and actually
          // connected,
          // if have one - it's an error to return, otherwise we treat this call as outdated
          // (could be left not properly stopped on an error like server crash or network lose)
          // thus we try to delete it before creating a new one
          try {
            CallInfo existingCall = readCallEntity(existingCallEntity, true);
            if (CallState.STARTED.equals(existingCall.getState())) {
              for (UserInfo savedPart : existingCall.getParticipants()) {
                Set<UserCallListener> ulisteners = userListeners.get(savedPart.getId());
                if (ulisteners != null) {
                  for (UserCallListener ul : ulisteners) {
                    if (savedPart.hasSameClientId(ul.getClientId())) {
                      // this part already joined and runs in the call
                      throw new CallConflictException("Call already started");
                    }
                  }
                }
              }
              deleteCall(id);
              LOG.warn("Deleted not active call: " + id);
            } else {
              deleteCall(id);
              LOG.warn("Deleted outdated call: " + id);
            }
          } catch (CallInfoException | IdentityStateException e) {
            LOG.warn("Call in erroneous state: " + id, e);
            deleteCall(id);
            LOG.warn("Deleted erroneous call: " + id);
          }
        }
      }
    } catch (IllegalArgumentException | IllegalStateException | PersistenceException e) {
      LOG.warn("Error reading call by ID: " + id, e);
    }
  }
  
  /**
   * Metric message for reporting to the stats logger.
   *
   * @param userId the user id of the operation
   * @param call the call in the operation
   * @param operation the operation name
   * @param status the status of operation
   * @param duration the operation duration in millseconds (can be <code>null</code>), it's not a call duration
   * @param error the error if present (can be <code>null</code>)
   * @return the string combining all given parameters in specified format
   *         according
   *         https://community.exoplatform.com/portal/g/:spaces:exo_itop/exo_itop/wiki/SPEC_-_logging_for_monitoring
   */
  protected String metricMessage(String userId,
                                 CallInfo call,
                                 String operation,
                                 String status,
                                 Long duration,
                                 String error,
                                 Double fileSize) {
    StringBuilder res = new StringBuilder("service=webconferencing");
    res.append(" operation=").append(operation);
    res.append(" status=").append(status);
    res.append(" parameters=");
    res.append("\"userId:").append(userId);
    res.append(", isGroup:").append(call.getOwner().isGroup());
    res.append(", owner:").append(call.getOwner().getId());
    res.append(", ownerType:").append(call.getOwner().getType());
    res.append(", provider:").append(call.getProviderType());
    res.append(", state:").append(call.getState());
    res.append(", participantsCount:").append(call.getParticipants().size());
    if(fileSize != null) {
      DecimalFormat df = new DecimalFormat("0.00");
      String fileSizeByMO = df.format(fileSize / 1048576);
      res.append(", recording_file_size_in_mb:").append(fileSizeByMO);
    }
    if (call.getLastDate() != null) {
      long callDurationSec = Math.round((System.currentTimeMillis() - call.getLastDate().getTime()) / 1000);
      res.append(", callDuration_sec:").append(callDurationSec);
      long callDurationMin = Math.round(callDurationSec / 60);
      res.append(", callDuration_min:").append(callDurationMin);
    }
    res.append("\"");
    if (error != null && error.length() > 0) {
      res.append(" error_msg=\"").append(error).append("\"");
    }
    res.append(" duration_ms=").append(duration != null ? duration : -1);
    return res.toString();
  }

  private void broacastCallEvent(String eventName, CallInfo call, String userId, Double fileSize, String fileName, UploadFileInfo uploadFileInfo, String status) {
    try {
      Map<String, String> info = new HashMap<>();
      info.put("user_id", userId);
      info.put("status", status);
      if(fileSize != null) {
        DecimalFormat df = new DecimalFormat("0.00");
        String fileSizeByMO = df.format(fileSize / 1048576);
        info.put("file_size", fileSizeByMO);
        info.put("file_name", fileName);
        info.put("type", uploadFileInfo.getType());
        info.put("identity", uploadFileInfo.getIdentity());
      }

      listenerService.broadcast(eventName, call, info);
    } catch (Exception e) {
      LOG.error("Error while broadcasting event '{}' for user '{}'", eventName, userId, e);
    }
  }

  private void broacastCallEvent(String eventName, CallInfo call, String userId, Double fileSize) {
    this.broacastCallEvent(eventName, call, userId, fileSize, null, null, STATUS_OK);
  }

  /**
   * Gets the link opening a recording in the Documents preview, the one the
   * recording notification carries.
   *
   * @param identity the owner of the recordings folder
   * @param fileName the recording's file name
   * @param type the owner type
   * @return the preview link, or {@code #} when no file name is given
   * @throws Exception when the recording cannot be read
   */
  public String getRecordingUrl(String identity, String fileName, String type) throws Exception {
    if(!fileName.isEmpty()) {

      Node rootNode = getRootFolderNode(identity, type);
      Node recordingsFolder = getRecordingsFolder(rootNode);
      Node fileRecorded = recordingsFolder.getNode(fileName);

      String previewUrl = buildDocumentPreviewUrl(((NodeImpl) fileRecorded).getIdentifier(), fileRecorded.getPath());
      LOG.info("filename {} for user {}, with type {}, generate shortlink={}",fileRecorded.getPath(),identity,type,previewUrl);
      return previewUrl;

    } else {
      return  "#";
    }
  }

  /**
   * Finds the call a meeting link points to, asking each active provider.
   *
   * @param url the meeting link, as an agenda event's conference stores it
   * @return the provider and the call id, or <code>null</code> when no active
   *         provider recognises the link
   */
  public ConferenceCall findCallByUrl(String url) {
    if (StringUtils.isBlank(url)) {
      return null;
    }
    for (CallProvider registeredProvider : providers.values()) {
      CallProvider provider = getProvider(registeredProvider.getType());
      if (provider != null && provider.isActive()) {
        String callId = provider.findCallId(url);
        if (isValidId(callId)) {
          return new ConferenceCall(provider.getType(), callId);
        }
      }
    }
    return null;
  }

  /**
   * The attendees of the call a recording was made in (EXO-92126), for the
   * documents add-on to take as the people who may be its speakers, read from
   * what the call stores rather than from its owner's members: the users a meeting of a space's agenda invited
   * one by one, the users a chat room call or a one-to-one call was placed
   * with (for a chat room, its members when the call was placed: who actually
   * joined is not kept once the call ends), the owner of a one-to-one call
   * included. A call in a space, a meeting
   * that invited a whole space (open to all its members), a call that lists more
   * than {@value #MAX_RECORDING_ATTENDEES} people or none, and a call no longer
   * known have no attendee list.
   *
   * @param documentId the recording file's UUID
   * @return the attendees' user names, guests left out; <code>null</code> when
   *         the recording's call gives no attendee list
   */
  public List<String> getRecordingAttendees(String documentId) {
    try {
      String callId = recordingStorage.findCallId(documentId);
      CallInfo call = callId == null ? null : getCall(callId);
      String ownerType = call == null || call.getOwner() == null ? null : call.getOwner().getType();
      Stream<String> people;
      if (OWNER_TYPE_SPACEEVENT.equals(ownerType)) {
        if (!originsStorage.findCallOrigins(callId, OWNER_TYPE_SPACE).isEmpty()) {
          return null; // NOSONAR null tells a call with no attendee list from one with none
        }
        people = originsStorage.findCallOrigins(callId, OWNER_TYPE_USER).stream().map(OriginEntity::getId);
      } else if (OWNER_TYPE_USER.equals(ownerType) || OWNER_TYPE_CHATROOM.equals(ownerType)) {
        Stream<String> owner = OWNER_TYPE_USER.equals(ownerType) ? Stream.of(call.getOwner().getId()) : Stream.empty();
        people = Stream.concat(owner,
                               participantsStorage.findCallParts(callId)
                                                  .stream()
                                                  .filter(participant -> UserInfo.TYPE_NAME.equals(participant.getType()))
                                                  .map(ParticipantEntity::getId));
      } else {
        return null; // NOSONAR
      }
      List<String> attendees = people.filter(StringUtils::isNotBlank).distinct().toList();
      return attendees.isEmpty() || attendees.size() > MAX_RECORDING_ATTENDEES ? null : attendees;
    } catch (InvalidCallException | RepositoryException | PersistenceException e) {
      LOG.debug("The attendees of the call of recording {} cannot be read", documentId, e);
      return null; // NOSONAR
    }
  }

  /**
   * Lists the recordings of the call a meeting link points to that the viewer
   * can open, newest first.
   *
   * @param url the meeting link
   * @param viewer the user name of the viewer, from the authenticated request
   * @param from the earliest recording date, inclusive, or <code>null</code>
   * @param to the end of the range, or <code>null</code>; the configured grace
   *          is added to it
   * @return the recordings, newest first
   * @throws ObjectNotFoundException when no active provider recognises the link
   *           ({@value #RECORDINGS_OTHER_PROVIDER}) or the call does not exist
   *           ({@value #RECORDINGS_CALL_NOT_FOUND})
   * @throws IllegalAccessException when the viewer may not read the call's
   *           recordings
   */
  public List<RecordingInfo> getCallRecordingsByConference(String url,
                                                           String viewer,
                                                           Date from,
                                                           Date to) throws ObjectNotFoundException, IllegalAccessException {
    if (StringUtils.isBlank(url)) {
      throw new IllegalArgumentException(RECORDINGS_INVALID_URL);
    }
    ConferenceCall conferenceCall = findCallByUrl(url);
    if (conferenceCall == null) {
      throw new ObjectNotFoundException(RECORDINGS_OTHER_PROVIDER);
    }
    return getCallRecordings(conferenceCall.callId(), viewer, from, to);
  }

  /**
   * Lists the recordings of a call that the viewer can open, newest first.
   * <p>
   * The viewer must be a member of the space owning a space or space-event
   * call, or a participant of any other call. Within that, the repository
   * decides: the recordings are read in the viewer's own JCR session, so only
   * the files the viewer can open in Documents come back.
   *
   * @param callId the call id
   * @param viewer the user name of the viewer, from the authenticated request
   * @param from the earliest recording date, inclusive, or <code>null</code>
   * @param to the end of the range, or <code>null</code>; the configured grace
   *          ({@code exo.webconferencing.recording.occurrenceGraceHours}) is
   *          added to it, since a recording is saved after its meeting ends
   * @return the recordings, newest first
   * @throws ObjectNotFoundException when the call does not exist
   * @throws IllegalAccessException when the viewer may not read the call's
   *           recordings
   */
  public List<RecordingInfo> getCallRecordings(String callId,
                                               String viewer,
                                               Date from,
                                               Date to) throws ObjectNotFoundException, IllegalAccessException {
    if (!isValidId(callId)) {
      throw new IllegalArgumentException(RECORDINGS_INVALID_CALL_ID);
    }
    if (from != null && to != null && from.after(to)) {
      throw new IllegalArgumentException(RECORDINGS_INVALID_RANGE);
    }
    org.exoplatform.services.security.Identity viewerIdentity = StringUtils.isBlank(viewer) ? null : userIdentity(viewer);
    if (viewerIdentity == null) {
      throw new IllegalAccessException(RECORDINGS_NO_IDENTITY);
    }
    CallInfo call;
    try {
      call = getCall(callId);
    } catch (InvalidCallException e) {
      LOG.debug("Call {} cannot be read for its recordings", callId, e);
      call = null;
    }
    if (call == null) {
      throw new ObjectNotFoundException(RECORDINGS_CALL_NOT_FOUND);
    }
    String spaceGroupId = checkCanReadRecordings(call, viewer);
    Date rangeEnd = to == null ? null : new Date(to.getTime() + recordingGraceHours * 3600000L);
    try {
      List<RecordingInfo> recordings = recordingStorage.findRecordings(viewerIdentity, call.getId(), spaceGroupId, from, rangeEnd);
      recordings.forEach(recording -> recording.setPreviewUrl(buildDocumentPreviewUrl(recording.getDocumentId(),
                                                                                         recording.getPath())));
      return recordings;
    } catch (RepositoryException e) {
      throw new IllegalStateException(RECORDINGS_STORAGE_ERROR, e);
    }
  }

  /**
   * Reads the call a recording file was made in, when the viewer can read
   * the file. The file is read in the viewer's own session, so the
   * repository's rights decide; a file that is not a stamped call recording,
   * or that the viewer cannot read, has no call.
   *
   * @param documentId the identifier of the file, or of a link to it
   * @param viewer the viewer's user name
   * @return the call, or <code>null</code> when the file is not a stamped
   *         recording the viewer can read
   * @throws IllegalArgumentException when the identifier is missing
   * @throws IllegalAccessException when the viewer has no identity
   */
  public RecordingCall getRecordingCall(String documentId, String viewer) throws IllegalAccessException {
    if (StringUtils.isBlank(documentId)) {
      throw new IllegalArgumentException(RECORDINGS_INVALID_DOCUMENT_ID);
    }
    org.exoplatform.services.security.Identity viewerIdentity = StringUtils.isBlank(viewer) ? null : userIdentity(viewer);
    if (viewerIdentity == null) {
      throw new IllegalAccessException(RECORDINGS_NO_IDENTITY);
    }
    try {
      return recordingStorage.findRecordingCall(viewerIdentity, documentId);
    } catch (RepositoryException e) {
      throw new IllegalStateException(RECORDINGS_STORAGE_ERROR, e);
    }
  }

  /**
   * Gets the grace added to the end of a range of recording dates.
   *
   * @return the grace, in hours
   */
  public int getRecordingGraceHours() {
    return recordingGraceHours;
  }

  /**
   * Keeps, among the participants of a space or space-event call, those its
   * recording's notification goes to: the members of the space (EXO-91999,
   * EXO-92101). Such a recording is saved in the space's Documents, which a
   * non-member (an attendee invited directly, a guest) cannot open. A platform
   * space administrator who is no member may read the recordings
   * ({@link #checkCanReadRecordings}) but is not notified of them, as the
   * validated story says.
   *
   * @param space the space owning the call
   * @param participants the user names of the call's participants
   * @return the participants who are members of the space, in the same order
   */
  public List<String> getRecordingRecipients(Space space, List<String> participants) {
    if (space == null || participants == null || participants.isEmpty()) {
      return new ArrayList<>();
    }
    return participants.stream()
                       .filter(participant -> StringUtils.isNotBlank(participant) && spaceService.isMember(space, participant))
                       .collect(Collectors.toList());
  }

  /**
   * Tells whether a user may read the recordings of a space's calls: a member of
   * the space, or a platform space administrator.
   *
   * @param space the space
   * @param user the user name
   * @return true when the user may read them
   */
  private boolean canReadSpaceRecordings(Space space, String user) {
    return spaceService.isMember(space, user) || spaceService.isSuperManager(user);
  }

  /**
   * Checks that a viewer may read the recordings of a call: a member of the
   * space owning a space or space-event call (or a platform space
   * administrator), a participant or the owner of any other call.
   *
   * @param call the call
   * @param viewer the viewer's user name
   * @return the group id of the space owning the call, or <code>null</code>
   *         when a user or a chat room owns it
   * @throws ObjectNotFoundException when the call's space no longer exists
   * @throws IllegalAccessException when the viewer may not read them
   */
  protected String checkCanReadRecordings(CallInfo call, String viewer) throws ObjectNotFoundException, IllegalAccessException {
    IdentityInfo owner = call.getOwner();
    String spaceGroupId = null;
    if (owner instanceof SpaceEventInfo spaceEventOwner) {
      spaceGroupId = spaceEventOwner.getGroupId();
    } else if (owner instanceof SpaceInfo spaceOwner) {
      spaceGroupId = spaceOwner.getGroupId();
    }
    if (spaceGroupId != null) {
      Space space = spaceService.getSpaceByGroupId(spaceGroupId);
      if (space == null) {
        throw new ObjectNotFoundException(RECORDINGS_CALL_NOT_FOUND);
      }
      if (!canReadSpaceRecordings(space, viewer)) {
        throw new IllegalAccessException(RECORDINGS_NOT_SPACE_MEMBER);
      }
      return spaceGroupId;
    }
    boolean isOwner = owner != null && viewer.equals(owner.getId());
    boolean isParticipant = call.getParticipants().stream().anyMatch(participant -> viewer.equals(participant.getId()));
    if (!isOwner && !isParticipant) {
      throw new IllegalAccessException(RECORDINGS_NOT_PARTICIPANT);
    }
    return null;
  }

  /**
   * Builds the link opening a document in the Documents preview, on the page of
   * the folder holding it: a space's Documents for a file in a space's drive,
   * as the Documents app's own links do, the meta portal's Documents otherwise,
   * outside a portal page request.
   *
   * @param documentId the JCR identifier of the document
   * @param documentPath the JCR path of the document, or <code>null</code>
   *          when unknown
   * @return the preview link
   */
  protected String buildDocumentPreviewUrl(String documentId, String documentPath) {
    StringBuilder url = new StringBuilder(CommonsUtils.getCurrentDomain()).append("/")
                                                                          .append(LinkProvider.getPortalName(null))
                                                                          .append("/");
    String spaceFolderPage = getSpaceFolderPage(documentPath);
    if (spaceFolderPage == null) {
      url.append(CommonsUtils.getCurrentPortalOwner()).append("/documents");
    } else {
      url.append(spaceFolderPage);
    }
    return url.append("?documentPreviewId=").append(documentId).toString();
  }

  /**
   * Gets the page, relative to the portal, of the space's Documents folder
   * holding a file: <code>g/:spaces:&lt;group&gt;/documents[/&lt;folder&gt;...]</code>
   * for a file under <code>&lt;groups path&gt;/spaces/&lt;group&gt;/Documents/</code>,
   * the shape of the Documents app's own folder links. A folder segment is the
   * JCR node name, where Documents writes <code>%</code> as <code>%25</code>
   * and reads it back the same way from the URL.
   *
   * @param documentPath the JCR path of the file, or <code>null</code>
   * @return the page, or <code>null</code> when the file is not in a space's
   *         Documents
   */
  protected String getSpaceFolderPage(String documentPath) {
    String spacesPath = nodeCreator.getJcrPath(CMS_GROUPS_PATH) + "/spaces/";
    if (documentPath == null || !documentPath.startsWith(spacesPath)) {
      return null;
    }
    // <group>/Documents/[<folder>/...]<file>
    String[] segments = documentPath.substring(spacesPath.length()).split("/");
    if (segments.length < 3 || !SPACE_DOCUMENTS_FOLDER.equals(segments[1])) {
      return null;
    }
    StringBuilder page = new StringBuilder("g/:spaces:").append(encodePathSegment(segments[0])).append("/documents");
    for (int i = 2; i < segments.length - 1; i++) {
      page.append("/").append(encodePathSegment(segments[i].replace("%25", "%")));
    }
    return page.toString();
  }

  /**
   * Reads a non-negative integer setting, falling back to its default when it
   * is absent, malformed or negative.
   *
   * @param params the init params holding it, or <code>null</code>
   * @param name the setting's name
   * @param defaultValue the default value
   * @return the value
   */
  protected static int readNonNegativeInt(PropertiesParam params, String name, int defaultValue) {
    String value = params == null ? null : params.getProperty(name);
    if (StringUtils.isBlank(value)) {
      return defaultValue;
    }
    try {
      int parsed = Integer.parseInt(value.trim());
      if (parsed >= 0) {
        return parsed;
      }
    } catch (NumberFormatException e) {
      LOG.debug("Setting {} is not a number: {}", name, value, e);
    }
    LOG.warn("Setting {} must be a non-negative integer, {} is ignored and {} is used", name, value, defaultValue);
    return defaultValue;
  }

  /**
   * Caps the grace at {@link #MAX_RECORDING_GRACE_HOURS}, saying so when a
   * longer one is configured.
   *
   * @param graceHours the configured grace, in hours
   * @return the grace used, in hours
   */
  protected static int capGraceHours(int graceHours) {
    if (graceHours > MAX_RECORDING_GRACE_HOURS) {
      LOG.warn("Setting {} is capped at {} hours, {} is ignored", RECORDING_OCCURRENCE_GRACE_HOURS, MAX_RECORDING_GRACE_HOURS, graceHours);
      return MAX_RECORDING_GRACE_HOURS;
    }
    return graceHours;
  }

  /**
   * Reads a time zone setting, falling back to UTC when it is absent or not a
   * time zone.
   *
   * @param params the init params holding it, or <code>null</code>
   * @param name the setting's name
   * @return the time zone
   */
  protected static ZoneId readZone(PropertiesParam params, String name) {
    String value = params == null ? null : params.getProperty(name);
    if (StringUtils.isBlank(value)) {
      return ZoneOffset.UTC;
    }
    try {
      return ZoneId.of(value.trim());
    } catch (DateTimeException e) {
      LOG.warn("Setting {} must be a time zone, {} is ignored and UTC is used", name, value);
      return ZoneOffset.UTC;
    }
  }

  // <<<<<<< Call storage: wrappers to catch JPA exceptions
  public List<ActiveCallProvider> getActiveProvidersForSpace(String spaceId) {
    List<ActiveCallProvider> allProviders = new ArrayList<>();
    for (CallProvider registeredProvider : providers.values()) {
      if(getProvider(registeredProvider.getType()).isActive()) {
        allProviders.addAll(registeredProvider.getActiveProvidersForSpace(spaceId));
      }
    }
    return allProviders.stream().map(provider -> updateCallProviderUrl(spaceId, provider)).toList();
  }

  public void saveActiveCallProvider(ActiveCallProvider activeCallProvider, String identityId) {
    if (activeCallProvider == null) {
      throw new IllegalArgumentException("activeCallProvider is mandatory");
    }
    settingService.remove(Context.GLOBAL, Scope.SPACE.id(identityId), activeCallProvider.getConnectorId());
    settingService.set(Context.GLOBAL,
                       Scope.SPACE.id(identityId),
                       activeCallProvider.getConnectorId(),
                       SettingValue.create(activeCallProvider.getUrl()));
  }

  public ActiveCallProvider updateCallProviderUrl(String identityId, ActiveCallProvider activeCallProvider) {
    if (activeCallProvider.getConnectorId()!=null &&  !activeCallProvider.getConnectorId().isEmpty()) {
      SettingValue<?> settingValue = settingService.get(Context.GLOBAL,
                                                        Scope.SPACE.id(identityId),
                                                        activeCallProvider.getConnectorId());
      if (settingValue != null) {
        activeCallProvider.setUrl(String.valueOf(settingValue.getValue()));
      }
    }
    return activeCallProvider;
  }

  public void updateVideoConferenceEnabled(String spaceId,
                                           boolean enabled,
                                           String provider) throws ObjectNotFoundException {
    if (provider == null) {
      settingService.remove(Context.GLOBAL, Scope.SPACE.id(spaceId), VIDEO_CONFERENCE_IS_ENABLED);
      settingService.set(Context.GLOBAL, Scope.SPACE.id(spaceId), VIDEO_CONFERENCE_IS_ENABLED, SettingValue.create(enabled));
    } else {
      requireProvider(provider).setConfiguredForIdentity(spaceId, enabled);
    }
  }

  public boolean isVideoConferenceEnabled(String spaceId) {
    SettingValue<?> settingValue = settingService.get(Context.GLOBAL, Scope.SPACE.id(spaceId), VIDEO_CONFERENCE_IS_ENABLED);
    return settingValue == null || Boolean.parseBoolean(settingValue.getValue().toString());
  }

  private CallProvider requireProvider(String type) throws ObjectNotFoundException {
    CallProvider provider = getProvider(type);
    if (provider == null) {
      throw new ObjectNotFoundException("Call provider is not available");
    }
    return provider;
  }

  private static String encodePathSegment(String segment) {
    return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
  }

}
