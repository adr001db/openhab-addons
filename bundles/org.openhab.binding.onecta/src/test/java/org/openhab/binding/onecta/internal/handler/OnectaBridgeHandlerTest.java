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

import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.DummyThing;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.thing.*;
import org.openhab.core.thing.binding.ThingHandlerCallback;

/**
 *
 * @author Alexander Drent - Initial contribution
 *
 */
@ExtendWith(MockitoExtension.class)
public class OnectaBridgeHandlerTest {

    public static final String USERID = "Userid";
    public static final String PASSWORD = "Password";
    public static final String UNITID = "ThisIsAUnitID";
    private OnectaBridgeHandler handler;
    Map<String, Object> bridgeProperties = new HashMap<>();
    private Configuration thingConfiguration = new Configuration();

    @Mock
    private ThingHandlerCallback callbackMock;

    @Mock
    private Bridge bridgeMock;

    @Mock
    private OnectaConnectionClient onectaConnectionClientMock;

    @Mock
    private OnectaDeviceHandler onectaDeviceHandlerMock;
    @Mock
    private OnectaGatewayHandler onectaGatewayHandlerMock;
    @Mock
    private OnectaWaterTankHandler onectaWaterTankHandlerMock;

    @BeforeEach
    public void setUp() {
        bridgeProperties.put(CONFIG_PAR_REFRESHINTERVAL, "10");
        bridgeProperties.put(CONFIG_PAR_UNITID, UNITID);

        thingConfiguration.setProperties(bridgeProperties);
        lenient().when(bridgeMock.getConfiguration()).thenReturn(thingConfiguration);

        handler = new OnectaBridgeHandler(bridgeMock, onectaConnectionClientMock);
        handler.setCallback(callbackMock);
    }

    @AfterEach
    public void tearDown() {
        handler.dispose();
    }

    @Test
    public void pollDevicesOnlineTest() throws Exception {
        List<Thing> things = childThings(ThingStatus.ONLINE);
        when(bridgeMock.getThings()).thenReturn(things);
        lenient().when(bridgeMock.getStatus()).thenReturn(ThingStatus.ONLINE);

        pollDevices();

        verify(onectaConnectionClientMock).refreshUnitsData();
        verify(onectaDeviceHandlerMock).refreshDevice();
        verify(onectaGatewayHandlerMock).refreshDevice();
        verify(onectaWaterTankHandlerMock).refreshDevice();
    }

    @Test
    public void pollDevicesRecoversWhenBridgeIsOffline() throws Exception {
        List<Thing> things = childThings(ThingStatus.OFFLINE);
        when(bridgeMock.getThings()).thenReturn(things);
        lenient().when(bridgeMock.getStatus()).thenReturn(ThingStatus.OFFLINE);

        pollDevices();

        verify(onectaConnectionClientMock).refreshUnitsData();
        verify(onectaDeviceHandlerMock).refreshDevice();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.ONLINE));
    }

    @Test
    public void pollDevicesContinuesAfterDeviceFailure() throws Exception {
        List<Thing> things = childThings(ThingStatus.ONLINE);
        when(bridgeMock.getThings()).thenReturn(things);
        lenient().when(bridgeMock.getStatus()).thenReturn(ThingStatus.ONLINE);
        doThrow(new NullPointerException("operationMode is null")).when(onectaDeviceHandlerMock).refreshDevice();

        pollDevices();

        verify(onectaGatewayHandlerMock).refreshDevice();
        verify(onectaWaterTankHandlerMock).refreshDevice();
        verify(callbackMock, never()).statusUpdated(eq(bridgeMock),
                argThat(info -> info.getStatus() == ThingStatus.OFFLINE));
    }

    @Test
    public void pollDevicesRecoversAfterUnexpectedException() throws Exception {
        List<Thing> things = childThings(ThingStatus.ONLINE);
        lenient().when(bridgeMock.getThings()).thenReturn(things);
        lenient().when(bridgeMock.getStatus()).thenReturn(ThingStatus.ONLINE);
        doThrow(new IllegalStateException("Not a JSON Array")).doNothing().when(onectaConnectionClientMock)
                .refreshUnitsData();

        pollDevices();

        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.OFFLINE
                && info.getStatusDetail() == ThingStatusDetail.COMMUNICATION_ERROR));
        verify(onectaDeviceHandlerMock, never()).refreshDevice();

        pollDevices();

        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.ONLINE));
        verify(onectaDeviceHandlerMock).refreshDevice();
    }

    @Test
    public void missingAuthorizationIsAConfigurationError() throws Exception {
        doThrow(new DaikinCommunicationForbiddenException("not paired")).when(onectaConnectionClientMock)
                .refreshUnitsData();

        pollDevices();

        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.OFFLINE
                && info.getStatusDetail() == ThingStatusDetail.CONFIGURATION_ERROR));
    }

    @Test
    public void communicationFailureSetsTheBridgeOfflineUntilTheNextSuccess() throws Exception {
        when(bridgeMock.getThings()).thenReturn(List.of());
        doThrow(new DaikinCommunicationException("no route")).doNothing().when(onectaConnectionClientMock)
                .refreshUnitsData();

        pollDevices();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.OFFLINE
                && info.getStatusDetail() == ThingStatusDetail.COMMUNICATION_ERROR));

        pollDevices();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.ONLINE));
    }

    @Test
    public void cancelledPollingDoesNotChangeTheStatus() throws Exception {
        doAnswer(invocation -> {
            Thread.currentThread().interrupt();
            throw new DaikinCommunicationException("interrupted");
        }).when(onectaConnectionClientMock).refreshUnitsData();

        try {
            pollDevices();
        } finally {
            Thread.interrupted();
        }

        verifyNoInteractions(callbackMock);
    }

    @Test
    public void pairingTriggersAPollWithoutWaitingForTheInterval() throws Exception {
        lenient().when(bridgeMock.getThings()).thenReturn(List.of());
        bridgeProperties.put(CONFIG_PAR_REFRESHINTERVAL, "3600");
        thingConfiguration.setProperties(bridgeProperties);
        handler.initialize();
        verify(onectaConnectionClientMock, timeout(5000)).refreshUnitsData();

        handler.onAccountPaired();

        verify(onectaConnectionClientMock, timeout(5000).times(2)).refreshUnitsData();
    }

    @Test
    public void pairingDoesNotRestartADisposedHandler() {
        handler.initialize();
        handler.dispose();
        clearInvocations(bridgeMock);

        handler.onAccountPaired();

        // the refresh interval is read whenever the polling starts
        verify(bridgeMock, never()).getConfiguration();
    }

    @Test
    public void removingTheBridgeRemovesItsTokens() {
        handler.handleRemoval();

        verify(onectaConnectionClientMock).removeTokens();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.REMOVED));
    }

    private void pollDevices() throws Exception {
        Method pollDevices = OnectaBridgeHandler.class.getDeclaredMethod("pollDevices");
        pollDevices.setAccessible(true);
        try {
            pollDevices.invoke(handler);
        } catch (InvocationTargetException e) {
            fail("pollDevices must not throw, otherwise the polling job stops", e.getCause());
        }
    }

    private List<Thing> childThings(ThingStatus status) {
        return List.of(new DummyThing(THING_TYPE_CLIMATECONTROL, onectaDeviceHandlerMock, status),
                new DummyThing(THING_TYPE_GATEWAY, onectaGatewayHandlerMock, status),
                new DummyThing(THING_TYPE_WATERTANK, onectaWaterTankHandlerMock, status));
    }
}
