/*
 * Copyright (C) 2022 eXo Platform SAS.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.exoplatform.webconferencing.notification.provider;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.annotation.TemplateConfig;
import org.exoplatform.commons.api.notification.annotation.TemplateConfigs;
import org.exoplatform.commons.api.notification.channel.template.AbstractTemplateBuilder;
import org.exoplatform.commons.api.notification.channel.template.TemplateProvider;
import org.exoplatform.commons.api.notification.model.MessageInfo;
import org.exoplatform.commons.api.notification.model.NotificationInfo;
import org.exoplatform.commons.api.notification.model.PluginKey;
import org.exoplatform.commons.api.notification.service.template.TemplateContext;
import org.exoplatform.commons.notification.mail.MailPalette;
import org.exoplatform.commons.notification.template.TemplateUtils;
import org.exoplatform.commons.utils.HTMLEntityEncoder;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.social.notification.LinkProviderUtils;
import org.exoplatform.social.notification.plugin.SocialNotificationUtils;
import org.exoplatform.webconferencing.notification.plugin.CallRecordingPlugin;
import org.exoplatform.webconferencing.notification.plugin.DeclinedCallPlugin;
import org.exoplatform.webconferencing.notification.plugin.MissedCallPlugin;
import org.exoplatform.webconferencing.notification.utils.NotificationConstants;
import org.exoplatform.webconferencing.notification.utils.RecordingNotificationUtils;

import java.time.ZoneId;


@TemplateConfigs(templates = {
    @TemplateConfig(pluginId = CallRecordingPlugin.ID, template = "war:/notification/templates/mail/CallRecordingPlugin.gtmpl"),
    @TemplateConfig(pluginId = MissedCallPlugin.ID, template = "war:/notification/templates/mail/MissedCallPlugin.gtmpl"),
    @TemplateConfig(pluginId = DeclinedCallPlugin.ID, template = "war:/notification/templates/mail/DeclinedCallPlugin.gtmpl") })
public class MailTemplateProvider extends TemplateProvider {

  /**
   * Creates the provider and registers the recording notification's mail builder.
   *
   * @param initParams the provider's parameters
   */
  public MailTemplateProvider(InitParams initParams) {
    super(initParams);
    this.templateBuilders.put(PluginKey.key(CallRecordingPlugin.ID), new TemplateBuilder());
    this.templateBuilders.put(PluginKey.key(MissedCallPlugin.ID), new MissedCallTemplateBuilder(getChannelKey()));
    this.templateBuilders.put(PluginKey.key(DeclinedCallPlugin.ID), new DeclinedCallTemplateBuilder(getChannelKey()));
  }

  /**
   * Builds the recording notification's mail.
   */
  private class TemplateBuilder extends AbstractTemplateBuilder {

    /**
     * Fills the mail template with the recording's status, file, link, the
     * meeting's owner, title and start date, encoded for HTML.
     *
     * @param notificationContext the context holding the notification
     * @return the mail's subject and body
     */
    @Override
    protected MessageInfo makeMessage(NotificationContext notificationContext) {
      NotificationInfo notificationInfo = notificationContext.getNotificationInfo();
      String pluginId = notificationInfo.getKey().getId();

      String language = getLanguage(notificationInfo);
      HTMLEntityEncoder encoder = HTMLEntityEncoder.getInstance();
      TemplateContext templateContext = TemplateContext.newChannelInstance(getChannelKey(), pluginId, language);
      String recordingStatus = notificationInfo.getValueOwnerParameter(NotificationConstants.RECORDING_STATUS.getKey());
      String fileName = notificationInfo.getValueOwnerParameter(NotificationConstants.FILE_NAME.getKey());
      String fileUrl = notificationInfo.getValueOwnerParameter(NotificationConstants.RECORDED_FILE_URL.getKey());
      String avatarUrl = notificationInfo.getValueOwnerParameter(NotificationConstants.AVATAR_URL.getKey());
      String callOwner = notificationInfo.getValueOwnerParameter(NotificationConstants.CALL_OWNER.getKey());
      String callTitle = notificationInfo.getValueOwnerParameter(NotificationConstants.CALL_TITLE.getKey());
      String callStartDate =
                           RecordingNotificationUtils.formatCallStartDate(notificationInfo.getValueOwnerParameter(NotificationConstants.CALL_START_DATE.getKey()),
                                                                          language,
                                                                          ZoneId.systemDefault());
      templateContext.put("RECORDING_STATUS", encoder.encode(recordingStatus));
      templateContext.put("FILE_URL", encoder.encode(fileUrl));
      templateContext.put("FILE_NAME", encoder.encode(fileName));
      templateContext.put("AVATAR_URL", encoder.encode(avatarUrl));
      templateContext.put("CALL_OWNER", encoder.encode(callOwner));
      templateContext.put("CALL_TITLE", callTitle == null ? "" : encoder.encode(callTitle));
      templateContext.put("CALL_START_DATE", encoder.encode(callStartDate));
      String user = notificationInfo.getTo();
      templateContext.put("USER", encoder.encode(user));
      // the mail is written on the recipient's palette
      MailPalette.bind(templateContext, user);
      templateContext.put("NOTIFICATION_ID", notificationInfo.getId());
      templateContext.put("COMPANY_LINK", LinkProviderUtils.getBaseUrl());
      // the first name of the receiver and the link to its notification settings, as the other notifications have
      SocialNotificationUtils.addFooterAndFirstName(notificationInfo.getTo(), templateContext);

      String subject = TemplateUtils.processSubject(templateContext);
      String body = TemplateUtils.processGroovy(templateContext);

      notificationContext.setException(templateContext.getException());
      MessageInfo messageInfo = new MessageInfo();
      return messageInfo.subject(subject).body(body).end();
    }
  }

}
