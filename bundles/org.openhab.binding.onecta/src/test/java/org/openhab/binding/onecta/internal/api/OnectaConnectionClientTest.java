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
package org.openhab.binding.onecta.internal.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthTokenRefresher;
import org.openhab.binding.onecta.internal.oauth2.auth.TransientOAuthException;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Tests for {@link OnectaConnectionClient}. The requests are redirected to a local server, because the behavior depends
 * on how the HTTP client reports failures.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
@Timeout(30)
public class OnectaConnectionClientTest {

    private static final String HANDLE_A = "onecta:account:a";
    private static final String HANDLE_B = "onecta:account:b";

    private record ServerResponse(int status, String body, @Nullable String retryAfter) {
    }

    private record ReceivedRequest(String method, String path, String authorization, String body) {
    }

    private @Mock @NonNullByDefault({}) HttpClient httpClientMock;
    private @Mock @NonNullByDefault({}) OAuthTokenRefresher tokenRefresher;

    // starts close to the overflow, because System.nanoTime() may do so as well
    private final AtomicLong nanoTime = new AtomicLong(Long.MAX_VALUE - TimeUnit.SECONDS.toNanos(30));
    private final HttpClient httpClient = new HttpClient();
    private final Queue<ServerResponse> responses = new ArrayDeque<>();
    private final List<ReceivedRequest> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch blockingRequestReceived = new CountDownLatch(1);
    private final CountDownLatch releaseBlockingRequest = new CountDownLatch(1);
    private @NonNullByDefault({}) ExecutorService serverExecutor;
    private @NonNullByDefault({}) HttpServer server;
    private @NonNullByDefault({}) OnectaConnectionClient client;

