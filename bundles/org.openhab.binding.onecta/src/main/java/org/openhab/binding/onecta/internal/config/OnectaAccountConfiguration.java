/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.onecta.internal.config;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Configuration of the account bridge.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class OnectaAccountConfiguration {

    /** Onecta allows 200 requests per day, which corresponds to one request every 432 seconds. */
    public static final int MIN_REFRESH_INTERVAL = 450;

    /** Seconds between two polls. */
    public int refreshInterval = 600;
}
