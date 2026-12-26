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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;
import static org.openhab.binding.onecta.internal.constants.OnectaGatewayConstants.*;

import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.types.UnDefType;

/**
 * Tests for {@link OnectaGatewayHandler}.
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - Test with the responses of Onecta
 */
@NonNullByDefault
public class OnectaGatewayHandlerTest extends AbstractHandlerTest {

    private OnectaGatewayHandler createInitializedHandler(String unitId) {
        unitReports(readUnit(unitId));
        OnectaGatewayHandler handler = createHandler(THING_TYPE_GATEWAY, OnectaGatewayHandler::new, unitId);
        handler.initialize();
        return handler;
    }

    @Test
    public void changingDataIsProvidedByChannels() {
        createInitializedHandler(UNIT_VERTICAL_SWING);

        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(Map.of(CHANNEL_GW_DAYLIGHTSAVINGENABLED, OnOffType.ON, //
                CHANNEL_GW_IS_IN_ERROR_STATE, OnOffType.OFF, //
                CHANNEL_GW_LED_ENABLED, OnOffType.ON, //
                CHANNEL_GW_WIFI_CONNECTION_STRENGTH, new QuantityType<>("-51 dBm")), updatedStates());
    }

    @Test
    public void staticDataIsProvidedByProperties() {
        createInitializedHandler(UNIT_VERTICAL_SWING);

        Map<String, String> properties = thing.getProperties();
        assertEquals("BRP069C4x", properties.get(Thing.PROPERTY_MODEL_ID));
        assertEquals("0000000001234567", properties.get(Thing.PROPERTY_SERIAL_NUMBER));
        assertEquals("1_24_0", properties.get(Thing.PROPERTY_FIRMWARE_VERSION));
        assertEquals("11:22:33:44:55:66", properties.get(Thing.PROPERTY_MAC_ADDRESS));
        assertEquals("192.168.0.47", properties.get(PROPERTY_GW_IP_ADDRESS));
        assertEquals("DaikinAP33905", properties.get(PROPERTY_GW_SSID));
        assertEquals("HomeWifi", properties.get(PROPERTY_GW_WIFI_CONNECTION_SSID));
        assertEquals("eu", properties.get(PROPERTY_GW_REGION_CODE));
        assertEquals("Europe/Amsterdam", properties.get(PROPERTY_GW_TIME_ZONE));
    }

    @Test
    public void missingDataIsUndefinedOrLeftOut() {
        createInitializedHandler(UNIT_HEAT_PUMP);

        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(UnDefType.UNDEF, updatedStates().get(CHANNEL_GW_WIFI_CONNECTION_STRENGTH));
        assertFalse(thing.getProperties().containsKey(PROPERTY_GW_SSID));
        assertEquals("BRP069A61", thing.getProperties().get(Thing.PROPERTY_MODEL_ID));
    }

    @Test
    public void commandsAreNotSent() {
        OnectaGatewayHandler handler = createInitializedHandler(UNIT_VERTICAL_SWING);
        clearInvocations(callback, connectionClient);

        sendCommand(handler, CHANNEL_GW_LED_ENABLED, OnOffType.OFF);

        verifyNoInteractions(connectionClient);
        assertEquals(OnOffType.ON, updatedStates().get(CHANNEL_GW_LED_ENABLED));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }
}
