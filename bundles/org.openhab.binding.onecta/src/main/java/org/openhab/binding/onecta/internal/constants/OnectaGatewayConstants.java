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
package org.openhab.binding.onecta.internal.constants;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * The {@link OnectaGatewayConstants} class defines common constants, which are
 * used across the whole binding.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaGatewayConstants {
    // List of all properties that are not defined by the core
    public static final String PROPERTY_GW_IP_ADDRESS = "ipAddress";
    public static final String PROPERTY_GW_SSID = "ssid";
    public static final String PROPERTY_GW_WIFI_CONNECTION_SSID = "wifiConnectionSsid";
    public static final String PROPERTY_GW_REGION_CODE = "regionCode";
    public static final String PROPERTY_GW_TIME_ZONE = "timeZone";

    // List of all Channel ids
    public static final String CHANNEL_GW_DAYLIGHTSAVINGENABLED = "basic#daylight-savingtime-enabled";
    public static final String CHANNEL_GW_IS_IN_ERROR_STATE = "basic#is-in-error-state";
    public static final String CHANNEL_GW_LED_ENABLED = "basic#led-enabled";
    public static final String CHANNEL_GW_WIFI_CONNECTION_STRENGTH = "basic#wifi-connection-strength";
}
