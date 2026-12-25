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
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.OnectaTranslationProvider;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.handler.OnectaBridgeHandler;
import org.openhab.core.config.discovery.DiscoveryListener;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingUID;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Tests for {@link DeviceDiscoveryService}.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
public class DeviceDiscoveryServiceTest {

    private static final String UNIT_WITHOUT_NAMES = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
    private static final String UNIT_WITH_GATEWAY_NAME = "80100dc5-a289-47c1-bbdb-a1b2c3d4e5f6";
    private static final String REGULAR_UNIT = "5e41c4af-a5b8-4175-ac76-a1b2c3d4e5f6";
    private static final ThingUID BRIDGE_UID = new ThingUID(THING_TYPE_BRIDGE, "account");

    private JsonArray units = new JsonArray();

    @Mock
    private OnectaBridgeHandler bridgeHandlerMock;
    @Mock
    private Bridge bridgeMock;
    @Mock
    private OnectaTranslationProvider translationProviderMock;
    @Mock
    private DiscoveryListener discoveryListenerMock;

    private DeviceDiscoveryService discoveryService;

    @BeforeEach
    public void setUp() throws IOException {
        String json = new String(Files.readAllBytes(Paths.get("src/test/resources/aircoUnits.json")),
                StandardCharsets.UTF_8);
        units = JsonParser.parseString(json).getAsJsonArray();

        lenient().when(bridgeHandlerMock.getThing()).thenReturn(bridgeMock);
        lenient().when(bridgeMock.getUID()).thenReturn(BRIDGE_UID);
        lenient().when(translationProviderMock.getText(eq("discovery.found.thing.inbox"), any(), any())).thenAnswer(
                invocation -> "Daikin Onecta " + invocation.getArgument(1) + " " + invocation.getArgument(2));

        lenient().when(translationProviderMock.getText(startsWith("thing-type.")))
                .thenAnswer(invocation -> invocation.<String> getArgument(0).split("\\.")[2]);

        discoveryService = new DeviceDiscoveryService(translationProviderMock);
        discoveryService.setThingHandler(bridgeHandlerMock);
    }

