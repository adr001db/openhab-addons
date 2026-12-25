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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;
import static org.openhab.binding.onecta.internal.constants.OnectaWaterTankConstants.*;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.thing.ThingStatus;

import com.google.gson.JsonObject;

/**
 * Tests for {@link OnectaWaterTankHandler}.
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - Test with the responses of Onecta
 */
@NonNullByDefault
public class OnectaWaterTankHandlerTest extends AbstractHandlerTest {

    private static final String EMBEDDED_ID = "2";

    private @NonNullByDefault({}) OnectaWaterTankHandler handler;

    @BeforeEach
    public void setUp() {
        unitReports(readUnit(UNIT_HEAT_PUMP));
        handler = createHandler(THING_TYPE_WATERTANK, OnectaWaterTankHandler::new, UNIT_HEAT_PUMP);
        handler.initialize();
    }

    @Test
    public void statesHaveTheUnitsOfOnecta() {
        var states = updatedStates();

        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(new QuantityType<>("43 °C"), states.get(CHANNEL_HWT_TANK_TEMPERATURE));
        assertEquals(new QuantityType<>("50 °C"), states.get(CHANNEL_HWT_SETTEMP));
        assertEquals(new QuantityType<>("30 °C"), states.get(CHANNEL_HWT_SETTEMP_MIN));
        assertEquals(new QuantityType<>("60 °C"), states.get(CHANNEL_HWT_SETTEMP_MAX));
        assertEquals(new QuantityType<>("1 °C"), states.get(CHANNEL_HWT_SETTEMP_STEP));
        assertEquals(new StringType("HEAT"), states.get(CHANNEL_HWT_OPERATION_MODE));
        assertEquals(OnOffType.ON, states.get(CHANNEL_HWT_IS_IN_ERROR_STATE));
        assertEquals(OnOffType.OFF, states.get(CHANNEL_HWT_IS_HOLIDAY_MODE_ACTIVE));
    }

    @Test
    public void commandsAreSent() throws Exception {
        setpointIsSettable(true);

        sendCommand(handler, CHANNEL_HWT_POWER, OnOffType.ON);
        sendCommand(handler, CHANNEL_HWT_POWERFUL_MODE, OnOffType.OFF);
        sendCommand(handler, CHANNEL_HWT_SETTEMP, new QuantityType<>("122 °F"));

        verify(connectionClient).setPowerOnOff(UNIT_HEAT_PUMP, EMBEDDED_ID, Enums.OnOff.ON);
        verify(connectionClient).setPowerfulModeOnOff(UNIT_HEAT_PUMP, EMBEDDED_ID, Enums.OnOff.OFF);
        verify(connectionClient).setCurrentTemperatureHotWaterSet(UNIT_HEAT_PUMP, EMBEDDED_ID, Enums.OperationMode.HEAT,
                50f);
    }

    @Test
    public void readOnlySetpointIsRejected() throws Exception {
        setpointIsSettable(false);

        sendCommand(handler, CHANNEL_HWT_SETTEMP, new QuantityType<>("45 °C"));

        verify(connectionClient, never()).setCurrentTemperatureHotWaterSet(any(), any(), any(), anyFloat());
        assertEquals(new QuantityType<>("50 °C"), updatedStates().get(CHANNEL_HWT_SETTEMP));
    }

    private void setpointIsSettable(boolean isSettable) {
        JsonObject unit = readUnit(UNIT_HEAT_PUMP);
        managementPoint(unit, "domesticHotWaterTank").getAsJsonObject("temperatureControl").getAsJsonObject("value")
                .getAsJsonObject("operationModes").getAsJsonObject("heating").getAsJsonObject("setpoints")
                .getAsJsonObject("domesticHotWaterTemperature").addProperty("settable", isSettable);
        unitReports(unit);
        handler.refreshDevice();
    }

    @Test
    public void setpointOutOfRangeIsRejected() throws Exception {
        setpointIsSettable(true);
        clearInvocations(callback);

        sendCommand(handler, CHANNEL_HWT_SETTEMP, new QuantityType<>("70 °C"));

        verify(connectionClient, never()).setCurrentTemperatureHotWaterSet(any(), any(), any(), anyFloat());
        assertEquals(new QuantityType<>("50 °C"), updatedStates().get(CHANNEL_HWT_SETTEMP));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }
}
