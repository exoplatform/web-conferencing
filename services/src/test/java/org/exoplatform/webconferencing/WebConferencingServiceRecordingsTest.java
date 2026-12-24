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
package org.exoplatform.webconferencing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.commons.utils.CommonsUtils;
import org.mockito.MockedStatic;
import org.apache.commons.fileupload2.core.FileUploadException;
import javax.jcr.Node;
import javax.jcr.RepositoryException;
import javax.jcr.Session;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.services.cms.link.LinkManager;
import org.exoplatform.services.jcr.impl.core.NodeImpl;
import org.exoplatform.services.jcr.RepositoryService;
import org.exoplatform.services.jcr.core.ManageableRepository;
import org.exoplatform.services.jcr.ext.common.SessionProvider;
import org.exoplatform.services.jcr.ext.app.SessionProviderService;
import org.exoplatform.services.jcr.ext.hierarchy.NodeHierarchyCreator;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.security.Authenticator;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wcm.ext.component.document.service.ShareDocumentService;
import org.exoplatform.web.security.codec.CodecInitializer;
import org.exoplatform.webconferencing.dao.CallDAO;
import org.exoplatform.webconferencing.dao.InviteDAO;
import org.exoplatform.webconferencing.dao.OriginDAO;
import org.exoplatform.webconferencing.dao.ParticipantDAO;
import org.exoplatform.webconferencing.domain.OriginEntity;
import org.exoplatform.webconferencing.domain.ParticipantEntity;
import org.exoplatform.webconferencing.model.ConferenceCall;
import org.exoplatform.webconferencing.model.RecordingCall;
import org.exoplatform.webconferencing.model.RecordingInfo;
import org.exoplatform.webconferencing.storage.CallRecordingStorage;
import org.exoplatform.webconferencing.util.Mp4Fixtures;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The recordings side of the service: the recording upload's own limit, the
 * lookup of a call from its meeting link, and who may list a call's
 * recordings.
 */
@ExtendWith(MockitoExtension.class)
class WebConferencingServiceRecordingsTest {

  private static final String    CALL_ID     = "g_42-0b6e1f0c9d3a4e2f";

  private static final String    GROUP_ID    = "/spaces/sales";

  private static final String    VIEWER      = "john";

  @Mock
  private UploadService          uploadService;

  @Mock
  private IdentityRegistry       identityRegistry;

  @Mock
  private SpaceService           spaceService;

  @Mock
  private CallRecordingStorage   recordingStorage;

  @Mock
  private ListenerService        listenerService;

  @Mock
  private RepositoryService      repositoryService;

  @Mock
  private SessionProviderService sessionProviders;

  @Mock
  private NodeHierarchyCreator   nodeCreator;

  @Mock
  private IdentityManager        identityManager;

  private WebConferencingService service;

  /**
   * A service over mocked collaborators, with its recording settings.
   */
  @BeforeEach
  void setUp() {
    service = spy(newService(null, null));
  }

  /**
   * The recording upload registers its own limit, unlimited by default,
   * before the upload is read, and removes it once done.
   *
   * @throws Exception never
   */
  @Test
  void theRecordingUploadIsUnlimitedByDefault() throws Exception {
    uploadAndCheckLimit(service, 0);
  }

  /**
   * An administrator's limit is the one the recording upload registers.
   *
   * @throws Exception never
   */
  @Test
  void theRecordingUploadTakesTheConfiguredLimit() throws Exception {
    uploadAndCheckLimit(spy(newService("500", null)), 500);
  }

  /**
   * An upload that cannot even be read still removes its limit.
   *
   * @throws Exception never
   */
  @Test
  void aFailedUploadRemovesItsLimit() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    doThrow(new FileUploadException("broken")).when(uploadService).createUploadResource(anyString(), eq(request));

    assertThrows(UploadFileException.class, () -> service.uploadFile(uploadInfo(), request));

