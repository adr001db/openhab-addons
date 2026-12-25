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

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpMethod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthTokenRefresher;

/**
 * Tests for {@link OnectaConnectionClient}.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
public class OnectaConnectionClientTest {

    private static final String HANDLE_A = "onecta:account:a";
    private static final String HANDLE_B = "onecta:account:b";

    private @Mock @NonNullByDefault({}) HttpClient httpClient;
    private @Mock @NonNullByDefault({}) OAuthTokenRefresher tokenRefresher;

    private final HttpFields.Mutable requestHeaders = HttpFields.build();
    private @NonNullByDefault({}) OnectaConnectionClient client;

    @BeforeEach
    public void setUp() {
        client = new OnectaConnectionClient(httpClient, tokenRefresher, HANDLE_A);
    }

    @Test
    public void unitsAreEmptyBeforeTheFirstRefresh() {
        assertTrue(client.getUnits().getAll().isEmpty());
        assertNull(client.getUnit("1"));
    }

    @Test
    public void clientsOfDifferentAccountsDoNotShareTokensOrUnits() throws Exception {
        OnectaConnectionClient otherClient = new OnectaConnectionClient(httpClient, tokenRefresher, HANDLE_B);
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.of("tokenA"));
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_B)).thenReturn(Optional.of("tokenB"));

        respondWith(200, "[{\"_id\":\"1\"}]");
        client.refreshUnitsData();
        assertEquals("Bearer tokenA", requestHeaders.get(HttpHeader.AUTHORIZATION));

        respondWith(200, "[{\"_id\":\"2\"}]");
        otherClient.refreshUnitsData();
        assertEquals("Bearer tokenB", requestHeaders.get(HttpHeader.AUTHORIZATION));

        assertEquals(List.of("1"), unitIds(client));
        assertEquals(List.of("2"), unitIds(otherClient));
    }

    @Test
    public void refreshReplacesTheSnapshotAndKeepsTheOldOneIntact() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.of("tokenA"));
        respondWith(200, "[{\"_id\":\"1\"},{\"_id\":\"2\"}]");
        client.refreshUnitsData();
        List<Unit> oldSnapshot = client.getUnits().getAll();

        respondWith(200, "[{\"_id\":\"3\"}]");
        client.refreshUnitsData();

        assertEquals(2, oldSnapshot.size());
        assertEquals(List.of("3"), unitIds(client));
    }

    @Test
    public void unitsAreKeptWhenTheResponseIsInvalid() throws Exception {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.of("tokenA"));
        respondWith(200, "[{\"_id\":\"1\"}]");
        client.refreshUnitsData();

        for (String invalidResponse : List.of("", "{\"message\":\"no array\"}", "no json")) {
            respondWith(200, invalidResponse);
            assertThrows(DaikinCommunicationException.class, client::refreshUnitsData, invalidResponse);
            assertEquals(List.of("1"), unitIds(client));
        }
    }

    @Test
    public void refreshFailsWithoutRequestWhenTheAccountIsNotPaired() {
        when(tokenRefresher.getAccessTokenFromStorage(HANDLE_A)).thenReturn(Optional.empty());
        doThrow(new OAuthException("OAuth client service is not available.")).when(tokenRefresher)
                .refreshToken(HANDLE_A);

        assertThrows(DaikinCommunicationException.class, client::refreshUnitsData);

        verifyNoInteractions(httpClient);
    }

    private List<String> unitIds(OnectaConnectionClient client) {
        return client.getUnits().getAll().stream().map(Unit::getId).toList();
    }

    private void respondWith(int status, @Nullable String body) throws Exception {
        ContentResponse response = mock(ContentResponse.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getContentAsString()).thenReturn(body);
        when(response.getHeaders()).thenReturn(HttpFields.EMPTY);

        Request request = mock(Request.class);
        when(request.method(any(HttpMethod.class))).thenReturn(request);
        when(request.headers(any())).thenAnswer(invocation -> {
            requestHeaders.clear();
            Consumer<HttpFields.Mutable> headers = invocation.getArgument(0);
            headers.accept(requestHeaders);
            return request;
        });
        when(request.timeout(anyLong(), any())).thenReturn(request);
        when(request.send()).thenReturn(response);
        when(httpClient.newRequest(anyString())).thenReturn(request);
    }
}
