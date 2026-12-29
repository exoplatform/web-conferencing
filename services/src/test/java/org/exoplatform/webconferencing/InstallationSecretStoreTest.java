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
package org.exoplatform.webconferencing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManagerFactory;

import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.exoplatform.commons.api.persistence.DataInitializer;
import org.exoplatform.commons.event.impl.EventManagerImpl;
import org.exoplatform.commons.persistence.impl.EntityManagerService;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.component.ComponentRequestLifecycle;
import org.exoplatform.settings.jpa.JPASettingServiceImpl;
import org.exoplatform.settings.jpa.dao.SettingContextDAO;
import org.exoplatform.settings.jpa.dao.SettingScopeDAO;
import org.exoplatform.settings.jpa.dao.SettingsDAO;
import org.exoplatform.settings.jpa.entity.ContextEntity;
import org.exoplatform.settings.jpa.entity.ScopeEntity;
import org.exoplatform.settings.jpa.entity.SettingsEntity;
import org.exoplatform.web.security.codec.AbstractCodec;
import org.exoplatform.web.security.codec.CodecInitializer;
import org.exoplatform.web.security.codec.JCASymmetricCodecBuilder;

/**
 * A generated secret is stored by the platform's settings service on HSQLDB,
 * encrypted with a platform codec, once for all the nodes.
 */
class InstallationSecretStoreTest {

  private static final String             URL       = "jdbc:hsqldb:mem:wbc-installation-secret";

  private static final String             NAME      = "a.secret.name";

  private final List<InstallationSecretService> nodes = new ArrayList<>();

  @TempDir
  private Path                            directory;

  private Connection                      connection;

  private EntityManagerFactory            entityManagerFactory;

  private ExoContainerContext             containerContext;

  private JPASettingServiceImpl           settingService;

  private CodecInitializer                codecInitializer;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() throws Exception {
    connection = DriverManager.getConnection(URL, "sa", "");
    new Liquibase("db/changelog/settings.db.changelog-1.0.0.xml",
                  new ClassLoaderResourceAccessor(),
                  new JdbcConnection(connection)).update();
    entityManagerFactory = new Configuration().addAnnotatedClass(SettingsEntity.class)
                                              .addAnnotatedClass(ContextEntity.class)
                                              .addAnnotatedClass(ScopeEntity.class)
                                              .setProperty("hibernate.connection.url", URL)
                                              .setProperty("hibernate.connection.username", "sa")
                                              .setProperty("hibernate.connection.password", "")
                                              .buildSessionFactory();
    EntityManagerService entityManagerService = new EntityManagerService(entityManagerFactory, new Properties());
    ExoContainer container = mock(ExoContainer.class);
    when(container.getComponentInstanceOfType(EntityManagerService.class)).thenReturn(entityManagerService);
    when(container.getComponentInstancesOfType(ComponentRequestLifecycle.class)).thenReturn(List.of(entityManagerService));
    containerContext = mock(ExoContainerContext.class);
    when(containerContext.getContainer()).thenReturn(container);
    settingService = new JPASettingServiceImpl(new SettingsDAO(),
                                               new SettingContextDAO(),
                                               new SettingScopeDAO(),
                                               mock(EventManagerImpl.class),
                                               mock(DataInitializer.class));
    codecInitializer = mock(CodecInitializer.class);
    when(codecInitializer.getCodec()).thenReturn(codec());
  }

  @AfterEach
  void tearDown() throws Exception {
    nodes.forEach(InstallationSecretService::stop);
    entityManagerFactory.close();
    connection.createStatement().execute("SHUTDOWN");
    connection.close();
  }

  @Test
  void anEmptyDatabaseGetsOneEncryptedValue() throws Exception {
    String secret = prepare().get(10, TimeUnit.SECONDS);

    assertNotNull(secret);
    assertTrue(Base64.getUrlDecoder().decode(secret).length == 32);
    List<String> rows = storedValues();
    assertEquals(1, rows.size());
    assertFalse(rows.get(0).contains(secret));
  }

  @Test
  void anotherNodeReadsTheSameValue() throws Exception {
    String first = prepare().get(10, TimeUnit.SECONDS);
    String second = prepare().get(10, TimeUnit.SECONDS);

    assertNotNull(first);
    assertTrue(first.equals(second));
    assertEquals(1, storedValues().size());
  }

  @Test
  void nodesStartingAtOnceKeepTheSameValue() throws Exception {
    InstallationSecret firstSecret = prepare();
    InstallationSecret secondSecret = prepare();

    String first = firstSecret.get(10, TimeUnit.SECONDS);
    String second = secondSecret.get(10, TimeUnit.SECONDS);

    assertNotNull(first);
    assertTrue(first.equals(second));
    assertEquals(1, storedValues().size());
  }

  private InstallationSecret prepare() {
    InstallationSecretService node = new InstallationSecretService(containerContext, settingService, codecInitializer, 50);
    nodes.add(node);
    node.start();
    return node.prepare(NAME, null);
  }

  private List<String> storedValues() throws Exception {
    List<String> values = new ArrayList<>();
    try (ResultSet rows = connection.createStatement().executeQuery("SELECT VALUE FROM STG_SETTINGS")) {
      while (rows.next()) {
        values.add(rows.getString(1));
      }
    }
    return values;
  }

  private AbstractCodec codec() throws Exception {
    Path keyStore = directory.resolve("key.jceks");
    javax.crypto.KeyGenerator generator = javax.crypto.KeyGenerator.getInstance("AES");
    generator.init(128);
    java.security.KeyStore store = java.security.KeyStore.getInstance("JCEKS");
    store.load((InputStream) null, null);
    char[] password = java.util.UUID.randomUUID().toString().toCharArray();
    store.setKeyEntry("key", generator.generateKey(), password, null);
    try (var output = Files.newOutputStream(keyStore)) {
      store.store(output, password);
    }
    return new JCASymmetricCodecBuilder().build(Map.of("gatein.codec.jca.symmetric.keyalg", "AES",
                                                       "gatein.codec.jca.symmetric.keystore", "key.jceks",
                                                       "gatein.codec.jca.symmetric.storetype", "JCEKS",
                                                       "gatein.codec.jca.symmetric.alias", "key",
                                                       "gatein.codec.jca.symmetric.keypass", new String(password),
                                                       "gatein.codec.jca.symmetric.storepass", new String(password),
                                                       "gatein.codec.config.basedir", directory.toString()));
  }
}
