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
package org.openhab.binding.onecta.internal.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 *
 * @author Alexander Drent - Initial contribution
 *
 */

@ExtendWith(MockitoExtension.class)
public class DataTransportServiceTest {

    private static final String VERTICAL_ONLY = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
    private static final String BOTH_DIRECTIONS = "5e41c4af-a5b8-4175-ac76-a1b2c3d4e5f6";
    private static final String HEAT_PUMP = "c9cd8376-a32d-423b-acff-a1b2c3d4e5f6";

    private static final Duration SETTLING_TIME = Duration.ofSeconds(15);

    private DataTransportService dataTransportService;
    private String jsonString;
    private static JsonArray rawData = new JsonArray();
    private static Units onectaData = new Units(List.of());

    @Mock
    private OnectaConnectionClient onectaConnectionClientMock;

    @BeforeEach
    public void setUp() throws IOException {
        jsonString = new String(Files.readAllBytes(Paths.get("src/test/resources/aircoUnits.json")),
                StandardCharsets.UTF_8);
        rawData = JsonParser.parseString(jsonString).getAsJsonArray();
        onectaData = new Units(List.of(new Gson().fromJson(jsonString, Unit[].class)));
        lenient().doAnswer(invocation -> {
            Consumer<Unit> change = invocation.getArgument(2);
            change.accept(onectaData.findById(invocation.getArgument(0)));
            return null;
        }).when(onectaConnectionClientMock).applyAcceptedChange(any(), eq(SETTLING_TIME), any());
    }

    @Test
    public void firstClimateControlTest() {
        final String unitId = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);

        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        assertEquals(true, dataTransportService.isAvailable());
        assertEquals(Enums.OperationMode.COLD, dataTransportService.getCurrentOperationMode());
        assertEquals(Enums.FanSpeed.AUTO, dataTransportService.getCurrentFanspeed());
        assertNull(dataTransportService.getCurrentFanDirectionHor());
        assertEquals(Enums.FanMovementVer.SWING, dataTransportService.getCurrentFanDirectionVer());
        assertEquals(Enums.FanMovement.VERTICAL, dataTransportService.getCurrentFanDirection());
        assertEquals("off", dataTransportService.getPowerOnOff());
        assertEquals("off", dataTransportService.getPowerfulModeOnOff());
        assertEquals("off", dataTransportService.getEconoMode());
        assertEquals("Kantoor", dataTransportService.getUnitName());
        assertEquals((float) 20.0, dataTransportService.getCurrentTemperatureSet());
        assertEquals((float) 18.0, dataTransportService.getCurrentTemperatureSetMin());
        assertEquals((float) 32.0, dataTransportService.getCurrentTemperatureSetMax());
        assertEquals((float) 0.5, dataTransportService.getCurrentTemperatureSetStep());
        assertEquals(null, dataTransportService.getCurrentTankTemperatureSet());
        assertEquals(null, dataTransportService.getCurrentTankTemperatureSetMax());
        assertEquals(null, dataTransportService.getCurrentTankTemperatureSetMin());
        assertEquals((float) 24.0, dataTransportService.getIndoorTemperature());

        assertEquals((float) 55.0, dataTransportService.getIndoorHumidity());
        assertEquals("2023-07-30T08:31:10.853Z", dataTransportService.getTimeStamp().toString());
        assertEquals("on", dataTransportService.getStreamerMode());
        assertEquals(false, dataTransportService.getHolidayMode());

        assertEquals(false, dataTransportService.getIsHolidayModeActive());
        assertEquals(false, dataTransportService.getIsHolidayModeActive());
        assertEquals(null, dataTransportService.getIsInEmergencyState());

