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

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.BridgeBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.thing.binding.builder.ThingStatusInfoBuilder;

import com.google.gson.Gson;

/**
 *
 * @author Alexander Drent - Initial contribution
 *
 */
@ExtendWith(MockitoExtension.class)
public class OnectaBridgeHandlerTest {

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
        bridgeProperties.put("refreshInterval", "600");
        bridgeProperties.put(CONFIG_PAR_UNITID, UNITID);

        thingConfiguration.setProperties(bridgeProperties);
        lenient().when(bridgeMock.getConfiguration()).thenReturn(thingConfiguration);

        lenient().when(onectaConnectionClientMock.getUnits()).thenReturn(new Units(List.of()));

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
    public void missingAuthorizationIsReportedAsPending() throws Exception {
        doThrow(new DaikinCommunicationForbiddenException("not paired")).when(onectaConnectionClientMock)
                .refreshUnitsData();

        pollDevices();

        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.OFFLINE
                && info.getStatusDetail() == ThingStatusDetail.AUTHORIZATION_PENDING));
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

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void pollOfAStoppedHandlerDoesNotPublishItsResult(boolean successful) throws Exception {
        doAnswer(invocation -> {
            handler.dispose();
            if (!successful) {
                throw new DaikinCommunicationException("interrupted");
            }
            return null;
        }).when(onectaConnectionClientMock).refreshUnitsData();

        pollDevices();

        verifyNoInteractions(callbackMock);
    }

    @Test
    public void unitsAreListedInTheProperties() throws Exception {
        Bridge bridge = BridgeBuilder.create(THING_TYPE_BRIDGE, "account")
                .withProperties(Map.of("removed", "Former unit", "thingTypeVersion", "1")).build();
        handler = new OnectaBridgeHandler(bridge, onectaConnectionClientMock);
        handler.setCallback(callbackMock);
        when(onectaConnectionClientMock.getUnits()).thenReturn(new Units(List.of(unit("""
                {"_id":"1","managementPoints":[
                  {"managementPointType":"gateway","name":{"value":"Gateway"}},
                  {"managementPointType":"climateControl","name":{"value":"Kitchen"}}]}"""), unit("{}"))));

        pollDevices();

        assertEquals(Map.of("1", "Kitchen (gateway, climate-control)", "thingTypeVersion", "1"),
                bridge.getProperties());
    }

    private static Unit unit(String json) {
        return Objects.requireNonNull(new Gson().fromJson(json, Unit.class));
    }

    @Test
    @Timeout(30)
    public void runningPollIsNotInterrupted() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch disposed = new CountDownLatch(1);
        CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
        doAnswer(invocation -> {
            started.countDown();
            try {
                disposed.await();
                interrupted.complete(false);
            } catch (InterruptedException e) {
                interrupted.complete(true);
            }
            return null;
        }).when(onectaConnectionClientMock).refreshUnitsData();
        handler.initialize();
        started.await();
        clearInvocations(callbackMock);

        // does not wait for the poll
        handler.dispose();
        disposed.countDown();

        assertFalse(interrupted.get(), "a new refresh token could get lost");
        verify(callbackMock, never()).statusUpdated(any(), any());
    }

    @Test
    public void pairingTriggersAPollWithoutWaitingForTheInterval() throws Exception {
        lenient().when(bridgeMock.getThings()).thenReturn(List.of());
        bridgeProperties.put("refreshInterval", "3600");
        thingConfiguration.setProperties(bridgeProperties);
        handler.initialize();
        verify(onectaConnectionClientMock, timeout(5000)).refreshUnitsData();

        handler.onAccountPaired();

        verify(onectaConnectionClientMock).resetRateLimit();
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
    public void exceededRateLimitIsReportedWithTheWaitingTime() throws Exception {
        doThrow(new DaikinRateLimitException(Duration.ofSeconds(61))).when(onectaConnectionClientMock)
                .refreshUnitsData();

        pollDevices();

        verify(callbackMock).statusUpdated(eq(bridgeMock),
                argThat(info -> info.getStatusDetail() == ThingStatusDetail.COMMUNICATION_ERROR
                        && "@text/offline.rate-limit-exceeded [\"2\"]".equals(info.getDescription())));
    }

    @Test
    public void shortRateLimitIsFollowedByOneEarlyPoll() throws Exception {
        ScheduledExecutorService scheduler = usePollingSchedulerMock();
        doThrow(new DaikinRateLimitException(Duration.ofSeconds(20))).when(onectaConnectionClientMock)
                .refreshUnitsData();
        handler.initialize();

        lastPollingJob(scheduler, 0).run();
        Runnable earlyPoll = lastPollingJob(scheduler, 21);
        clearInvocations(scheduler);
        earlyPoll.run();

        // rejected requests count as well
        verifyNoInteractions(scheduler);
    }

    @Test
    public void earlyPollIsPossibleAgainAfterASuccess() throws Exception {
        ScheduledExecutorService scheduler = usePollingSchedulerMock();
        when(bridgeMock.getThings()).thenReturn(List.of());
        DaikinRateLimitException exception = new DaikinRateLimitException(Duration.ofSeconds(20));
        doThrow(exception).doNothing().doThrow(exception).when(onectaConnectionClientMock).refreshUnitsData();
        handler.initialize();

        lastPollingJob(scheduler, 0).run();
        Runnable earlyPoll = lastPollingJob(scheduler, 21);
        clearInvocations(scheduler);
        earlyPoll.run();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.ONLINE));
        earlyPoll.run();

        lastPollingJob(scheduler, 21);
    }

    @Test
    public void longRateLimitDoesNotChangeTheInterval() throws Exception {
        ScheduledExecutorService scheduler = usePollingSchedulerMock();
        doThrow(new DaikinRateLimitException(Duration.ofSeconds(600))).when(onectaConnectionClientMock)
                .refreshUnitsData();
        handler.initialize();
        Runnable poll = lastPollingJob(scheduler, 0);
        clearInvocations(scheduler);

        poll.run();

        verifyNoInteractions(scheduler);
    }

    private ScheduledExecutorService usePollingSchedulerMock() {
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        when(scheduler.scheduleWithFixedDelay(any(), anyLong(), anyLong(), any()))
                .thenAnswer(invocation -> mock(ScheduledFuture.class));
        handler.pollingScheduler = scheduler;
        return scheduler;
    }

    private static Runnable lastPollingJob(ScheduledExecutorService scheduler, long initialDelay) {
        ArgumentCaptor<Runnable> job = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).scheduleWithFixedDelay(job.capture(), eq(initialDelay), eq(600L), eq(TimeUnit.SECONDS));
        return job.getValue();
    }

    @Test
    public void tooShortRefreshIntervalIsAConfigurationError() {
        bridgeProperties.put("refreshInterval", "60");
        thingConfiguration.setProperties(bridgeProperties);

        handler.initialize();

        verify(callbackMock).statusUpdated(eq(bridgeMock),
                argThat(info -> info.getStatusDetail() == ThingStatusDetail.CONFIGURATION_ERROR));
        verifyNoInteractions(onectaConnectionClientMock);
    }

    @Test
    public void unitsListenerIsCalledAfterSuccessfulPollsOnly() throws Exception {
        Runnable listener = mock(Runnable.class);
        doThrow(new IllegalStateException("discovery failed")).when(listener).run();
        List<Thing> things = childThings(ThingStatus.ONLINE);
        lenient().when(bridgeMock.getThings()).thenReturn(things);
        doThrow(new DaikinCommunicationException("no route")).doNothing().when(onectaConnectionClientMock)
                .refreshUnitsData();
        handler.setUnitsListener(listener);

        pollDevices();
        verify(listener, never()).run();

        pollDevices();
        verify(listener).run();
        verify(onectaDeviceHandlerMock).refreshDevice();
    }

    @Test
    public void removingTheBridgeRemovesItsTokens() {
        handler.handleRemoval();

        verify(onectaConnectionClientMock).removeTokens();
        verify(callbackMock).statusUpdated(eq(bridgeMock), argThat(info -> info.getStatus() == ThingStatus.REMOVED));
    }

    private void pollDevices() {
        assertDoesNotThrow(() -> handler.pollDevices(0), "otherwise the polling job stops");
    }

    private List<Thing> childThings(ThingStatus status) {
        return List.of(childThing(THING_TYPE_CLIMATECONTROL, onectaDeviceHandlerMock, status),
                childThing(THING_TYPE_GATEWAY, onectaGatewayHandlerMock, status),
                childThing(THING_TYPE_WATERTANK, onectaWaterTankHandlerMock, status));
    }

    private static Thing childThing(ThingTypeUID thingTypeUID, ThingHandler thingHandler, ThingStatus status) {
        Thing thing = ThingBuilder.create(thingTypeUID, "unit").build();
        thing.setHandler(thingHandler);
        thing.setStatusInfo(ThingStatusInfoBuilder.create(status).build());
        return thing;
    }
}