    @BeforeEach
    public void setUp() throws Exception {
        serverExecutor = Executors.newCachedThreadPool();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(serverExecutor);
        server.createContext("/", this::handle);
        server.start();
        httpClient.start();

        String serverUrl = "http://" + server.getAddress().getAddress().getHostAddress() + ":"
                + server.getAddress().getPort();
        lenient().when(httpClientMock.newRequest(anyString())).thenAnswer(
                invocation -> httpClient.newRequest(serverUrl + URI.create(invocation.getArgument(0)).getPath()));
        lenient().when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.of("tokenA"));
        client = new OnectaConnectionClient(httpClientMock, tokenRefresher, HANDLE_A, nanoTime::get);
    }

    @AfterEach
    public void tearDown() throws Exception {
        releaseBlockingRequest.countDown();
        httpClient.stop();
        server.stop(0);
        serverExecutor.shutdownNow();
    }

    @Test
    public void unitsAreEmptyBeforeTheFirstRefresh() {
        assertTrue(client.getUnits().getAll().isEmpty());
        assertNull(client.getUnit("1"));
    }

    @Test
    public void acceptedChangeIsKeptUntilOnectaReportsIt() throws Exception {
        String unit = "[{\"id\":\"1\",\"managementPoints\":[{\"managementPointType\":\"gateway\",\"name\":{\"value\":\"%s\"},\"onOffMode\":{\"value\":\"off\"}}]}]";
        respondWith(200, unit.formatted("first"));
        respondWith(200, unit.formatted("second"));
        respondWith(200, unit.formatted("third"));
        client.refreshUnitsData();

        client.applyAcceptedChange("1", Duration.ofSeconds(15),
                changed -> changed.findManagementPointsByType("gateway").getOnOffMode().setValue("on"));
        assertEquals("first on", nameAndPower());

        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(14));
        client.refreshUnitsData();
        assertEquals("second on", nameAndPower());

        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(1));
        client.refreshUnitsData();
        assertEquals("third off", nameAndPower());
    }

    private String nameAndPower() {
        Unit unit = Objects.requireNonNull(client.getUnit("1"));
        return unit.getDisplayName() + " " + unit.findManagementPointsByType("gateway").getOnOffMode().getValue();
    }

    @Test
    public void commandsAreSentToTheirCharacteristics() throws Exception {
        for (int i = 0; i < 6; i++) {
            respondWith(204, "");
        }

        client.setFanMode("1", "climateControl", Enums.OperationMode.COLD, Enums.FanSpeed.LEVEL_3);
        client.setFanLevel("1", "climateControl", Enums.OperationMode.COLD, Enums.FanSpeed.LEVEL_3);
        client.setCurrentFanDirectionHor("1", "climateControl", Enums.OperationMode.HEAT, Enums.FanMovementHor.SWING);
        client.setCurrentFanDirectionVer("1", "climateControl", Enums.OperationMode.HEAT, Enums.FanMovementVer.STOPPED);
        client.setCurrentOperationMode("1", "climateControl", Enums.OperationMode.HEAT);
        client.setEconoMode("1", "climateControl", Enums.OnOff.ON);

        assertEquals(
                List.of(fanControl("\"fixed\"", "cooling/fanSpeed/currentMode"),
                        fanControl("3", "cooling/fanSpeed/modes/fixed"),
                        fanControl("\"swing\"", "heating/fanDirection/horizontal/currentMode"),
                        fanControl("\"stop\"", "heating/fanDirection/vertical/currentMode"),
                        "PATCH operationMode {\"value\":\"heating\"}", "PATCH econoMode {\"value\":\"on\"}"),
                sentCommands());
    }

    private static String fanControl(String value, String path) {
        return "PATCH fanControl {\"value\":" + value + ",\"path\":\"/operationModes/" + path + "\"}";
    }

    private List<String> sentCommands() {
        String prefix = "/v1/gateway-devices/1/management-points/climateControl/characteristics/";
        return requests.stream()
                .map(request -> request.method() + " " + request.path().replace(prefix, "") + " " + request.body())
                .toList();
    }

    @Test
    public void clientsOfDifferentAccountsDoNotShareTokensOrUnits() throws Exception {
        OnectaConnectionClient otherClient = new OnectaConnectionClient(httpClientMock, tokenRefresher, HANDLE_B);
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_B)).thenReturn(Optional.of("tokenB"));
        respondWith(200, "[{\"id\":\"1\"}]");
        respondWith(200, "[{\"id\":\"2\"}]");

        client.refreshUnitsData();
        otherClient.refreshUnitsData();

        assertEquals(List.of("Bearer tokenA", "Bearer tokenB"), usedAuthorizations());
        assertEquals(List.of("1"), unitIds(client));
        assertEquals(List.of("2"), unitIds(otherClient));
    }

    @Test
    public void refreshReplacesTheSnapshotAndKeepsTheOldOneIntact() throws Exception {
        respondWith(200, "[{\"id\":\"1\"},{\"id\":\"2\"}]");
        respondWith(200, "[{\"id\":\"3\"}]");

        client.refreshUnitsData();
        List<Unit> oldSnapshot = client.getUnits().getAll();
        client.refreshUnitsData();

        assertEquals(2, oldSnapshot.size());
        assertEquals(List.of("3"), unitIds(client));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "{\"message\":\"no array\"}", "no json" })
    public void unitsAreKeptWhenTheResponseIsInvalid(String invalidResponse) throws Exception {
        respondWith(200, "[{\"id\":\"1\"}]");
        respondWith(200, invalidResponse);

        client.refreshUnitsData();

        assertThrows(DaikinCommunicationException.class, client::refreshUnitsData);
        assertEquals(List.of("1"), unitIds(client));
    }

    @Test
    public void rejectedTokenIsRefreshedAndTheRequestIsRepeated() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.of("old"), Optional.of("new"));
        respondWith(401, "");
        respondWith(200, "[{\"id\":\"1\"}]");

        client.refreshUnitsData();

        verify(tokenRefresher).refreshToken(HANDLE_A);
        assertEquals(List.of("Bearer old", "Bearer new"), usedAuthorizations());
        assertEquals(List.of("1"), unitIds(client));
    }

    @Test
    public void requestIsRepeatedOnlyOnceWhenTheTokenIsRejectedAgain() throws Exception {
        respondWith(401, "");
        respondWith(401, "");

        assertThrows(DaikinCommunicationForbiddenException.class, client::refreshUnitsData);

        verify(tokenRefresher, times(1)).refreshToken(HANDLE_A);
        assertEquals(2, requests.size());
    }

    @ParameterizedTest
    @ValueSource(ints = { 400, 403, 500 })
    public void failedCommandIsReportedAndNotRepeated(int status) throws Exception {
        respondWith(status, "{\"message\":\"reason\"}");

        DaikinCommunicationException exception = assertThrows(DaikinCommunicationException.class,
                () -> client.setPowerOnOff("unit", "climateControl", Enums.OnOff.ON));

        String message = String.valueOf(exception.getMessage());
        assertTrue(message.contains(String.valueOf(status)), message);
        assertTrue(message.contains("reason"), message);
        assertEquals(status < 500, exception instanceof DaikinCommandRejectedException);
        assertEquals(1, requests.size());
        verify(tokenRefresher, never()).refreshToken(any());
    }

    @Test
    public void rejectedPollIsNotARejectedCommand() {
        respondWith(400, "");

        DaikinCommunicationException exception = assertThrows(DaikinCommunicationException.class,
                client::refreshUnitsData);

        assertFalse(exception instanceof DaikinCommandRejectedException);
    }

    @Test
    public void noRequestIsSentUntilTheRateLimitAllowsIt() throws Exception {
        responses.add(new ServerResponse(429, "", "120"));
        respondWith(200, "[{\"id\":\"1\"}]");

        assertEquals(2, assertThrows(DaikinRateLimitException.class, client::refreshUnitsData).getRetryAfterMinutes());
        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(119));
        assertThrows(DaikinRateLimitException.class,
                () -> client.setPowerOnOff("unit", "climateControl", Enums.OnOff.ON));
        assertEquals(1, requests.size());

        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(1));
        client.refreshUnitsData();

        assertEquals(List.of("1"), unitIds(client));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "Wed, 21 Oct 2026 07:28:00 GMT" })
    public void rateLimitWithoutUsableWaitingTimeBlocksForAMinute(@Nullable String retryAfter) throws Exception {
        responses.add(new ServerResponse(429, "", retryAfter));
        respondWith(200, "[]");

        assertThrows(DaikinRateLimitException.class, client::refreshUnitsData);
        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(59));
        assertThrows(DaikinRateLimitException.class, client::refreshUnitsData);
        nanoTime.addAndGet(TimeUnit.SECONDS.toNanos(1));

        client.refreshUnitsData();
    }

    @Test
    public void resetRateLimitAllowsRequestsImmediately() throws Exception {
        responses.add(new ServerResponse(429, "", "3600"));
        respondWith(200, "[{\"id\":\"1\"}]");
        assertThrows(DaikinRateLimitException.class, client::refreshUnitsData);

        client.resetRateLimit();
        client.refreshUnitsData();

        assertEquals(List.of("1"), unitIds(client));
    }

    @Test
    public void rateLimitOfAFormerApplicationDoesNotBlockTheNewOne() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenAnswer(invocation -> {
            // the account is paired with another application while the request is running
            client.resetRateLimit();
            return Optional.of("former token");
        }).thenReturn(Optional.of("new token"));
        responses.add(new ServerResponse(429, "", "86400"));
        respondWith(200, "[{\"id\":\"1\"}]");

        assertThrows(DaikinRateLimitException.class, client::refreshUnitsData);
        client.refreshUnitsData();

        assertEquals(List.of("1"), unitIds(client));
    }

    @Test
    public void commandIsRepeatedWithItsBodyAfterATokenRefresh() throws Exception {
        respondWith(401, "");
        respondWith(204, "");

        client.setPowerOnOff("unit", "climateControl", Enums.OnOff.ON);

        assertEquals(2, requests.size());
        assertEquals(requests.get(0), requests.get(1));
        assertEquals("PATCH", requests.get(1).method());
        assertEquals("{\"value\":\"on\"}", requests.get(1).body());
    }

    @Test
    public void connectionFailureDoesNotTriggerATokenRefresh() throws Exception {
        server.stop(0);

        DaikinCommunicationException exception = assertThrows(DaikinCommunicationException.class,
                client::refreshUnitsData);

        assertFalse(exception instanceof DaikinCommunicationForbiddenException);
        verify(tokenRefresher, never()).refreshToken(any());
    }

    @Test
    public void interruptionStopsTheRequestAndIsPreserved() throws Exception {
        respondWith(0, "");
        AtomicBoolean interruptPreserved = new AtomicBoolean();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> polling = executor.submit(() -> {
                assertThrows(DaikinCommunicationException.class, client::refreshUnitsData);
                interruptPreserved.set(Thread.currentThread().isInterrupted());
            });
            assertTrue(blockingRequestReceived.await(10, TimeUnit.SECONDS));

            executor.shutdownNow();
            polling.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertTrue(interruptPreserved.get());
        assertEquals(1, requests.size());
        verify(tokenRefresher, never()).refreshToken(any());
    }

    @Test
    public void nextPollWaitsForTheRunningOne() throws Exception {
        respondWith(200, "[{\"id\":\"1\"}]");
        respondWith(200, "[{\"id\":\"2\"}]");
        Thread nextPoll = new Thread(() -> assertDoesNotThrow(client::refreshUnitsData));
        AtomicBoolean waited = new AtomicBoolean();
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenAnswer(invocation -> {
            nextPoll.start();
            while (nextPoll.isAlive() && nextPoll.getState() != Thread.State.BLOCKED) {
                Thread.onSpinWait();
            }
            waited.set(nextPoll.isAlive());
            return Optional.of("tokenA");
        }).thenReturn(Optional.of("tokenA"));

        client.refreshUnitsData();
        nextPoll.join();

        assertTrue(waited.get());
        assertEquals(List.of("2"), unitIds(client));
    }

    @Test
    public void unpairedAccountIsReportedWithoutARequest() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.empty());

        assertThrows(DaikinCommunicationForbiddenException.class, client::refreshUnitsData);

        assertTrue(requests.isEmpty());
    }

    @Test
    public void temporaryTokenFailureIsNotReportedAsMissingAuthorization() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A))
                .thenThrow(new TransientOAuthException("offline", new IOException()));

        DaikinCommunicationException exception = assertThrows(DaikinCommunicationException.class,
                client::refreshUnitsData);

        assertFalse(exception instanceof DaikinCommunicationForbiddenException);
    }

    @Test
    public void rejectedRefreshTokenIsReportedAsMissingAuthorization() throws Exception {
        respondWith(401, "");
        doThrow(new OAuthException("invalid_grant")).when(tokenRefresher).refreshToken(HANDLE_A);

        assertThrows(DaikinCommunicationForbiddenException.class, client::refreshUnitsData);
    }

    /**
     * Enqueues a response. The status 0 blocks the request until the end of the test.
     */
    private void respondWith(int status, String body) {
        responses.add(new ServerResponse(status, body, null));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new ReceivedRequest(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            ServerResponse response = responses.remove();
            if (response.status() == 0) {
                blockingRequestReceived.countDown();
                try {
                    releaseBlockingRequest.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            String retryAfter = response.retryAfter();
            if (retryAfter != null) {
                exchange.getResponseHeaders().add("Retry-After", retryAfter);
            }
            exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private List<String> usedAuthorizations() {
        return requests.stream().map(ReceivedRequest::authorization).toList();
    }

    private List<String> unitIds(OnectaConnectionClient client) {
        return client.getUnits().getAll().stream().map(Unit::getId).toList();
    }
}