        assertArrayEquals((new Float[] { 0f, 0f, 0f, 0f, 0f, 0f, 0.1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0.1f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f }), dataTransportService.getConsumptionCoolingDay());
        assertArrayEquals(
                (new Float[] { 0.2f, 0.1f, 0.1f, 0.1f, 0.1f, 0.2f, 0.1f, 0.1f, 0.1f, 0.1f, 0.2f, 0.1f, 0.1f, 0.1f }),
                dataTransportService.getConsumptionCoolingWeek());
        assertArrayEquals((new Float[] { 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1.2f, 5.9f,
                3.7f, 0f, 0f, 0f, 0f, 0f }), dataTransportService.getConsumptionCoolingMonth());
        assertArrayEquals((new Float[] { 1f, 2f, 3f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f }), dataTransportService.getConsumptionHeatingDay());
        assertArrayEquals((new Float[] { 4f, 5f, 6f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f }),
                dataTransportService.getConsumptionHeatingWeek());
        assertArrayEquals((new Float[] { 0f, 2f, 3f, 4f, 5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1.2f, 5.9f, 0f,
                0f, 0f, 0f, 0f, 0f }), dataTransportService.getConsumptionHeatingMonth());
    }

    @Test
    public void secondClimateControlTest() {
        final String unitId = "5e41c4af-a5b8-4175-ac76-a1b2c3d4e5f6";
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        assertEquals(Enums.FanSpeed.LEVEL_5, dataTransportService.getCurrentFanspeed());
        assertEquals(Enums.FanMovementHor.SWING, dataTransportService.getCurrentFanDirectionHor());

        assertEquals(null, dataTransportService.getCurrentTankTemperatureSet());
    }

    @Test
    public void firstGatewayControlTest() {
        final String unitId = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.GATEWAY, SETTLING_TIME,
                () -> onectaConnectionClientMock);

        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        assertEquals(true, dataTransportService.getDaylightSavingTimeEnabled());
        assertEquals("1_24_0", dataTransportService.getFirmwareVersion());
        assertEquals(false, dataTransportService.getIsInErrorState());
        assertEquals("foutje", dataTransportService.getErrorCode());
        assertEquals(false, dataTransportService.getIsInErrorState());
        assertEquals(false, dataTransportService.getIsInInstallerState());
        assertEquals(true, dataTransportService.getIsInWarningState());
        assertEquals(true, dataTransportService.getIsLedEnabled());
        assertEquals("eu", dataTransportService.getRegionCode());
        assertEquals("0000000001234567", dataTransportService.getSerialNumber());
        assertEquals("DaikinAP33905", dataTransportService.getSsid());
        assertEquals("Europe/Amsterdam", dataTransportService.getTimeZone());
        assertEquals("HomeWifi", dataTransportService.getWifiConnectionSsid());
        assertEquals(-51, dataTransportService.getWifiConnectionStrength());
        assertEquals("BRP069C4x", dataTransportService.getModelInfo());
    }

    @Test
    public void hotWaterTankCLIMATECONTROLTest() {
        final String unitId = "c9cd8376-a32d-423b-acff-a1b2c3d4e5f6";
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.WATERTANK, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        assertEquals((float) 50.0, dataTransportService.getCurrentTankTemperatureSet());
        assertEquals((float) 30.0, dataTransportService.getCurrentTankTemperatureSetMin());
        assertEquals((float) 60.0, dataTransportService.getCurrentTankTemperatureSetMax());
        assertEquals((float) 1.0, dataTransportService.getCurrentTankTemperatureSetStep());

        assertEquals(null, dataTransportService.getCurrentTemperatureSetStep());
        assertEquals(null, dataTransportService.getCurrentTemperatureSetMin());
        assertEquals(null, dataTransportService.getCurrentTemperatureSet());
        assertEquals(null, dataTransportService.getLeavingWaterTemperature());
        assertEquals(null, dataTransportService.getSetpointLeavingWaterTemperature());
        assertEquals(null, dataTransportService.getSetpointLeavingWaterOffset());
        assertEquals(null, dataTransportService.getSetpointLeavingWaterOffset());
        assertEquals(null, dataTransportService.getIndoorTemperature());
        assertEquals((float) 43.0, dataTransportService.getTankTemperature());
        assertEquals(null, dataTransportService.getIndoorHumidity());
        assertEquals("2023-07-20T16:16:16.499Z", dataTransportService.getTimeStamp().toString());
        assertEquals((float) 30.0, dataTransportService.getOutdoorTemperature());
        assertEquals(null, dataTransportService.getStreamerMode());
        assertEquals(null, dataTransportService.getHolidayMode());

        dataTransportService = new DataTransportService("c9cd8376-a32d-423b-acff-a1b2c3d4e5f6",
                Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME, () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit("c9cd8376-a32d-423b-acff-a1b2c3d4e5f6"))
                .thenReturn(onectaData.findById("c9cd8376-a32d-423b-acff-a1b2c3d4e5f6"));
        dataTransportService.refreshUnit();

        assertEquals(null, dataTransportService.getCurrentTankTemperatureSetStep());
        assertEquals((float) 10.0, dataTransportService.getLeavingWaterTemperature());
        assertEquals((float) 10.0, dataTransportService.getSetpointLeavingWaterTemperature());
        assertEquals((float) 0.0, dataTransportService.getSetpointLeavingWaterOffset());
        assertEquals((float) 28.0, dataTransportService.getIndoorTemperature());
        assertEquals(null, dataTransportService.getTankTemperature());

        assertEquals((float) 30.0, dataTransportService.getOutdoorTemperature());
        assertEquals(false, dataTransportService.getIsInEmergencyState());
    }

    @Test
    public void settersClimatecontrolTest() throws DaikinCommunicationException {
        final String unitId = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
        final Enums.ManagementPoint managementPoint = Enums.ManagementPoint.CLIMATECONTROL;

        dataTransportService = new DataTransportService(unitId, managementPoint, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        dataTransportService.setCurrentOperationMode(Enums.OperationMode.AUTO);
        verify(onectaConnectionClientMock).setCurrentOperationMode(unitId, managementPoint.getValue(),
                Enums.OperationMode.AUTO);

        dataTransportService.setFanSpeed(Enums.FanSpeed.LEVEL_3);
        verify(onectaConnectionClientMock).setFanLevel(unitId, managementPoint.getValue(), Enums.OperationMode.AUTO,
                Enums.FanSpeed.LEVEL_3);

        dataTransportService.setPowerOnOff(Enums.OnOff.OFF);
        verify(onectaConnectionClientMock).setPowerOnOff(unitId, managementPoint.getValue(), Enums.OnOff.OFF);

        dataTransportService.setPowerfulModeOnOff(Enums.OnOff.OFF);
        verify(onectaConnectionClientMock).setPowerfulModeOnOff(unitId, managementPoint.getValue(), Enums.OnOff.OFF);

        dataTransportService.setEconoMode(Enums.OnOff.OFF);
        verify(onectaConnectionClientMock).setEconoMode(unitId, managementPoint.getValue(), Enums.OnOff.OFF);

        dataTransportService.setStreamerMode(Enums.OnOff.OFF);
        verify(onectaConnectionClientMock).setStreamerMode(unitId, managementPoint.getValue(), Enums.OnOff.OFF);

        dataTransportService.setCurrentTemperatureSet(20f);
        assertThrows(DaikinCommandRejectedException.class, () -> dataTransportService.setCurrentTemperatureSet(50f));
        verify(onectaConnectionClientMock, times(1)).setCurrentTemperatureRoomSet(unitId, managementPoint.getValue(),
                Enums.OperationMode.AUTO, 20f);
    }

    @Test
    public void settersWaterTankCLIMATECONTROLTest() throws DaikinCommunicationException {
        allowAllCommands();
        final String unitId = "c9cd8376-a32d-423b-acff-a1b2c3d4e5f6";
        final Enums.ManagementPoint managementPoint = Enums.ManagementPoint.WATERTANK;

        dataTransportService = new DataTransportService(unitId, managementPoint, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));

        dataTransportService.refreshUnit();

        dataTransportService.setCurrentTankTemperatureSet(45f);
        verify(onectaConnectionClientMock).setCurrentTemperatureHotWaterSet(unitId, "2", Enums.OperationMode.HEAT, 45f);

        assertThrows(DaikinCommandRejectedException.class,
                () -> dataTransportService.setCurrentTankTemperatureSet(20f));
        assertThrows(DaikinCommandRejectedException.class,
                () -> dataTransportService.setCurrentTankTemperatureSet(90f));
        // the tank has no leaving water
        assertThrows(DaikinCommandRejectedException.class,
                () -> dataTransportService.setSetpointLeavingWaterTemperature(45f));
        verify(onectaConnectionClientMock, times(1)).setCurrentTemperatureHotWaterSet(any(), any(), any(), anyFloat());
        verify(onectaConnectionClientMock, never()).setSetpointLeavingWaterTemperature(any(), any(), any(), anyFloat());
        assertEquals(45f, dataTransportService.getCurrentTankTemperatureSet());
    }

    @Test
    public void leavingWaterSetpointsAreSent() throws DaikinCommunicationException {
        allowAllCommands();
        useReportedUnit(HEAT_PUMP);

        dataTransportService.setSetpointLeavingWaterTemperature(12f);
        dataTransportService.setSetpointLeavingWaterOffset(-3f);

        verify(onectaConnectionClientMock).setSetpointLeavingWaterTemperature(HEAT_PUMP, "1", Enums.OperationMode.COLD,
                12f);
        verify(onectaConnectionClientMock).setSetpointLeavingWaterOffset(HEAT_PUMP, "1", Enums.OperationMode.COLD, -3f);
        assertEquals(12f, dataTransportService.getSetpointLeavingWaterTemperature());
        assertEquals(-3f, dataTransportService.getSetpointLeavingWaterOffset());
    }

    @ParameterizedTest
    @CsvSource({ "20.0, 20.0", "20.2, 20.0", "20.3, 20.5", "17.8, 18.0", "32.2, 32.0" })
    public void setpointIsRoundedToTheSteps(float value, float expected) throws DaikinCommunicationException {
        useReportedUnit(VERTICAL_ONLY);

        dataTransportService.setCurrentTemperatureSet(value);

        verify(onectaConnectionClientMock).setCurrentTemperatureRoomSet(VERTICAL_ONLY, "climateControl",
                Enums.OperationMode.COLD, expected);
    }

    @Test
    public void bothFanDirectionsAreSent() throws DaikinCommunicationException {
        useReportedUnit(BOTH_DIRECTIONS);

        dataTransportService.setCurrentFanDirection(Enums.FanMovement.VERTICAL_AND_HORIZONTAL_EXTRA);

        verify(onectaConnectionClientMock).setCurrentFanDirectionHor(BOTH_DIRECTIONS, "climateControl",
                Enums.OperationMode.COLD, Enums.FanMovementHor.SWING);
        verify(onectaConnectionClientMock).setCurrentFanDirectionVer(BOTH_DIRECTIONS, "climateControl",
                Enums.OperationMode.COLD, Enums.FanMovementVer.WINDNICE);
    }

    @Test
    public void missingFanDirectionIsLeftOut() throws DaikinCommunicationException {
        useReportedUnit(VERTICAL_ONLY);

        dataTransportService.setCurrentFanDirection(Enums.FanMovement.VERTICAL);

        verify(onectaConnectionClientMock).setCurrentFanDirectionVer(VERTICAL_ONLY, "climateControl",
                Enums.OperationMode.COLD, Enums.FanMovementVer.SWING);
        verify(onectaConnectionClientMock, never()).setCurrentFanDirectionHor(any(), any(), any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = Enums.FanMovement.class, names = { "HORIZONTAL", "VERTICAL_AND_HORIZONTAL", "VERTICAL_EXTRA" })
    public void unsupportedFanDirectionIsNotSentPartially(Enums.FanMovement direction) {
        useReportedUnit(VERTICAL_ONLY);

        assertThrows(DaikinCommandRejectedException.class,
                () -> dataTransportService.setCurrentFanDirection(direction));

        verify(onectaConnectionClientMock, only()).getUnit(VERTICAL_ONLY);
    }

    @Test
    public void fanDirectionIsRejectedWithoutFanControl() {
        useReportedUnit(HEAT_PUMP);

        assertThrows(DaikinCommandRejectedException.class,
                () -> dataTransportService.setCurrentFanDirection(Enums.FanMovement.STOPPED));
    }

    @Test
    public void unknownValuesAndInvalidTimestampsAreIgnored() {
        useUnit("""
                {"timestamp":"yesterday","managementPoints":[null,{"managementPointType":"climateControl",
                  "operationMode":{"value":"turbo"}}]}""", Enums.ManagementPoint.CLIMATECONTROL);

        assertTrue(dataTransportService.isAvailable());
        assertNull(dataTransportService.getCurrentOperationMode());
        assertNull(dataTransportService.getTimeStamp());
    }

    @Test
    public void climateControlWithoutOperationModeTest() {
        final String unitId = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
        JsonObject unitJson = null;
        for (int i = 0; i < rawData.size(); i++) {
            JsonObject candidate = rawData.get(i).getAsJsonObject();
            if (unitId.equals(candidate.get("_id").getAsString())) {
                unitJson = candidate.deepCopy();
            }
        }
        for (JsonElement managementPoint : Objects.requireNonNull(unitJson).getAsJsonArray("managementPoints")) {
            managementPoint.getAsJsonObject().remove("operationMode");
        }
        Unit unitWithoutOperationMode = Objects.requireNonNull(new Gson().fromJson(unitJson, Unit.class));

        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(unitWithoutOperationMode);
        dataTransportService.refreshUnit();

        assertEquals(true, dataTransportService.isAvailable());
        assertNull(dataTransportService.getCurrentOperationMode());
        assertNull(dataTransportService.getCurrentTemperatureSet());
        assertNull(dataTransportService.getCurrentTemperatureSetMin());
        assertNull(dataTransportService.getCurrentTemperatureSetMax());
        assertNull(dataTransportService.getCurrentTemperatureSetStep());
        assertDoesNotThrow(() -> dataTransportService.getCurrentFanspeed());
        assertEquals((float) 24.0, dataTransportService.getIndoorTemperature());
        assertEquals("Kantoor", dataTransportService.getUnitName());
    }

    @Test
    public void climateControlWithoutFanControlTest() {
        final String unitId = "c9cd8376-a32d-423b-acff-a1b2c3d4e5f6";
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));
        dataTransportService.refreshUnit();

        assertNull(dataTransportService.getCurrentFanDirectionHor());
        assertNull(dataTransportService.getCurrentFanDirectionVer());
        assertNull(dataTransportService.getCurrentFanDirection());
    }

    @Test
    public void unitIsNotAvailableWithoutBridge() {
        dataTransportService = new DataTransportService("1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6",
                Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME, () -> null);

        dataTransportService.refreshUnit();

        assertFalse(dataTransportService.isAvailable());
    }

    @Test
    public void commandsNeedTheDataOfTheUnit() {
        dataTransportService = new DataTransportService("unit", Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);

        assertThrows(DaikinCommandRejectedException.class, () -> dataTransportService.setPowerOnOff(Enums.OnOff.ON));
        verifyNoInteractions(onectaConnectionClientMock);
    }

    @Test
    public void setpointCommandNeedsAnOperationMode() {
        useUnit("""
                {"managementPoints":[{"managementPointType":"climateControl","embeddedId":"climateControl"}]}""",
                Enums.ManagementPoint.CLIMATECONTROL);

        assertThrows(DaikinCommandRejectedException.class, () -> dataTransportService.setCurrentTemperatureSet(20f));
        verify(onectaConnectionClientMock, only()).getUnit("unit");
    }

    @Test
    public void waterTankWithoutModesTest() {
        useUnit("""
                {"managementPoints":[{"managementPointType":"domesticHotWaterTank"}]}""",
                Enums.ManagementPoint.WATERTANK);

        assertNull(dataTransportService.getSetpointMode());
        assertNull(dataTransportService.getHeatupMode());
        assertNull(dataTransportService.getTimeStamp());
    }

    @Test
    public void fixedFanSpeedWithoutLevelIsNotAvailable() {
        useUnit("""
                {"managementPoints":[{"managementPointType":"climateControl",
                  "operationMode":{"value":"heating"},
                  "fanControl":{"value":{"operationModes":{"heating":{"fanSpeed":{"currentMode":{"value":"fixed"}}}}}}
                }]}""", Enums.ManagementPoint.CLIMATECONTROL);

        assertNull(dataTransportService.getCurrentFanspeed());
    }

    /**
     * Some setpoints of the heat pump are read-only.
     */
    private void allowAllCommands() {
        onectaData = new Units(List.of(
                new Gson().fromJson(jsonString.replace("\"settable\": false", "\"settable\": true"), Unit[].class)));
    }

    private void useReportedUnit(String unitId) {
        when(onectaConnectionClientMock.getUnit(unitId)).thenReturn(onectaData.findById(unitId));
        dataTransportService = new DataTransportService(unitId, Enums.ManagementPoint.CLIMATECONTROL, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        dataTransportService.refreshUnit();
    }

    private void useUnit(String json, Enums.ManagementPoint managementPoint) {
        when(onectaConnectionClientMock.getUnit("unit"))
                .thenReturn(Objects.requireNonNull(new Gson().fromJson(json, Unit.class)));
        dataTransportService = new DataTransportService("unit", managementPoint, SETTLING_TIME,
                () -> onectaConnectionClientMock);
        dataTransportService.refreshUnit();
    }
}
