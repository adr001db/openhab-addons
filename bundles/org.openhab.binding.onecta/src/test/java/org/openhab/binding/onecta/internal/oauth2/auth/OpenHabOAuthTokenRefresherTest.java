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
package org.openhab.binding.onecta.internal.oauth2.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.util.Optional;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.core.auth.client.oauth2.OAuthClientService;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.auth.client.oauth2.OAuthResponseException;

/**
 * Tests for {@link OpenHabOAuthTokenRefresher}.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
public class OpenHabOAuthTokenRefresherTest {

    private static final String HANDLE = "onecta:account:a";

    private @Mock @NonNullByDefault({}) OAuthFactory oauthFactory;
    private @Mock @NonNullByDefault({}) OAuthClientService clientService;
    private @NonNullByDefault({}) OpenHabOAuthTokenRefresher tokenRefresher;

    @BeforeEach
    public void setUp() {
        lenient().when(oauthFactory.getOAuthClientService(HANDLE)).thenReturn(clientService);
        tokenRefresher = new OpenHabOAuthTokenRefresher(oauthFactory);
    }

    @Test
    public void unpairedAccountHasNoToken() {
        when(oauthFactory.getOAuthClientService(HANDLE)).thenReturn(null);

        assertEquals(Optional.empty(), tokenRefresher.getAccessTokenFromStorage(HANDLE));
    }

    @Test
    public void networkErrorIsTransient() throws Exception {
        when(clientService.getAccessTokenResponse()).thenThrow(new IOException("no route"));

        assertThrows(TransientOAuthException.class, () -> tokenRefresher.getAccessTokenFromStorage(HANDLE));
    }

    @Test
    public void rejectedRefreshTokenIsNotTransient() throws Exception {
        when(clientService.refreshToken()).thenThrow(new OAuthResponseException());

        OAuthException exception = assertThrows(OAuthException.class, () -> tokenRefresher.refreshToken(HANDLE));

        assertFalse(exception instanceof TransientOAuthException);
    }

    @Test
    public void interruptionIsPreserved() throws Exception {
        when(clientService.refreshToken()).thenThrow(new IOException(new InterruptedException()));

        assertThrows(TransientOAuthException.class, () -> tokenRefresher.refreshToken(HANDLE));

        assertTrue(Thread.interrupted());
    }
}
