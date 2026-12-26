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
import static org.openhab.binding.onecta.internal.constants.OnectaClimateControlConstants.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.UnDefType;

import com.google.gson.JsonObject;

/**
 * Tests for {@link OnectaDeviceHandler} and the common behavior in {@link AbstractOnectaHandler}.
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - Test with the responses of Onecta
 */
@NonNullByDefault
public class OnectaDeviceHandlerTest extends AbstractHandlerTest {

    private static final String CLIMATE_CONTROL = "climateControl";
    private static final StringType UNDOCUMENTED = new StringType("SOMETHING_ELSE");

    private OnectaDeviceHandler createInitializedHandler(JsonObject unit) {
        unitReports(unit);
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new,
                unit.get("id").getAsString());
        handler.initialize();
        return handler;
    }

    private OnectaDeviceHandler createHandlerForUnit(String unitId) {
        return createInitializedHandler(readUnit(unitId));
    }

    private static JsonObject unitWithOperationMode(String unitId, String operationMode) {
        JsonObject unit = readUnit(unitId);
        managementPoint(unit, CLIMATE_CONTROL).getAsJsonObject("operationMode").addProperty("value", operationMode);
        return unit;
    }

    private static JsonObject fanSettings(JsonObject unit, String operationMode) {
        return managementPoint(unit, CLIMATE_CONTROL).getAsJsonObject("fanControl").getAsJsonObject("value")
                .getAsJsonObject("operationModes").getAsJsonObject(operationMode);
    }

    @Test
    public void statesHaveTheUnitsOfOnecta() {
        createHandlerForUnit(UNIT_VERTICAL_SWING);

        var states = updatedStates();
        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(new QuantityType<>("20 °C"), states.get(CHANNEL_AC_TEMP));
        assertEquals(new QuantityType<>("18 °C"), states.get(CHANNEL_AC_TEMPMIN));
        assertEquals(new QuantityType<>("32 °C"), states.get(CHANNEL_AC_TEMPMAX));
        assertEquals(new QuantityType<>("0.5 °C"), states.get(CHANNEL_AC_TEMPSTEP));
        assertEquals(new QuantityType<>("24 °C"), states.get(CHANNEL_INDOOR_TEMP));
        assertEquals(new QuantityType<>("55 %"), states.get(CHANNEL_INDOOR_HUMIDITY));
        assertEquals(new QuantityType<>("0.1 kWh"), states.get(String.format(CHANNEL_AC_ENERGY_COOLING_DAY, 6)));
        assertEquals(new QuantityType<>("0.2 kWh"), states.get(String.format(CHANNEL_AC_ENERGY_COOLING_WEEK, 5)));
        assertEquals(new QuantityType<>("5.9 kWh"), states.get(String.format(CHANNEL_AC_ENERGY_COOLING_MONTH, 17)));
        assertEquals(new QuantityType<>("10.8 kWh"), states.get(CHANNEL_AC_ENERGY_COOLING_CURRENT_YEAR));
        assertEquals(OnOffType.OFF, states.get(CHANNEL_AC_POWER));
        assertEquals(OnOffType.ON, states.get(CHANNEL_AC_STREAMER));
        assertEquals(OnOffType.OFF, states.get(CHANNEL_AC_HOLIDAYMODE));
        assertEquals(new StringType("COLD"), states.get(CHANNEL_AC_OPERATIONMODE));
        assertEquals(new StringType("AUTO"), states.get(CHANNEL_AC_FANSPEED));
        assertEquals(new StringType("VERTICAL"), states.get(CHANNEL_AC_FANMOVEMENT));
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_FANMOVEMENT_HOR));
        assertEquals(new StringType("SWING"), states.get(CHANNEL_AC_FANMOVEMENT_VER));
        assertEquals("Kantoor", thing.getProperties().get("name"));
    }

    @Test
    public void unknownValuesAreUndefined() {
        JsonObject unit = unitWithOperationMode(UNIT_VERTICAL_SWING, "somethingNew");
        managementPoint(unit, CLIMATE_CONTROL).getAsJsonObject("onOffMode").addProperty("value", "somethingNew");

        createInitializedHandler(unit);

        var states = updatedStates();
        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_OPERATIONMODE));
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_POWER));
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_FANSPEED));
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_TEMP));
        assertEquals(new QuantityType<>("24 °C"), states.get(CHANNEL_INDOOR_TEMP));
    }

    @Test
    public void unknownFanSpeedIsUndefined() {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        fanSettings(unit, "cooling").getAsJsonObject("fanSpeed").getAsJsonObject("currentMode").addProperty("value",
                "somethingNew");

        createInitializedHandler(unit);

        assertEquals(UnDefType.UNDEF, updatedStates().get(CHANNEL_AC_FANSPEED));
    }

    @Test
    public void incompleteDataDoesNotAffectOtherChannels() {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        unit.addProperty("id", "not a UUID");
        unit.getAsJsonArray("managementPoints").set(0, new JsonObject());
        managementPoint(unit, CLIMATE_CONTROL).add("isHolidayModeActive", new JsonObject());

        createInitializedHandler(unit);

        var states = updatedStates();
        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(UnDefType.UNDEF, states.get(CHANNEL_AC_HOLIDAYMODE));
        assertEquals(new QuantityType<>("20 °C"), states.get(CHANNEL_AC_TEMP));
    }

    @Test
    public void changedUnitIdIsUsed() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        unitReports(readUnit(UNIT_BOTH_SWINGS));

        thing.getConfiguration().put(CONFIG_PAR_UNITID, UNIT_BOTH_SWINGS);
        handler.thingUpdated(thing);

        assertEquals("Slaapkamer & Bad", thing.getProperties().get("name"));
        assertEquals(new StringType("SWING"), updatedStates().get(CHANNEL_AC_FANMOVEMENT_HOR));
    }

    @Test
    public void disposedHandlerIgnoresPollsAndCommands() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        handler.dispose();
        clearInvocations(callback, connectionClient);

        handler.refreshDevice();
        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        verifyNoInteractions(callback, connectionClient);
    }

    @Test
    public void unknownUnitIsAConfigurationError() {
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new, "missing");

        handler.initialize();

        assertEquals(ThingStatus.OFFLINE, lastStatus());
        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void missingUnitIdIsAConfigurationError() {
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new, "");

        handler.initialize();
        handler.refreshDevice();

        assertEquals(ThingStatus.OFFLINE, lastStatus());
        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void statusIsUnknownUntilTheBridgeIsOnline() {
        bridgeGets(ThingStatus.UNKNOWN);

        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        assertEquals(ThingStatus.UNKNOWN, lastStatus());

        bridgeGets(ThingStatus.ONLINE, handler);
        assertEquals(ThingStatus.ONLINE, lastStatus());
    }

    @Test
    public void offlineBridgeIsReportedAlreadyDuringTheInitialization() {
        bridgeGets(ThingStatus.OFFLINE);

        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        assertEquals(ThingStatus.OFFLINE, lastStatus());
        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, lastStatusDetail());

        bridgeGets(ThingStatus.ONLINE, handler);
        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertEquals(new QuantityType<>("20 °C"), updatedStates().get(CHANNEL_AC_TEMP));
    }

    @Test
    public void thingIsOfflineWhileTheBridgeIsOffline() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        bridgeGets(ThingStatus.OFFLINE, handler);
        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, lastStatusDetail());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        verify(connectionClient).setPowerOnOff(any(), any(), any());
        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, lastStatusDetail());
    }

    @Test
    public void bridgeDoesNotHideAConfigurationError() {
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new, "");
        handler.initialize();

        bridgeGets(ThingStatus.OFFLINE, handler);
        bridgeGets(ThingStatus.ONLINE, handler);

        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void unknownUnitStaysAConfigurationErrorAfterTheBridgeReconnected() {
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new, "missing");
        handler.initialize();

        bridgeGets(ThingStatus.OFFLINE, handler);
        bridgeGets(ThingStatus.ONLINE, handler);

        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void missingBridgeIsAConfigurationError() {
        when(callback.getBridge(any())).thenReturn(null);

        createHandlerForUnit(UNIT_VERTICAL_SWING);

        assertEquals(ThingStatus.OFFLINE, lastStatus());
        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void unitThatReturnsGetsOnlineAgain() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        when(connectionClient.getUnit(UNIT_VERTICAL_SWING)).thenReturn(null);
        handler.refreshDevice();
        assertEquals(ThingStatus.OFFLINE, lastStatus());

        unitReports(readUnit(UNIT_VERTICAL_SWING));
        handler.refreshDevice();
        assertEquals(ThingStatus.ONLINE, lastStatus());
    }

    @Test
    public void switchCommandsAreSent() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_POWERFULMODE, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_ECONOMODE, OnOffType.OFF);
        sendCommand(handler, CHANNEL_AC_STREAMER, OnOffType.OFF);

        verify(connectionClient).setPowerOnOff(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OnOff.ON);
        verify(connectionClient).setPowerfulModeOnOff(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OnOff.ON);
        verify(connectionClient).setEconoMode(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OnOff.OFF);
        verify(connectionClient).setStreamerMode(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OnOff.OFF);
    }

    @Test
    public void modeCommandsAreSent() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("FAN"));
        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_3"));

        verify(connectionClient).setCurrentOperationMode(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OperationMode.FAN);
        verify(connectionClient).setFanMode(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OperationMode.FAN,
                Enums.FanSpeed.LEVEL_3);
        verify(connectionClient).setFanLevel(UNIT_VERTICAL_SWING, CLIMATE_CONTROL, Enums.OperationMode.FAN,
                Enums.FanSpeed.LEVEL_3);
    }

    @ParameterizedTest
    @CsvSource({ "21.5 °C, 21.5", "294.65 K, 21.5", "70 °F, 21.0", "71 °F, 21.5", "21.4 °C, 21.5", "18 °C, 18",
            "32 °C, 32" })
    public void setpointIsConvertedAndRoundedToTheStepsOfTheUnit(String command, float expected) throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>(command));

        verify(connectionClient).setCurrentTemperatureRoomSet(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, expected);
    }

    @Test
    public void setpointWithoutUnitIsInCelsius() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_TEMP, new DecimalType(22.5));

        verify(connectionClient).setCurrentTemperatureRoomSet(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, 22.5f);
    }

    @ParameterizedTest
    @ValueSource(strings = { "17 °C", "33 °C", "21 °F", "21 kWh" })
    public void invalidSetpointIsRejectedAndTheOldOneRestored(String command) throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback);

        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>(command));

        verify(connectionClient, never()).setCurrentTemperatureRoomSet(any(), any(), any(), anyFloat());
        assertEquals(new QuantityType<>("20 °C"), updatedStates().get(CHANNEL_AC_TEMP));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }

    @Test
    public void setpointIsRejectedInAnOperationModeWithoutSetpoint() throws Exception {
        OnectaDeviceHandler handler = createInitializedHandler(unitWithOperationMode(UNIT_VERTICAL_SWING, "fanOnly"));

        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("20 °C"));

        verify(connectionClient, never()).setCurrentTemperatureRoomSet(any(), any(), any(), anyFloat());
        assertEquals(ThingStatus.ONLINE, lastStatus());
    }

    @Test
    public void leavingWaterSetpointsAreSent() throws Exception {
        JsonObject unit = readUnit(UNIT_HEAT_PUMP);
        setpoint(unit, "leavingWaterOffset").addProperty("settable", true);
        OnectaDeviceHandler handler = createInitializedHandler(unit);
        assertEquals(new QuantityType<>("0 °C"), updatedStates().get(CHANNEL_AC_SETPOINT_LEAVINGWATER_OFFSET));

        sendCommand(handler, CHANNEL_AC_SETPOINT_LEAVINGWATER_OFFSET, new QuantityType<>("-2 °C"));

        verify(connectionClient).setSetpointLeavingWaterOffset(eq(UNIT_HEAT_PUMP), any(), any(), eq(-2f));
    }

    @Test
    public void commandsForReadOnlySettingsAreRejected() throws Exception {
        JsonObject unit = readUnit(UNIT_HEAT_PUMP);
        JsonObject climateControl = managementPoint(unit, CLIMATE_CONTROL);
        climateControl.getAsJsonObject("onOffMode").addProperty("settable", false);
        OnectaDeviceHandler handler = createInitializedHandler(unit);

        sendCommand(handler, CHANNEL_AC_SETPOINT_LEAVINGWATER_OFFSET, new QuantityType<>("-2 °C"));
        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_STREAMER, OnOffType.ON);
        verify(connectionClient, never()).setSetpointLeavingWaterOffset(any(), any(), any(), anyFloat());
        verify(connectionClient, never()).setPowerOnOff(any(), any(), any());
        verify(connectionClient, never()).setStreamerMode(any(), any(), any());

        climateControl.getAsJsonObject("onOffMode").remove("settable");
        unitReports(unit);
        handler.refreshDevice();
        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        verify(connectionClient).setPowerOnOff(any(), any(), any());
    }

    /**
     * The gas boiler has separate setpoints for day and night.
     */
    @ParameterizedTest
    @CsvSource({ "heatingDay, HEATDAY, 21 °C", "heatingNight, HEATNIGHT, 17 °C" })
    public void setpointOfTheGasBoilerDependsOnTheTimeOfDay(String mode, String expectedMode, String expectedSetpoint) {
        JsonObject unit = unitWithOperationMode(UNIT_VERTICAL_SWING, mode);
        JsonObject operationModes = managementPoint(unit, CLIMATE_CONTROL).getAsJsonObject("temperatureControl")
                .getAsJsonObject("value").getAsJsonObject("operationModes");
        for (String operationMode : List.of("heatingDay", "heatingNight")) {
            JsonObject settings = operationModes.getAsJsonObject("heating").deepCopy();
            settings.getAsJsonObject("setpoints").getAsJsonObject("roomTemperature").addProperty("value",
                    "heatingDay".equals(operationMode) ? 21 : 17);
            operationModes.add(operationMode, settings);
        }

        createInitializedHandler(unit);

        assertEquals(new StringType(expectedMode), updatedStates().get(CHANNEL_AC_OPERATIONMODE));
        assertEquals(new QuantityType<>(expectedSetpoint), updatedStates().get(CHANNEL_AC_TEMP));
    }

    @Test
    public void unsupportedOperationModeIsRejected() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_HEAT_PUMP);

        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("FAN"));

        verify(connectionClient, never()).setCurrentOperationMode(any(), any(), any());
        assertEquals(new StringType("COLD"), updatedStates().get(CHANNEL_AC_OPERATIONMODE));
    }

    private static JsonObject setpoint(JsonObject unit, String name) {
        JsonObject climateControl = managementPoint(unit, CLIMATE_CONTROL);
        String mode = climateControl.getAsJsonObject("operationMode").get("value").getAsString();
        return climateControl.getAsJsonObject("temperatureControl").getAsJsonObject("value")
                .getAsJsonObject("operationModes").getAsJsonObject(mode).getAsJsonObject("setpoints")
                .getAsJsonObject(name);
    }

    @ParameterizedTest
    @CsvSource({ "STOPPED, STOPPED", "VERTICAL, SWING" })
    public void missingHorizontalSwingIsLeftOut(Enums.FanMovement command, Enums.FanMovementVer expected)
            throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_FANMOVEMENT, new StringType(command.name()));

        verify(connectionClient).setCurrentFanDirectionVer(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, expected);
        verify(connectionClient, never()).setCurrentFanDirectionHor(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({ "STOPPED, STOPPED, STOPPED", "HORIZONTAL, SWING, STOPPED", "VERTICAL, STOPPED, SWING",
            "VERTICAL_AND_HORIZONTAL, SWING, SWING", "VERTICAL_EXTRA, STOPPED, WINDNICE",
            "VERTICAL_AND_HORIZONTAL_EXTRA, SWING, WINDNICE" })
    public void bothSwingsAreSent(Enums.FanMovement command, Enums.FanMovementHor horizontal,
            Enums.FanMovementVer vertical) throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_BOTH_SWINGS);

        sendCommand(handler, CHANNEL_AC_FANMOVEMENT, new StringType(command.name()));

        InOrder inOrder = inOrder(connectionClient);
        inOrder.verify(connectionClient).setCurrentFanDirectionHor(UNIT_BOTH_SWINGS, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, horizontal);
        inOrder.verify(connectionClient).setCurrentFanDirectionVer(UNIT_BOTH_SWINGS, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, vertical);
    }

    @ParameterizedTest
    @CsvSource({ "HORIZONTAL", "VERTICAL_AND_HORIZONTAL", "VERTICAL_EXTRA" })
    public void swingIsRejectedAsAWholeIfTheUnitDoesNotSupportIt(String command) throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback);

        sendCommand(handler, CHANNEL_AC_FANMOVEMENT, new StringType(command));

        verify(connectionClient, never()).setCurrentFanDirectionHor(any(), any(), any(), any());
        verify(connectionClient, never()).setCurrentFanDirectionVer(any(), any(), any(), any());
        assertEquals(new StringType("VERTICAL"), updatedStates().get(CHANNEL_AC_FANMOVEMENT));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }

    @Test
    public void airflowForFloorHeatingIsSupported() throws Exception {
        JsonObject unit = unitWithOperationMode(UNIT_VERTICAL_SWING, "heating");
        fanSettings(unit, "heating").getAsJsonObject("fanDirection").getAsJsonObject("vertical")
                .getAsJsonObject("currentMode").addProperty("value", "floorHeatingAirflow");

        OnectaDeviceHandler handler = createInitializedHandler(unit);
        sendCommand(handler, CHANNEL_AC_FANMOVEMENT_VER, new StringType("FLOORHEATING"));

        assertEquals(new StringType("FLOORHEATING"), updatedStates().get(CHANNEL_AC_FANMOVEMENT_VER));
        assertEquals(UnDefType.UNDEF, updatedStates().get(CHANNEL_AC_FANMOVEMENT));
        verify(connectionClient).setCurrentFanDirectionVer(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.HEAT, Enums.FanMovementVer.FLOORHEATING);
    }

    @ParameterizedTest
    @ValueSource(strings = { CHANNEL_AC_OPERATIONMODE, CHANNEL_AC_FANSPEED, CHANNEL_AC_FANMOVEMENT,
            CHANNEL_AC_FANMOVEMENT_HOR, CHANNEL_AC_FANMOVEMENT_VER, CHANNEL_AC_POWER, CHANNEL_AC_TEMP,
            CHANNEL_AC_HOLIDAYMODE, CHANNEL_INDOOR_TEMP })
    public void unsupportedCommandOnlyRestoresTheState(String channelId) {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_BOTH_SWINGS);
        clearInvocations(callback, connectionClient);

        sendCommand(handler, channelId, UNDOCUMENTED);

        verifyNoInteractions(connectionClient);
        assertNotNull(updatedStates().get(channelId));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }

    @Test
    public void scheduledHolidayIsNotActiveYet() {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        JsonObject climateControl = managementPoint(unit, CLIMATE_CONTROL);
        climateControl.getAsJsonObject("holidayMode").getAsJsonObject("value").addProperty("enabled", true);
        createInitializedHandler(unit);
        assertEquals(OnOffType.OFF, updatedStates().get(CHANNEL_AC_HOLIDAYMODE));

        climateControl.getAsJsonObject("isHolidayModeActive").addProperty("value", true);
        createInitializedHandler(unit);
        assertEquals(OnOffType.ON, updatedStates().get(CHANNEL_AC_HOLIDAYMODE));
    }

    @Test
    public void holidayModeIsReadOnly() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(connectionClient);

        sendCommand(handler, CHANNEL_AC_HOLIDAYMODE, OnOffType.ON);

        verifyNoInteractions(connectionClient);
        assertEquals(OnOffType.OFF, updatedStates().get(CHANNEL_AC_HOLIDAYMODE));
    }

    @Test
    public void commandRefusedByOnectaDoesNotChangeTheStatus() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback);
        doThrow(new DaikinCommandRejectedException("HTTP status 400")).when(connectionClient).setPowerOnOff(any(),
                any(), any());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        assertEquals(OnOffType.OFF, updatedStates().get(CHANNEL_AC_POWER));
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
    }

    @Test
    public void communicationErrorSetsTheThingOfflineUntilTheNextPoll() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        doThrow(new DaikinCommunicationException("no route")).when(connectionClient).setPowerOnOff(any(), any(), any());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        assertEquals(ThingStatus.OFFLINE, lastStatus());
        assertEquals(ThingStatusDetail.COMMUNICATION_ERROR, lastStatusDetail());
        assertEquals(OnOffType.OFF, updatedStates().get(CHANNEL_AC_POWER));

        handler.refreshDevice();
        assertEquals(ThingStatus.ONLINE, lastStatus());
    }

    @Test
    public void rejectedCommandRestoresTheLastAcceptedValue() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("23 °C"));
        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("35 °C"));

        assertEquals(new QuantityType<>("23 °C"), updatedStates().get(CHANNEL_AC_TEMP));
    }

    @Test
    public void refreshReturnsTheAcceptedValue() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        sendCommandOfSeveral(handler, CHANNEL_AC_POWER, OnOffType.ON);

        sendCommand(handler, CHANNEL_AC_POWER, RefreshType.REFRESH);

        assertEquals(OnOffType.ON, updatedStates().get(CHANNEL_AC_POWER));
    }

    @Test
    public void acceptedValuesSurviveAChangeOfTheThing() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("HEAT"));
        clearInvocations(callback);

        handler.thingUpdated(thing);
        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("22 °C"));

        assertEquals(OnOffType.ON, updatedStates().get(CHANNEL_AC_POWER));
        verify(connectionClient).setCurrentTemperatureRoomSet(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.HEAT, 22f);
    }

    @Test
    public void operationModeCommandUpdatesTheSettingsOfTheNewMode() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        assertEquals(new QuantityType<>("18 °C"), updatedStates().get(CHANNEL_AC_TEMPMIN));

        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("HEAT"));

        assertEquals(new StringType("HEAT"), updatedStates().get(CHANNEL_AC_OPERATIONMODE));
        assertEquals(new QuantityType<>("10 °C"), updatedStates().get(CHANNEL_AC_TEMPMIN));
    }

    @Test
    public void eachAcceptedCommandChangesTheKnownState() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_BOTH_SWINGS);

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_POWERFULMODE, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_ECONOMODE, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_STREAMER, OnOffType.ON);
        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_3"));
        sendCommand(handler, CHANNEL_AC_FANMOVEMENT, new StringType("VERTICAL_EXTRA"));

        var states = updatedStates();
        assertEquals(OnOffType.ON, states.get(CHANNEL_AC_POWER));
        assertEquals(OnOffType.ON, states.get(CHANNEL_AC_POWERFULMODE));
        assertEquals(OnOffType.ON, states.get(CHANNEL_AC_ECONOMODE));
        assertEquals(OnOffType.ON, states.get(CHANNEL_AC_STREAMER));
        assertEquals(new StringType("LEVEL_3"), states.get(CHANNEL_AC_FANSPEED));
        assertEquals(new StringType("VERTICAL_EXTRA"), states.get(CHANNEL_AC_FANMOVEMENT));
        assertEquals(new StringType("STOPPED"), states.get(CHANNEL_AC_FANMOVEMENT_HOR));
        assertEquals(new StringType("WINDNICE"), states.get(CHANNEL_AC_FANMOVEMENT_VER));

        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("SILENCE"));
        assertEquals(new StringType("SILENCE"), updatedStates().get(CHANNEL_AC_FANSPEED));
    }

    @Test
    public void successiveCommandsAreFollowedByOneUpdate() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback);

        sendCommandOfSeveral(handler, CHANNEL_AC_TEMP, new QuantityType<>("21 °C"));
        // the item already shows the value of the next command
        handler.refreshDevice();
        sendCommandOfSeveral(handler, CHANNEL_AC_TEMP, new QuantityType<>("22 °C"));
        assertFalse(updatedStates().containsKey(CHANNEL_AC_TEMP));

        runScheduledUpdate();
        assertEquals(new QuantityType<>("22 °C"), updatedStates().get(CHANNEL_AC_TEMP));

        clearInvocations(callback);
        handler.refreshDevice();
        assertTrue(updatedStates().containsKey(CHANNEL_AC_TEMP));
    }

    @Test
    public void disposedHandlerDoesNotUpdateTheStates() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        sendCommandOfSeveral(handler, CHANNEL_AC_POWER, OnOffType.ON);
        clearInvocations(callback);

        handler.dispose();
        runScheduledUpdate();

        verifyNoInteractions(callback);
    }

    @Test
    public void setpointAfterAnOperationModeCommandBelongsToTheNewMode() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("HEAT"));
        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("22 °C"));

        verify(connectionClient).setCurrentTemperatureRoomSet(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.HEAT, 22f);
    }

    @Test
    public void rejectedOperationModeIsNotUsedForTheSetpoint() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        doThrow(new DaikinCommandRejectedException("HTTP status 400")).when(connectionClient)
                .setCurrentOperationMode(any(), any(), any());

        sendCommand(handler, CHANNEL_AC_OPERATIONMODE, new StringType("HEAT"));
        sendCommand(handler, CHANNEL_AC_TEMP, new QuantityType<>("22 °C"));

        verify(connectionClient).setCurrentTemperatureRoomSet(UNIT_VERTICAL_SWING, CLIMATE_CONTROL,
                Enums.OperationMode.COLD, 22f);
    }

    @Test
    public void unsupportedFanLevelIsRejectedAsAWhole() throws Exception {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        fanSettings(unit, "cooling").getAsJsonObject("fanSpeed").getAsJsonObject("modes").getAsJsonObject("fixed")
                .addProperty("maxValue", 3);
        OnectaDeviceHandler handler = createInitializedHandler(unit);

        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_4"));
        verify(connectionClient, never()).setFanMode(any(), any(), any(), any());
        assertEquals(new StringType("AUTO"), updatedStates().get(CHANNEL_AC_FANSPEED));

        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_3"));
        verify(connectionClient).setFanLevel(any(), any(), any(), any());
        assertEquals(new StringType("LEVEL_3"), updatedStates().get(CHANNEL_AC_FANSPEED));
    }

    @Test
    public void unsupportedFanModeIsRejected() throws Exception {
        OnectaDeviceHandler handler = createInitializedHandler(unitWithOperationMode(UNIT_VERTICAL_SWING, "dry"));

        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_3"));
        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("SILENCE"));

        verify(connectionClient, never()).setFanMode(any(), any(), any(), any());
        assertEquals(new StringType("AUTO"), updatedStates().get(CHANNEL_AC_FANSPEED));
    }

    @Test
    public void failedFanLevelLeavesTheAcceptedFanMode() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        doThrow(new DaikinCommunicationException("no route")).when(connectionClient).setFanLevel(any(), any(), any(),
                any());

        sendCommand(handler, CHANNEL_AC_FANSPEED, new StringType("LEVEL_5"));

        // the level of the unit for the fixed mode
        assertEquals(new StringType("LEVEL_3"), updatedStates().get(CHANNEL_AC_FANSPEED));
    }

    @Test
    public void unitWithoutCloudConnectionIsOffline() throws Exception {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        unit.getAsJsonObject("isCloudConnectionUp").addProperty("value", false);
        OnectaDeviceHandler handler = createInitializedHandler(unit);
        assertEquals(ThingStatusDetail.COMMUNICATION_ERROR, lastStatusDetail());
        assertTrue(updatedStates().isEmpty(), "the data is outdated");

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);
        assertEquals(ThingStatusDetail.COMMUNICATION_ERROR, lastStatusDetail());

        unit.remove("isCloudConnectionUp");
        unitReports(unit);
        handler.refreshDevice();
        assertEquals(ThingStatus.ONLINE, lastStatus());
        assertFalse(updatedStates().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void commandOfAFormerConfigurationDoesNotChangeTheStatus(boolean successful) throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        doAnswer(invocation -> {
            thing.getConfiguration().put(CONFIG_PAR_UNITID, "");
            handler.thingUpdated(thing);
            if (!successful) {
                throw new DaikinCommunicationException("no route");
            }
            return null;
        }).when(connectionClient).setPowerOnOff(any(), any(), any());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, lastStatusDetail());
    }

    @Test
    public void currentYearDoesNotStartWithTheFormerOne() {
        Float[] formerYear = new Float[24];
        Arrays.fill(formerYear, 1f);
        Float[] newYear = new Float[24];
        Arrays.fill(newYear, 0f);
        newYear[12] = 0.5f;
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        // the times are one hour later in the time zone of openHAB
        assertCurrentYear("12 kWh", handler, formerYear, "2026-12-31T22:59:00Z");
        assertCurrentYear("0 kWh", handler, formerYear, "2026-12-31T23:00:00Z");
        assertCurrentYear("0 kWh", handler, formerYear, "2027-01-01T02:59:00Z");
        assertCurrentYear("0.5 kWh", handler, newYear, "2027-01-01T01:30:00Z");
        assertCurrentYear("0.5 kWh", handler, newYear, "2027-01-01T03:00:00Z");
        assertCurrentYear("12 kWh", handler, formerYear, "2027-12-31T01:00:00Z");
    }

    private static void assertCurrentYear(String expected, OnectaDeviceHandler handler, Float[] monthly, String time) {
        assertEquals(new QuantityType<>(expected), handler.getCurrentYearConsumption(monthly, Instant.parse(time)));
    }

    @Test
    public void currentDayIsTheDayTheDataWasReceived() {
        Float[] formerWeek = new Float[14];
        for (int i = 0; i < formerWeek.length; i++) {
            formerWeek[i] = (float) i;
        }
        Float[] newWeek = Arrays.copyOf(Arrays.copyOf(formerWeek, 8), 14);
        Float[] emptyWeek = Arrays.copyOf(formerWeek, 14);
        Arrays.fill(emptyWeek, 7, 14, null);
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);

        // Sunday and Monday, the times are one hour later in the time zone of openHAB
        assertCurrentDay("13 kWh", handler, formerWeek, "2026-12-20T22:59:00Z");
        assertCurrentDay("0 kWh", handler, formerWeek, "2026-12-20T23:00:00Z");
        assertCurrentDay("0 kWh", handler, formerWeek, "2026-12-21T02:59:00Z");
        assertCurrentDay("0 kWh", handler, emptyWeek, "2026-12-21T01:30:00Z");
        assertCurrentDay("7 kWh", handler, newWeek, "2026-12-21T01:30:00Z");
        assertCurrentDay("7 kWh", handler, newWeek, "2026-12-21T03:00:00Z");
        // Tuesday
        assertCurrentDay("0 kWh", handler, newWeek, "2026-12-21T23:00:00Z");
        assertCurrentDay("8 kWh", handler, formerWeek, "2026-12-22T01:00:00Z");
        assertEquals(UnDefType.UNDEF, handler.getCurrentDayConsumption(newWeek, Instant.parse("2026-12-22T03:00:00Z")));
        assertEquals(UnDefType.UNDEF, handler.getCurrentDayConsumption(newWeek, null));
    }

    private static void assertCurrentDay(String expected, OnectaDeviceHandler handler, Float[] weekly, String time) {
        assertEquals(new QuantityType<>(expected), handler.getCurrentDayConsumption(weekly, Instant.parse(time)));
    }

    @Test
    public void failedCommandKeepsTheStatusOfTheBridge() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        when(bridge.getStatus()).thenReturn(ThingStatus.OFFLINE);
        handler.bridgeStatusChanged(new ThingStatusInfo(ThingStatus.OFFLINE, ThingStatusDetail.NONE, null));
        doThrow(new DaikinCommunicationException("no route")).when(connectionClient).setPowerOnOff(any(), any(), any());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, lastStatusDetail());
    }

    @Test
    public void exceededRateLimitDoesNotAffectTheStatus() throws Exception {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback);
        doThrow(new DaikinRateLimitException(Duration.ofSeconds(20))).when(connectionClient).setPowerOnOff(any(), any(),
                any());

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        assertTrue(updatedStatuses().isEmpty(), "the unit is still connected");
    }

    @Test
    public void refreshUpdatesOnlyTheRequestedChannel() {
        OnectaDeviceHandler handler = createHandlerForUnit(UNIT_VERTICAL_SWING);
        clearInvocations(callback, connectionClient);

        sendCommand(handler, CHANNEL_AC_TEMP, RefreshType.REFRESH);

        assertEquals(Map.of(CHANNEL_AC_TEMP, new QuantityType<>("20 °C")), updatedStates());
        assertTrue(updatedStatuses().isEmpty(), "the status must not change");
        verifyNoInteractions(connectionClient);
    }

    @ParameterizedTest
    @ValueSource(strings = { "REFRESH", "ON" })
    public void commandsWithoutDataDoNotFail(String command) {
        when(bridge.getStatus()).thenReturn(ThingStatus.OFFLINE);
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new, "unit");
        Command parsedCommand = "ON".equals(command) ? OnOffType.ON : RefreshType.REFRESH;

        assertDoesNotThrow(() -> sendCommand(handler, CHANNEL_AC_POWER, parsedCommand));
        handler.initialize();
        sendCommand(handler, CHANNEL_AC_POWER, parsedCommand);

        assertTrue(updatedStates().isEmpty());
        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, lastStatusDetail());
    }

    @Test
    public void consumptionOfTheCurrentYearNeedsTheDataOfBothYears() {
        JsonObject unit = readUnit(UNIT_VERTICAL_SWING);
        managementPoint(unit, CLIMATE_CONTROL).getAsJsonObject("consumptionData").getAsJsonObject("value")
                .getAsJsonObject("electrical").getAsJsonObject("cooling").getAsJsonArray("m").remove(23);

        createInitializedHandler(unit);

        assertEquals(UnDefType.UNDEF, updatedStates().get(CHANNEL_AC_ENERGY_COOLING_CURRENT_YEAR));
    }

    @Test
    public void refreshDelayIsTheSettlingTimeOfACommand() {
        OnectaDeviceHandler handler = createHandler(THING_TYPE_CLIMATECONTROL, OnectaDeviceHandler::new,
                UNIT_VERTICAL_SWING);
        unitReports(readUnit(UNIT_VERTICAL_SWING));
        thing.getConfiguration().put("refreshDelay", 20);
        handler.initialize();

        sendCommand(handler, CHANNEL_AC_POWER, OnOffType.ON);

        verify(connectionClient).applyAcceptedChange(eq(UNIT_VERTICAL_SWING), eq(Duration.ofSeconds(20)), any());
    }

    @Test
    public void missingConsumptionIsUndefined() {
        createHandlerForUnit(UNIT_HEAT_PUMP);

        var states = updatedStates();
        assertEquals(UnDefType.UNDEF, states.get(String.format(CHANNEL_AC_ENERGY_HEATING_DAY, 23)));
        assertEquals(UnDefType.UNDEF, states.get(String.format(CHANNEL_AC_ENERGY_HEATING_WEEK, 13)));
        assertEquals(UnDefType.UNDEF, states.get(String.format(CHANNEL_AC_ENERGY_HEATING_MONTH, 23)));
    }

    private void bridgeGets(ThingStatus status) {
        lenient().when(bridge.getStatus()).thenReturn(status);
    }

    private void bridgeGets(ThingStatus status, OnectaDeviceHandler handler) {
        bridgeGets(status);
        handler.bridgeStatusChanged(new ThingStatusInfo(status, ThingStatusDetail.NONE, null));
    }
}
