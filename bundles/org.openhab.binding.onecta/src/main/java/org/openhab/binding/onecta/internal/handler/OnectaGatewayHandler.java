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
package org.openhab.binding.onecta.internal.handler;

import static org.openhab.binding.onecta.internal.constants.OnectaGatewayConstants.*;
import static org.openhab.binding.onecta.internal.type.TypeHandler.*;

import java.util.function.BiConsumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.service.DataTransportService;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.library.unit.Units;
import org.openhab.core.thing.Thing;
import org.openhab.core.types.State;

/**
 * The {@link OnectaGatewayHandler} provides the data of the network interface of a unit. It does not accept commands.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaGatewayHandler extends AbstractOnectaHandler {

    public OnectaGatewayHandler(Thing thing, TimeZoneProvider timeZoneProvider) {
        super(thing, Enums.ManagementPoint.GATEWAY, timeZoneProvider);
    }

    @Override
    protected void readProperties(DataTransportService data, BiConsumer<String, @Nullable String> consumer) {
        super.readProperties(data, consumer);
        consumer.accept(Thing.PROPERTY_MODEL_ID, data.getModelInfo());
        consumer.accept(Thing.PROPERTY_SERIAL_NUMBER, data.getSerialNumber());
        consumer.accept(Thing.PROPERTY_FIRMWARE_VERSION, data.getFirmwareVersion());
        consumer.accept(Thing.PROPERTY_MAC_ADDRESS, data.getMacAddress());
        consumer.accept(PROPERTY_GW_IP_ADDRESS, data.getIpAddress());
        consumer.accept(PROPERTY_GW_SSID, data.getSsid());
        consumer.accept(PROPERTY_GW_WIFI_CONNECTION_SSID, data.getWifiConnectionSsid());
        consumer.accept(PROPERTY_GW_REGION_CODE, data.getRegionCode());
        consumer.accept(PROPERTY_GW_TIME_ZONE, data.getTimeZone());
    }

    @Override
    protected void readStates(DataTransportService data, BiConsumer<String, State> consumer) {
        consumer.accept(CHANNEL_GW_DAYLIGHTSAVINGENABLED, onOffType(data.getDaylightSavingTimeEnabled()));
        consumer.accept(CHANNEL_GW_IS_IN_ERROR_STATE, onOffType(data.getIsInErrorState()));
        consumer.accept(CHANNEL_GW_LED_ENABLED, onOffType(data.getIsLedEnabled()));
        consumer.accept(CHANNEL_GW_WIFI_CONNECTION_STRENGTH,
                quantityType(data.getWifiConnectionStrength(), Units.DECIBEL_MILLIWATTS));
    }
}