    @Test
    public void unitWithoutClimateControlDoesNotStopDiscovery() {
        when(bridgeHandlerMock.getUnits())
                .thenReturn(List.of(unitWithoutClimateControl(UNIT_WITHOUT_NAMES), unit(REGULAR_UNIT)));

        discoveryService.scan();

        Map<ThingUID, DiscoveryResult> results = discoveredResults();
        assertTrue(results.containsKey(new ThingUID(THING_TYPE_GATEWAY, BRIDGE_UID, UNIT_WITHOUT_NAMES)));
        assertFalse(results.containsKey(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, UNIT_WITHOUT_NAMES)));
        assertTrue(results.containsKey(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT)));
        assertTrue(results.containsKey(new ThingUID(THING_TYPE_GATEWAY, BRIDGE_UID, REGULAR_UNIT)));
    }

    @Test
    public void unitWithoutClimateControlIsLabelledByAnotherManagementPoint() {
        when(bridgeHandlerMock.getUnits()).thenReturn(List.of(unitWithoutClimateControl(UNIT_WITH_GATEWAY_NAME)));

        discoveryService.scan();

        DiscoveryResult result = discoveredResults()
                .get(new ThingUID(THING_TYPE_GATEWAY, BRIDGE_UID, UNIT_WITH_GATEWAY_NAME));
        assertNotNull(result);
        assertEquals("Daikin Onecta gateway Gateway", result.getLabel());
    }

    @Test
    public void unitWithoutAnyNameIsLabelledByItsId() {
        when(bridgeHandlerMock.getUnits()).thenReturn(List.of(unitWithoutClimateControl(UNIT_WITHOUT_NAMES)));

        discoveryService.scan();

        DiscoveryResult result = discoveredResults()
                .get(new ThingUID(THING_TYPE_GATEWAY, BRIDGE_UID, UNIT_WITHOUT_NAMES));
        assertNotNull(result);
        assertEquals("Daikin Onecta gateway " + UNIT_WITHOUT_NAMES, result.getLabel());
    }

    @Test
    public void regularUnitIsLabelledByItsClimateControlName() {
        when(bridgeHandlerMock.getUnits()).thenReturn(List.of(unit(REGULAR_UNIT)));

        discoveryService.scan();

        DiscoveryResult result = discoveredResults()
                .get(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT));
        assertNotNull(result);
        assertEquals("Daikin Onecta climate-control Slaapkamer & Bad", result.getLabel());
    }

    @Test
    public void resultIsRepresentedByTheUnitId() {
        when(bridgeHandlerMock.getUnits()).thenReturn(List.of(unit(REGULAR_UNIT)));

        discoveryService.scan();

        DiscoveryResult result = discoveredResults()
                .get(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT));
        assertNotNull(result);
        assertEquals(CONFIG_PAR_UNITID, result.getRepresentationProperty());
        assertEquals(Map.of(CONFIG_PAR_UNITID, REGULAR_UNIT), result.getProperties());
        assertEquals(BRIDGE_UID, result.getBridgeUID());
    }

    @Test
    public void unitWithoutIdDoesNotStopDiscovery() {
        JsonObject unitWithoutId = findUnit(UNIT_WITHOUT_NAMES).deepCopy();
        unitWithoutId.remove("id");
        when(bridgeHandlerMock.getUnits()).thenReturn(
                List.of(Objects.requireNonNull(new Gson().fromJson(unitWithoutId, Unit.class)), unit(REGULAR_UNIT)));

        discoveryService.scan();

        assertTrue(discoveredResults().containsKey(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT)));
    }

    @Test
    public void backgroundDiscoveryFollowsThePolling() {
        when(bridgeHandlerMock.getUnits()).thenReturn(List.of()).thenReturn(List.of(unit(REGULAR_UNIT)));
        ArgumentCaptor<Runnable> listener = ArgumentCaptor.forClass(Runnable.class);

        discoveryService.startBackgroundDiscovery();
        verify(bridgeHandlerMock).setUnitsListener(listener.capture());
        listener.getValue().run();

        assertTrue(discoveredResults().containsKey(new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT)));

        listener.getValue().run();
        verify(discoveryListenerMock, never()).thingRemoved(any(), any());

        when(bridgeHandlerMock.getUnits()).thenReturn(List.of());
        listener.getValue().run();
        verify(discoveryListenerMock).thingRemoved(discoveryService,
                new ThingUID(THING_TYPE_CLIMATECONTROL, BRIDGE_UID, REGULAR_UNIT));
        verify(discoveryListenerMock, never()).removeOlderResults(any(), any(), any(), any());

        discoveryService.stopBackgroundDiscovery();
        verify(bridgeHandlerMock).setUnitsListener(null);
    }

    /**
     * Listeners registered before a scan are notified asynchronously. A listener added afterwards receives the
     * cached results synchronously, which keeps the test deterministic.
     */
    private Map<ThingUID, DiscoveryResult> discoveredResults() {
        discoveryService.addDiscoveryListener(discoveryListenerMock);
        ArgumentCaptor<DiscoveryResult> captor = ArgumentCaptor.forClass(DiscoveryResult.class);
        verify(discoveryListenerMock, atLeastOnce()).thingDiscovered(eq(discoveryService), captor.capture());
        return captor.getAllValues().stream()
                .collect(Collectors.toMap(DiscoveryResult::getThingUID, result -> result, (first, second) -> second));
    }

    private Unit unit(String unitId) {
        return new Gson().fromJson(findUnit(unitId), Unit.class);
    }

    /**
     * Simulates a unit like the Daikin Home Hub, which has no climateControl management point.
     */
    private Unit unitWithoutClimateControl(String unitId) {
        JsonObject unit = findUnit(unitId).deepCopy();
        JsonArray managementPoints = unit.getAsJsonArray("managementPoints");
        JsonArray withoutClimateControl = new JsonArray();
        for (JsonElement managementPoint : managementPoints) {
            if (!"climateControl".equals(managementPoint.getAsJsonObject().get("managementPointType").getAsString())) {
                withoutClimateControl.add(managementPoint);
            }
        }
        unit.add("managementPoints", withoutClimateControl);
        return new Gson().fromJson(unit, Unit.class);
    }

    private JsonObject findUnit(String unitId) {
        for (JsonElement unit : units) {
            if (unitId.equals(unit.getAsJsonObject().get("id").getAsString())) {
                return unit.getAsJsonObject();
            }
        }
        throw new IllegalArgumentException("Unknown unit " + unitId);
    }
}
