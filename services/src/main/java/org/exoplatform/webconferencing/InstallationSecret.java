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

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A secret prepared by {@link InstallationSecretService}, which may not be
 * resolved yet.
 */
public class InstallationSecret {

  private final CompletableFuture<String> value;

  InstallationSecret(CompletableFuture<String> value) {
    this.value = value;
  }

  /**
   * @return the secret, or <code>null</code> when it is not resolved yet: never
   *         waits
   */
  public String get() {
    return value.getNow(null);
  }

  /**
   * @param timeout the longest to wait for the secret
   * @param unit the unit of the timeout
   * @return the secret, or <code>null</code> when it is not resolved within the
   *         timeout
   */
  public String get(long timeout, TimeUnit unit) {
    try {
      return value.get(timeout, unit);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException | TimeoutException e) {
      return null;
    }
    return null;
  }
}