    ArgumentCaptor<String> uploadId = ArgumentCaptor.forClass(String.class);
    verify(uploadService).addUploadLimit(uploadId.capture(), eq(0));
    verify(uploadService).removeUploadLimit(uploadId.getValue());
  }

  /**
   * A saved recording is stamped with the call the upload token names, before
   * the folder is saved.
   *
   * @throws Exception never
   */
  @Test
  void aSavedRecordingIsStampedWithItsCall() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    File stored = Mp4Fixtures.write(Mp4Fixtures.ftyp(),
                                    Mp4Fixtures.mdat(64),
                                    Mp4Fixtures.box("moov", Mp4Fixtures.mvhdV0(1000, 3_482_000)));
    UploadResource resource = mock(UploadResource.class);
    when(uploadService.getUploadResource(anyString())).thenReturn(resource);
    when(resource.getStatus()).thenReturn(UploadResource.UPLOADED_STATUS);
    when(resource.getFileName()).thenReturn(CALL_ID + "_2026-10-23-10-00-00.mp4");
    when(resource.getStoreLocation()).thenReturn(stored.getAbsolutePath());
    CallInfo call = spaceEventCall();
    doReturn(call).when(service).getCall(CALL_ID);
    viewer();
    org.exoplatform.social.core.identity.model.Identity spaceIdentity = new org.exoplatform.social.core.identity.model.Identity("space",
                                                                                                                                   "sales");
    when(identityManager.getIdentity("42")).thenReturn(spaceIdentity);
    Space space = space();
    space.setPrettyName("sales");
    when(spaceService.getSpaceByPrettyName("sales")).thenReturn(space);
    when(spaceService.isMember(space, VIEWER)).thenReturn(true);
    ManageableRepository repository = mock(ManageableRepository.class, RETURNS_DEEP_STUBS);
    when(repositoryService.getCurrentRepository()).thenReturn(repository);
    when(repository.getConfiguration().getDefaultWorkspaceName()).thenReturn("collaboration");
    SessionProvider sessionProvider = mock(SessionProvider.class);
    // the user's session provider opens an ExtendedSession (EXO-94128)
    Session session = mock(org.exoplatform.services.jcr.core.ExtendedSession.class);
    when(sessionProviders.getSystemSessionProvider(null)).thenReturn(sessionProvider);
    when(sessionProvider.getSession("collaboration", repository)).thenReturn(session);
    // a member's recording is written with a session opened for that user (EXO-94128)
    when(repository.login("collaboration")).thenReturn(session);
    when(nodeCreator.getJcrPath("groupsPath")).thenReturn("/Groups");
    Node spaceRoot = mock(Node.class);
    Node documents = mock(Node.class);
    Node recordingsFolder = mock(Node.class);
    Node fileNode = mock(Node.class);
    when(session.getItem("/Groups" + GROUP_ID)).thenReturn(spaceRoot);
    when(spaceRoot.getNode("Documents")).thenReturn(documents);
    when(documents.getPath()).thenReturn("/Groups" + GROUP_ID + "/Documents");
    when(session.getItem("/Groups" + GROUP_ID + "/Documents")).thenReturn(documents);
    when(documents.hasNode("recordings")).thenReturn(true);
    when(documents.getNode("recordings")).thenReturn(recordingsFolder);
    when(recordingsFolder.isNodeType("nt:unstructured")).thenReturn(true);
    when(recordingsFolder.addNode(CALL_ID + "_2026-10-23-10-00-00.mp4", "nt:file")).thenReturn(fileNode);
    when(fileNode.addNode("jcr:content", "nt:resource")).thenReturn(mock(Node.class));

    service.uploadFile(uploadInfo(), request);

    InOrder order = inOrder(recordingStorage, documents);
    order.verify(recordingStorage)
         .stamp(eq(fileNode), eq(CALL_ID), eq(call), any(UploadFileInfo.class), any(Calendar.class), eq(3482L));
    order.verify(documents).save();
  }

  /**
   * A recording the platform refuses for another reason than its size still
   * notifies the failure, with the owner the upload token names.
   *
   * @throws Exception never
   */
  @Test
  @SuppressWarnings("unchecked")
  void aFailedUploadNotifiesItsFailure() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    UploadResource resource = mock(UploadResource.class);
    when(uploadService.getUploadResource(anyString())).thenReturn(resource);
    when(resource.getStatus()).thenReturn(UploadResource.FAILED_STATUS);
    when(resource.getEstimatedSize()).thenReturn(1048576d);
    CallInfo call = new CallInfo(CALL_ID, "ACME demo", new UserInfo(VIEWER, "John", "Smith"), "jitsi");
    doReturn(call).when(service).getCall(CALL_ID);

    service.uploadFile(uploadInfo(), request);

    ArgumentCaptor<Map<String, String>> info = ArgumentCaptor.forClass(Map.class);
    verify(listenerService).broadcast(eq(WebConferencingService.EVENT_CALL_RECORDED), eq(call), info.capture());
    assertEquals(WebConferencingService.STATUS_NOT_OK, info.getValue().get("status"));
    assertEquals("space_event", info.getValue().get("type"));
    assertEquals("42", info.getValue().get("identity"));
  }

  /**
   * A malformed or negative setting falls back to its default.
   */
  @Test
  void aMalformedSettingFallsBackToItsDefault() {
    PropertiesParam params = new PropertiesParam();
    params.setProperty("a", "-3");
    params.setProperty("b", "abc");
    params.setProperty("c", " 7 ");
    assertEquals(12, WebConferencingService.readNonNegativeInt(params, "a", 12));
    assertEquals(12, WebConferencingService.readNonNegativeInt(params, "b", 12));
    assertEquals(7, WebConferencingService.readNonNegativeInt(params, "c", 12));
    assertEquals(12, WebConferencingService.readNonNegativeInt(params, "missing", 12));
    assertEquals(12, WebConferencingService.readNonNegativeInt(null, "a", 12));
  }

  /**
   * The recorder's time zone is read as a zone id, UTC when it is absent or
   * not a zone.
   */
  @Test
  void theRecordersTimeZoneFallsBackToUtc() {
    PropertiesParam params = new PropertiesParam();
    params.setProperty("paris", " Europe/Paris ");
    params.setProperty("bad", "Mars/Olympus");
    assertEquals(ZoneId.of("Europe/Paris"), WebConferencingService.readZone(params, "paris"));
    assertEquals(ZoneOffset.UTC, WebConferencingService.readZone(params, "bad"));
    assertEquals(ZoneOffset.UTC, WebConferencingService.readZone(params, "missing"));
    assertEquals(ZoneOffset.UTC, WebConferencingService.readZone(null, "paris"));
  }

  /**
   * A meeting link is read by the active provider that recognises it; an
   * inactive provider is not asked.
   */
  @Test
  void aMeetingLinkIsReadByAnActiveProvider() {
    CallProvider inactive = provider("other", false, CALL_ID);
    CallProvider jitsi = provider("jitsi", true, CALL_ID);
    service.providers.put("other", inactive);
    service.providers.put("jitsi", jitsi);

    ConferenceCall conferenceCall = service.findCallByUrl("https://host/jitsi/meet/" + CALL_ID + "?inviteId=x");

    assertEquals(new ConferenceCall("jitsi", CALL_ID), conferenceCall);
    verify(inactive, never()).findCallId(anyString());
  }

  /**
   * A link no active provider recognises reads as held on another provider.
   */
  @Test
  void aLinkNoProviderRecognisesIsAnotherProvider() {
    service.providers.put("jitsi", provider("jitsi", true, null));

    assertNull(service.findCallByUrl("https://teams.microsoft.com/l/meetup-join/x"));
    ObjectNotFoundException e = assertThrows(ObjectNotFoundException.class,
                                             () -> service.getCallRecordingsByConference("https://teams.microsoft.com/x",
                                                                                         VIEWER,
                                                                                         null,
                                                                                         null));
    assertEquals(WebConferencingService.RECORDINGS_OTHER_PROVIDER, e.getMessage());
  }

  /**
   * A space-event call's recordings are listed for a member, in the space's
   * folder, the grace added to the end of the range only.
   *
   * @throws Exception never
   */
  @Test
  void aMemberListsTheSpaceRecordingsWithTheGraceAdded() throws Exception {
    Identity viewer = viewer();
    Space space = space();
    when(spaceService.isMember(space, VIEWER)).thenReturn(true);
    doReturn(spaceEventCall()).when(service).getCall(CALL_ID);
    doReturn("preview").when(service).buildDocumentPreviewUrl(anyString(), nullable(String.class));
    List<RecordingInfo> found = new ArrayList<>(List.of(new RecordingInfo("doc1", "t", new Date(), 1, "video/mp4")));
    Date from = Date.from(Instant.parse("2026-10-23T09:00:00Z"));
    Date to = Date.from(Instant.parse("2026-10-23T10:00:00Z"));
    when(recordingStorage.findRecordings(viewer, CALL_ID, GROUP_ID, from, Date.from(Instant.parse("2026-10-23T22:00:00Z"))))
                                                                                                                        .thenReturn(found);

    List<RecordingInfo> recordings = service.getCallRecordings(CALL_ID, VIEWER, from, to);

    assertSame(found, recordings);
    assertEquals("preview", recordings.get(0).getPreviewUrl());
  }

  /**
   * A listed recording's link is built from its file's path, so a recording in
   * a space's Documents opens that space's folder (EXO-96193).
   *
   * @throws Exception never
   */
  @Test
  void aListedRecordingLinkIsBuiltFromItsPath() throws Exception {
    Identity viewer = viewer();
    when(spaceService.isMember(space(), VIEWER)).thenReturn(true);
    doReturn(spaceEventCall()).when(service).getCall(CALL_ID);
    String path = "/Groups/spaces/sales/Documents/recordings/r.mp4";
    doAnswer(invocation -> invocation.getArgument(0) + "@" + invocation.getArgument(1)).when(service)
                                                                                     .buildDocumentPreviewUrl(anyString(),
                                                                                                              nullable(String.class));
    RecordingInfo recording = new RecordingInfo("doc1", "t", new Date(), 1, "video/mp4");
    recording.setPath(path);
    when(recordingStorage.findRecordings(viewer, CALL_ID, GROUP_ID, null, null)).thenReturn(new ArrayList<>(List.of(recording)));

    List<RecordingInfo> recordings = service.getCallRecordings(CALL_ID, VIEWER, null, null);

    assertEquals("doc1@" + path, recordings.get(0).getPreviewUrl());
  }

  /**
   * The recording notification's link is built from the recording file's path,
   * so a space call's recording opens the space's recordings folder
   * (EXO-96193).
   *
   * @throws Exception never
   */
  @Test
  void theNotificationLinkIsBuiltFromTheRecordingPath() throws Exception {
    Node root = mock(Node.class);
    Node recordings = mock(Node.class);
    NodeImpl file = mock(NodeImpl.class);
    String path = "/Groups/spaces/sales/Documents/recordings/r.mp4";
    doReturn(root).when(service).getRootFolderNode("sales", WebConferencingService.OWNER_TYPE_SPACE);
    when(root.hasNode("recordings")).thenReturn(true);
    when(root.getNode("recordings")).thenReturn(recordings);
    when(recordings.isNodeType("nt:unstructured")).thenReturn(true);
    when(recordings.getNode("r.mp4")).thenReturn(file);
    when(file.getIdentifier()).thenReturn("doc1");
    when(file.getPath()).thenReturn(path);
    doAnswer(invocation -> invocation.getArgument(0) + "@" + invocation.getArgument(1)).when(service)
                                                                                     .buildDocumentPreviewUrl(anyString(),
                                                                                                              nullable(String.class));

    assertEquals("doc1@" + path, service.getRecordingUrl("sales", "r.mp4", WebConferencingService.OWNER_TYPE_SPACE));
  }

  /**
   * The preview link opens a space file on its space folder page and any other
   * file on the Documents page of the meta portal, outside a portal page request
   * (EXO-96193).
   */
  @Test
  void thePreviewLinkOpensTheFolderPageOfTheFile() {
    when(nodeCreator.getJcrPath("groupsPath")).thenReturn("/Groups");
    try (MockedStatic<CommonsUtils> commonsUtils = mockStatic(CommonsUtils.class);
         MockedStatic<LinkProvider> linkProvider = mockStatic(LinkProvider.class)) {
      commonsUtils.when(CommonsUtils::getCurrentDomain).thenReturn("https://host");
      commonsUtils.when(CommonsUtils::getCurrentPortalOwner).thenReturn("dw");
      linkProvider.when(() -> LinkProvider.getPortalName(null)).thenReturn("portal");

      assertEquals("https://host/portal/g/:spaces:sales/documents/recordings?documentPreviewId=doc1",
                   service.buildDocumentPreviewUrl("doc1", "/Groups/spaces/sales/Documents/recordings/r.mp4"));
      assertEquals("https://host/portal/dw/documents?documentPreviewId=doc2",
                   service.buildDocumentPreviewUrl("doc2", "/Users/j___/jo___/joe/Private/recordings/r.mp4"));
    }
  }

  /**
   * A file in a space's Documents opens on that space's folder page, a
   * file anywhere else on no space page (EXO-96193).
   */
  @Test
  void aSpaceFileOpensOnItsSpaceFolderPage() {
    when(nodeCreator.getJcrPath("groupsPath")).thenReturn("/Groups");

    assertEquals("g/:spaces:sales/documents/recordings",
                 service.getSpaceFolderPage("/Groups/spaces/sales/Documents/recordings/r.mp4"));
    assertEquals("g/:spaces:sales/documents",
                 service.getSpaceFolderPage("/Groups/spaces/sales/Documents/r.mp4"));
    assertEquals("g/:spaces:sales/documents/my%20calls",
                 service.getSpaceFolderPage("/Groups/spaces/sales/Documents/my calls/r.mp4"));
    // a space named like a global page: the link names no pretty name, only the group
    assertEquals("g/:spaces:news/documents/recordings",
                 service.getSpaceFolderPage("/Groups/spaces/news/Documents/recordings/r.mp4"));
    // Documents names the folder "50% done" node "50%25 done" and decodes the URL segment to it
    assertEquals("g/:spaces:sales/documents/50%25%20done",
                 service.getSpaceFolderPage("/Groups/spaces/sales/Documents/50%25 done/r.mp4"));
    verifyNoInteractions(spaceService);
    assertNull(service.getSpaceFolderPage("/Users/j___/jo___/joe/Private/recordings/r.mp4"));
    assertNull(service.getSpaceFolderPage("/Groups/spaces/sales/ApplicationData/r.mp4"));
    assertNull(service.getSpaceFolderPage("/Groups/spaces/sales"));
    assertNull(service.getSpaceFolderPage(null));
  }

  /**
   * With no range, nothing is added.
   *
   * @throws Exception never
   */
  @Test
  void noRangeStaysOpen() throws Exception {
    Identity viewer = viewer();
    when(spaceService.isMember(space(), VIEWER)).thenReturn(true);
    doReturn(spaceEventCall()).when(service).getCall(CALL_ID);
    when(recordingStorage.findRecordings(viewer, CALL_ID, GROUP_ID, null, null)).thenReturn(new ArrayList<>());

    assertEquals(List.of(), service.getCallRecordings(CALL_ID, VIEWER, null, null));
  }

  /**
   * A non-member of the call's space, invited directly, is refused before
   * any read, with the code the Meeting block shows.
   *
   * @throws Exception never
   */
  @Test
  void aNonMemberOfTheSpaceIsRefused() throws Exception {
    viewer();
    Space space = space();
    when(spaceService.isMember(space, VIEWER)).thenReturn(false);
    when(spaceService.isSuperManager(VIEWER)).thenReturn(false);
    CallInfo call = spaceEventCall();
    call.addParticipant(new UserInfo(VIEWER, "John", "Smith"));
    doReturn(call).when(service).getCall(CALL_ID);

    IllegalAccessException e = assertThrows(IllegalAccessException.class,
                                            () -> service.getCallRecordings(CALL_ID, VIEWER, null, null));

    assertEquals(WebConferencingService.RECORDINGS_NOT_SPACE_MEMBER, e.getMessage());
    verify(recordingStorage, never()).findRecordings(any(), anyString(), any(), any(), any());
  }

  /**
   * A platform space administrator is let through to the repository, whose
   * permissions still decide.
   *
   * @throws Exception never
   */
  @Test
  void aSpaceAdministratorIsLetThrough() throws Exception {
    Identity viewer = viewer();
    Space space = space();
    when(spaceService.isMember(space, VIEWER)).thenReturn(false);
    when(spaceService.isSuperManager(VIEWER)).thenReturn(true);
    doReturn(spaceEventCall()).when(service).getCall(CALL_ID);
    when(recordingStorage.findRecordings(viewer, CALL_ID, GROUP_ID, null, null)).thenReturn(new ArrayList<>());

    assertEquals(List.of(), service.getCallRecordings(CALL_ID, VIEWER, null, null));
  }

  /**
   * A space recording's notification goes to the participants who are members
   * of the space, in the call's order; a guest, a blank id, a participant
   * invited directly and a platform space administrator who is no member are
   * left out, as the validated story says (EXO-91999). Mutant: the read rule,
   * which lets the administrator through, used for the notification.
   */
  @Test
  void aSpaceRecordingGoesToTheParticipantsWhoAreMembers() {
    Space space = new Space();
    when(spaceService.isMember(space, "alice")).thenReturn(true);
    when(spaceService.isMember(space, "carol")).thenReturn(true);
    when(spaceService.isMember(space, "bob")).thenReturn(false);
    when(spaceService.isMember(space, "root")).thenReturn(false);
    lenient().when(spaceService.isSuperManager("root")).thenReturn(true);
    when(spaceService.isMember(space, "guest@acme.com")).thenReturn(false);

    assertEquals(List.of("alice", "carol"),
                 service.getRecordingRecipients(space, java.util.Arrays.asList("alice", "bob", " ", "root", "guest@acme.com", "carol")));
    assertEquals(List.of(), service.getRecordingRecipients(space, List.of()));
    assertEquals(List.of(), service.getRecordingRecipients(null, List.of("alice")));
  }

  /**
   * A space call (not an event's) is checked against its space as well.
   *
   * @throws Exception never
   */
  @Test
  void aSpaceCallIsCheckedAgainstItsSpace() throws Exception {
    viewer();
    Space space = space();
    when(spaceService.isMember(space, VIEWER)).thenReturn(false);
    WebConferencingService.SpaceInfo owner = mock(WebConferencingService.SpaceInfo.class);
    when(owner.getGroupId()).thenReturn(GROUP_ID);
    doReturn(new CallInfo(CALL_ID, "Sales", owner, "jitsi")).when(service).getCall(CALL_ID);

    assertThrows(IllegalAccessException.class, () -> service.getCallRecordings(CALL_ID, VIEWER, null, null));
  }

  /**
   * A user or chat-room call's recordings are listed for a participant, in
   * the viewer's own folder, and refused to anyone else.
   *
   * @throws Exception never
   */
  @Test
  void aUserCallIsListedForItsParticipantsOnly() throws Exception {
    Identity viewer = viewer();
    UserInfo owner = new UserInfo("mary", "Mary", "Doe");
    CallInfo call = new CallInfo("p_john-mary", "John and Mary", owner, "jitsi");
    call.addParticipant(new UserInfo(VIEWER, "John", "Smith"));
    doReturn(call).when(service).getCall("p_john-mary");
    when(recordingStorage.findRecordings(eq(viewer), eq("p_john-mary"), isNull(), isNull(), isNull())).thenReturn(new ArrayList<>());

    assertEquals(List.of(), service.getCallRecordings("p_john-mary", VIEWER, null, null));

    CallInfo strangers = new CallInfo("p_ann-mary", "Ann and Mary", owner, "jitsi");
    strangers.addParticipant(new UserInfo("ann", "Ann", "Lee"));
    doReturn(strangers).when(service).getCall("p_ann-mary");
    IllegalAccessException e = assertThrows(IllegalAccessException.class,
                                            () -> service.getCallRecordings("p_ann-mary", VIEWER, null, null));
    assertEquals(WebConferencingService.RECORDINGS_NOT_PARTICIPANT, e.getMessage());
  }

  /**
   * The owner of a call is let through even when not listed as a
   * participant.
   *
   * @throws Exception never
   */
  @Test
  void theOwnerOfAUserCallIsLetThrough() throws Exception {
    Identity viewer = viewer();
    CallInfo call = new CallInfo("p_john-mary", "John and Mary", new UserInfo(VIEWER, "John", "Smith"), "jitsi");
    doReturn(call).when(service).getCall("p_john-mary");
    when(recordingStorage.findRecordings(eq(viewer), eq("p_john-mary"), isNull(), isNull(), isNull())).thenReturn(new ArrayList<>());

    assertEquals(List.of(), service.getCallRecordings("p_john-mary", VIEWER, null, null));
  }

  /**
   * An unknown call, an unknown viewer, an invalid id and an inverted range
   * are refused with their codes.
   *
   * @throws Exception never
   */
  @Test
  void refusalsCarryTheirCodes() throws Exception {
    viewer();
    doReturn(null).when(service).getCall(CALL_ID);
    assertEquals(WebConferencingService.RECORDINGS_CALL_NOT_FOUND,
                 assertThrows(ObjectNotFoundException.class,
                              () -> service.getCallRecordings(CALL_ID, VIEWER, null, null)).getMessage());

    doThrow(new InvalidCallException("broken")).when(service).getCall("broken");
    assertThrows(ObjectNotFoundException.class, () -> service.getCallRecordings("broken", VIEWER, null, null));

    assertEquals(WebConferencingService.RECORDINGS_NO_IDENTITY,
                 assertThrows(IllegalAccessException.class,
                              () -> service.getCallRecordings(CALL_ID, null, null, null)).getMessage());

    assertEquals(WebConferencingService.RECORDINGS_INVALID_CALL_ID,
                 assertThrows(IllegalArgumentException.class,
                              () -> service.getCallRecordings("", VIEWER, null, null)).getMessage());

    Date later = Date.from(Instant.parse("2026-10-24T00:00:00Z"));
    Date earlier = Date.from(Instant.parse("2026-10-23T00:00:00Z"));
    assertEquals(WebConferencingService.RECORDINGS_INVALID_RANGE,
                 assertThrows(IllegalArgumentException.class,
                              () -> service.getCallRecordings(CALL_ID, VIEWER, later, earlier)).getMessage());
  }

  /**
   * Uploads a recording that the platform refuses and checks the limit the
   * upload registered, removed once done, and before the upload is read.
   *
   * @param webConferencing the service
   * @param expectedLimit the limit expected
   * @throws Exception never
   */
  private void uploadAndCheckLimit(WebConferencingService webConferencing, int expectedLimit) throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    UploadResource resource = mock(UploadResource.class);
    when(uploadService.getUploadResource(anyString())).thenReturn(resource);
    when(resource.getStatus()).thenReturn(UploadResource.FAILED_STATUS);
    doReturn(new CallInfo(CALL_ID, "ACME demo", new UserInfo(VIEWER, "John", "Smith"), "jitsi")).when(webConferencing)
                                                                                               .getCall(CALL_ID);

    webConferencing.uploadFile(uploadInfo(), request);

    ArgumentCaptor<String> uploadId = ArgumentCaptor.forClass(String.class);
    InOrder order = inOrder(uploadService);
    order.verify(uploadService).addUploadLimit(uploadId.capture(), eq(expectedLimit));
    assertEquals(uploadId.getValue(), UUID.fromString(uploadId.getValue()).toString(), "the upload id is a random UUID");
    order.verify(uploadService).createUploadResource(uploadId.getValue(), request);
    order.verify(uploadService).removeUploadLimit(uploadId.getValue());
  }

  /**
   * The attendees of a one-to-one call are its owner and the users it was
   * placed with, read from what the call stores; guests are left out
   * (EXO-92126).
   *
   * @throws Exception never
   */
  @Test
  void theAttendeesOfAOneToOneCallAreItsOwnerAndItsUsers() throws Exception {
    when(recordingStorage.findCallId("one-to-one")).thenReturn("p_john-mary");
    doReturn(new CallInfo("p_john-mary", "John and Mary", new UserInfo("mary", "Mary", "Doe"), "jitsi")).when(service).getCall("p_john-mary");
    when(participants().findCallParts("p_john-mary")).thenReturn(List.of(part(VIEWER, UserInfo.TYPE_NAME),
                                                                        part("mary", UserInfo.TYPE_NAME),
                                                                        part("guest@example.com", GuestInfo.TYPE_NAME)));

    assertEquals(List.of("mary", VIEWER), service.getRecordingAttendees("one-to-one"));
  }

  /**
   * The attendees of a chat room call are the users the call stored when it was
   * placed, which are the room's members at that time (who actually joined is
   * not kept once the call ends), not whatever its owner resolves to when read;
   * those of a meeting are the users it invited one by one, not the members of
   * its space (EXO-92126).
   *
   * @throws Exception never
   */
  @Test
  void theAttendeesOfARoomOrAMeetingAreThoseItStores() throws Exception {
    when(recordingStorage.findCallId("room")).thenReturn("g_room");
    GroupInfo room = mock(GroupInfo.class);
    when(room.getType()).thenReturn(WebConferencingService.OWNER_TYPE_CHATROOM);
    CallInfo roomCall = new CallInfo("g_room", "Team room", room, "jitsi");
    roomCall.addParticipant(new UserInfo("everyone", "Every", "One"));
    doReturn(roomCall).when(service).getCall("g_room");
    when(participants().findCallParts("g_room")).thenReturn(List.of(part(VIEWER, UserInfo.TYPE_NAME), part("ann", UserInfo.TYPE_NAME)));
    assertEquals(List.of(VIEWER, "ann"), service.getRecordingAttendees("room"));

    when(recordingStorage.findCallId("meeting")).thenReturn("g_meeting");
    GroupInfo event = mock(GroupInfo.class);
    when(event.getType()).thenReturn(WebConferencingService.OWNER_TYPE_SPACEEVENT);
    CallInfo meeting = new CallInfo("g_meeting", "Weekly", event, "jitsi");
    meeting.addParticipant(new UserInfo("space-member", "Space", "Member"));
    doReturn(meeting).when(service).getCall("g_meeting");
    when(origins().findCallOrigins("g_meeting", WebConferencingService.OWNER_TYPE_SPACE)).thenReturn(List.of());
    when(origins().findCallOrigins("g_meeting", WebConferencingService.OWNER_TYPE_USER)).thenReturn(List.of(origin(VIEWER), origin("ann")));
    assertEquals(List.of(VIEWER, "ann"), service.getRecordingAttendees("meeting"));
  }

  /**
   * A recording gives no attendee list when it was not made in a known call,
   * when its call is a space's or a meeting that invited a whole space, both
   * open to all their members, or when it lists no one (EXO-92126).
   *
   * @throws Exception never
   */
  @Test
  void aRecordingGivesNoAttendeesWithoutAClearList() throws Exception {
    when(recordingStorage.findCallId("unstamped")).thenReturn(null);
    assertNull(service.getRecordingAttendees("unstamped"));

    when(recordingStorage.findCallId("broken")).thenThrow(new javax.jcr.RepositoryException("down"));
    assertNull(service.getRecordingAttendees("broken"));

    when(recordingStorage.findCallId("lost")).thenReturn("g_lost");
    doThrow(new InvalidCallException("lost")).when(service).getCall("g_lost");
    assertNull(service.getRecordingAttendees("lost"));

    when(recordingStorage.findCallId("space")).thenReturn("g_42");
    GroupInfo space = mock(GroupInfo.class);
    when(space.getType()).thenReturn(WebConferencingService.OWNER_TYPE_SPACE);
    doReturn(new CallInfo("g_42", "Sales", space, "jitsi")).when(service).getCall("g_42");
    assertNull(service.getRecordingAttendees("space"));

    when(recordingStorage.findCallId("all-hands")).thenReturn("g_all");
    GroupInfo event = mock(GroupInfo.class);
    when(event.getType()).thenReturn(WebConferencingService.OWNER_TYPE_SPACEEVENT);
    doReturn(new CallInfo("g_all", "All hands", event, "jitsi")).when(service).getCall("g_all");
    when(origins().findCallOrigins("g_all", WebConferencingService.OWNER_TYPE_SPACE)).thenReturn(List.of(origin("sales")));
    assertNull(service.getRecordingAttendees("all-hands"));

    when(recordingStorage.findCallId("empty-room")).thenReturn("g_empty");
    GroupInfo room = mock(GroupInfo.class);
    when(room.getType()).thenReturn(WebConferencingService.OWNER_TYPE_CHATROOM);
    doReturn(new CallInfo("g_empty", "Empty", room, "jitsi")).when(service).getCall("g_empty");
    when(participants().findCallParts("g_empty")).thenReturn(List.of(part("guest@example.com", GuestInfo.TYPE_NAME)));
    assertNull(service.getRecordingAttendees("empty-room"));
  }

  /**
   * A call listing exactly {@value WebConferencingService#MAX_RECORDING_ATTENDEES}
   * people, its owner included, still gives its attendee list; one more and it
   * gives none (EXO-92126).
   */
  @Test
  void aRecordingGivesItsAttendeesUpToTheMostACallMayList() throws Exception {
    when(recordingStorage.findCallId("full")).thenReturn("p_full");
    doReturn(new CallInfo("p_full", "Full", new UserInfo("mary", "Mary", "Doe"), "jitsi")).when(service).getCall("p_full");
    List<ParticipantEntity> full = new ArrayList<>();
    List<String> expected = new ArrayList<>(List.of("mary"));
    for (int i = 0; i < WebConferencingService.MAX_RECORDING_ATTENDEES - 1; i++) {
      full.add(part("user" + i, UserInfo.TYPE_NAME));
      expected.add("user" + i);
    }
    when(participants().findCallParts("p_full")).thenReturn(full);
    assertEquals(expected, service.getRecordingAttendees("full"));

    when(recordingStorage.findCallId("crowd")).thenReturn("p_crowd");
    doReturn(new CallInfo("p_crowd", "Everyone", new UserInfo("mary", "Mary", "Doe"), "jitsi")).when(service).getCall("p_crowd");
    List<ParticipantEntity> crowd = new ArrayList<>(full);
    crowd.add(part("one-more", UserInfo.TYPE_NAME));
    when(participants().findCallParts("p_crowd")).thenReturn(crowd);
    assertNull(service.getRecordingAttendees("crowd"));
  }

  /**
   * @return the service's participants storage, a mock
   */
  private ParticipantDAO participants() {
    return (ParticipantDAO) ReflectionTestUtils.getField(service, "participantsStorage");
  }

  /**
   * @return the service's origins storage, a mock
   */
  private OriginDAO origins() {
    return (OriginDAO) ReflectionTestUtils.getField(service, "originsStorage");
  }

  /**
   * @param id a participant's id
   * @param type its type
   * @return a stored participant of a call
   */
  private static ParticipantEntity part(String id, String type) {
    ParticipantEntity participant = new ParticipantEntity();
    participant.setId(id);
    participant.setType(type);
    return participant;
  }

  /**
   * @param id an origin's id
   * @return a stored origin of a call
   */
  private static OriginEntity origin(String id) {
    OriginEntity origin = new OriginEntity();
    origin.setId(id);
    return origin;
  }

  /**
   * Builds a service with its recording settings.
   *
   * @param uploadLimit the upload limit setting, or <code>null</code>
   * @param graceHours the grace setting, or <code>null</code>
   * @return the service
   */
  private WebConferencingService newService(String uploadLimit, String graceHours) {
    InitParams params = new InitParams();
    PropertiesParam jwt = new PropertiesParam();
    jwt.setName("jwt-configuration");
    jwt.setProperty("secret-key", "secret");
    params.addParameter(jwt);
    PropertiesParam recording = new PropertiesParam();
    recording.setName("recording-configuration");
    if (uploadLimit != null) {
      recording.setProperty("upload-limit-mb", uploadLimit);
    }
    if (graceHours != null) {
      recording.setProperty("occurrence-grace-hours", graceHours);
    }
    params.addParameter(recording);
    WebConferencingService webConferencing = new WebConferencingService(mock(OrganizationService.class),
                                                                        identityManager,
                                                                        listenerService,
                                                                        mock(SettingService.class),
                                                                        mock(CallDAO.class),
                                                                        mock(ParticipantDAO.class),
                                                                        mock(OriginDAO.class),
                                                                        mock(InviteDAO.class),
                                                                        uploadService,
                                                                        repositoryService,
                                                                        sessionProviders,
                                                                        nodeCreator,
                                                                        identityRegistry,
                                                                        mock(Authenticator.class),
                                                                        mock(ShareDocumentService.class),
                                                                        params,
                                                                        mock(LinkManager.class),
                                                                        mock(CodecInitializer.class),
                                                                        mock(InstallationSecretService.class));
    ReflectionTestUtils.setField(webConferencing, "recordingStorage", recordingStorage);
    ReflectionTestUtils.setField(webConferencing, "spaceService", spaceService);
    return webConferencing;
  }

  /**
   * The configured grace is used up to a week, the longest the agenda takes,
   * and capped there.
   */
  @Test
  void theGraceIsCappedAtAWeek() {
    assertEquals(12, newService(null, null).getRecordingGraceHours());
    assertEquals(168, newService(null, "168").getRecordingGraceHours());
    assertEquals(WebConferencingService.MAX_RECORDING_GRACE_HOURS, newService(null, "500").getRecordingGraceHours());
  }

  /**
   * The call of a recording is read for the viewer's own identity, which
   * the storage reads the file as.
   *
   * @throws Exception never
   */
  @Test
  void theCallOfARecordingIsReadAsTheViewer() throws Exception {
    Identity viewer = viewer();
    RecordingCall call = new RecordingCall(CALL_ID, "jitsi", "space_event", null, new Date());
    when(recordingStorage.findRecordingCall(viewer, "doc1")).thenReturn(call);

    assertSame(call, service.getRecordingCall("doc1", VIEWER));
  }

  /**
   * A missing file identifier is refused with its code, and a viewer with no
   * identity is refused, before the repository is read.
   *
   * @throws Exception never
   */
  @Test
  void theCallOfARecordingNeedsAFileAndAViewer() throws Exception {
    assertEquals(WebConferencingService.RECORDINGS_INVALID_DOCUMENT_ID,
                 assertThrows(IllegalArgumentException.class, () -> service.getRecordingCall(" ", VIEWER)).getMessage());
    assertEquals(WebConferencingService.RECORDINGS_NO_IDENTITY,
                 assertThrows(IllegalAccessException.class, () -> service.getRecordingCall("doc1", "nobody")).getMessage());
    assertEquals(WebConferencingService.RECORDINGS_NO_IDENTITY,
                 assertThrows(IllegalAccessException.class, () -> service.getRecordingCall("doc1", null)).getMessage());
    verify(recordingStorage, never()).findRecordingCall(any(), anyString());
  }

  /**
   * A repository failure is a storage error, its text kept out of the
   * message.
   *
   * @throws Exception never
   */
  @Test
  void aRepositoryFailureIsAStorageError() throws Exception {
    Identity viewer = viewer();
    when(recordingStorage.findRecordingCall(viewer, "doc1")).thenThrow(new RepositoryException("/Groups/spaces/sales"));

    assertEquals(WebConferencingService.RECORDINGS_STORAGE_ERROR,
                 assertThrows(IllegalStateException.class, () -> service.getRecordingCall("doc1", VIEWER)).getMessage());
  }

  /**
   * Registers the viewer's security identity.
   *
   * @return the identity
   */
  private Identity viewer() {
    Identity viewer = new Identity(VIEWER);
    lenient().when(identityRegistry.getIdentity(VIEWER)).thenReturn(viewer);
    return viewer;
  }

  /**
   * The space owning the space-event call.
   *
   * @return the space
   */
  private Space space() {
    Space space = new Space();
    space.setGroupId(GROUP_ID);
    when(spaceService.getSpaceByGroupId(GROUP_ID)).thenReturn(space);
    return space;
  }

  /**
   * A space-event call of the sales space.
   *
   * @return the call
   */
  private CallInfo spaceEventCall() {
    WebConferencingService.SpaceEventInfo owner = mock(WebConferencingService.SpaceEventInfo.class);
    lenient().when(owner.getGroupId()).thenReturn(GROUP_ID);
    return new CallInfo(CALL_ID, "ACME demo", owner, "jitsi");
  }

  /**
   * A provider of a type, active or not, reading a given call id.
   *
   * @param type the type
   * @param active whether it is active
   * @param callId the call id it reads out of any link
   * @return the provider
   */
  private CallProvider provider(String type, boolean active, String callId) {
    CallProvider provider = mock(CallProvider.class);
    lenient().when(provider.getType()).thenReturn(type);
    lenient().when(provider.isActive()).thenReturn(active);
    lenient().when(provider.findCallId(anyString())).thenReturn(callId);
    doReturn(provider).when(service).getProvider(type);
    return provider;
  }

  /**
   * The upload info of a space-event recording.
   *
   * @return the upload info
   */
  private static UploadFileInfo uploadInfo() {
    return new UploadFileInfo(CALL_ID, "42", "space_event", VIEWER, List.of(VIEWER));
  }

}
