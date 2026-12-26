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
package org.openhab.binding.onecta.internal.oauth2.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.auth.OpenHabOAuthTokenRefresher;
import org.openhab.binding.onecta.internal.oauth2.config.exception.NoOngoingAuthorizationException;
import org.openhab.core.auth.client.oauth2.AccessTokenResponse;
import org.openhab.core.auth.client.oauth2.OAuthClientService;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingUID;

/**
 * Tests for {@link OAuthAuthorizationHandlerImpl}.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
public class OAuthAuthorizationHandlerImplTest {

    private static final String HANDLE = "onecta:account:a";
    private static final String REDIRECT_URI = "https://openhab/onecta/result";
    private static final String LOGIN_URL = "https://idp.example.org/authorize";

    private @Mock @NonNullByDefault({}) OAuthFactory oauthFactory;
    private @Mock @NonNullByDefault({}) OAuthClientService accountService;
    private @Mock @NonNullByDefault({}) OAuthClientService temporaryService;
    private @Mock @NonNullByDefault({}) ScheduledExecutorService scheduler;
    private @Mock @NonNullByDefault({}) ThingRegistry thingRegistry;

    private @NonNullByDefault({}) OAuthAuthorizationHandlerImpl authorizationHandler;

    @BeforeEach
    public void setUp() throws Exception {
        lenient().when(oauthFactory.createOAuthClientService(anyString(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> HANDLE.equals(invocation.getArgument(0)) ? accountService : temporaryService);
        lenient().when(temporaryService.getAuthorizationUrl(eq(REDIRECT_URI), any(), any())).thenReturn(LOGIN_URL);
        lenient().when(scheduler.schedule(any(Runnable.class), anyLong(), any()))
                .thenAnswer(invocation -> mock(ScheduledFuture.class));
        lenient().when(thingRegistry.get(new ThingUID(HANDLE))).thenReturn(mock(Thing.class));
        authorizationHandler = new OAuthAuthorizationHandlerImpl(oauthFactory,
                new OpenHabOAuthTokenRefresher(oauthFactory), thingRegistry, scheduler);
    }

    @Test
    public void tokenIsStoredForTheAccount() throws Exception {
        AccessTokenResponse tokenResponse = new AccessTokenResponse();
        when(temporaryService.getAccessTokenResponseByAuthorizationCode("code", REDIRECT_URI))
                .thenReturn(tokenResponse);
        String state = begin();

        assertEquals(HANDLE, authorizationHandler.completeAuthorization("code", state));

        verify(oauthFactory).createOAuthClientService(eq(HANDLE), any(), any(), eq("id"), eq("secret"), any(), any());
        verify(accountService).importAccessTokenResponse(tokenResponse);
        verifyTemporaryDataIsDeleted();
    }

    @Test
    public void rejectedCodeKeepsTheExistingAuthorization() throws Exception {
        when(temporaryService.getAccessTokenResponseByAuthorizationCode(any(), any()))
                .thenThrow(new IOException("no route"));
        String state = begin();

        assertThrows(OAuthException.class, () -> authorizationHandler.completeAuthorization("code", state));

        verifyAccountIsUntouched();
        verifyTemporaryDataIsDeleted();
    }

    @Test
    public void cancelledAuthorizationCannotBeCompleted() throws Exception {
        String state = begin();

        authorizationHandler.cancelAuthorization(state);

        assertThrows(NoOngoingAuthorizationException.class,
                () -> authorizationHandler.completeAuthorization("code", state));
        verifyAccountIsUntouched();
        verifyTemporaryDataIsDeleted();
    }

    @Test
    public void removedAccountDoesNotGetTokens() throws Exception {
        String state = begin();
        when(thingRegistry.get(new ThingUID(HANDLE))).thenReturn(null);

        assertThrows(NoOngoingAuthorizationException.class,
                () -> authorizationHandler.completeAuthorization("code", state));

        verifyAccountIsUntouched();
        verifyTemporaryDataIsDeleted();
    }

    @Test
    public void authorizationExpires() throws Exception {
        String state = begin();
        ArgumentCaptor<Runnable> timeout = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(timeout.capture(), anyLong(), any());

        timeout.getValue().run();

        assertThrows(NoOngoingAuthorizationException.class,
                () -> authorizationHandler.completeAuthorization("code", state));
        verifyAccountIsUntouched();
        verifyTemporaryDataIsDeleted();
    }

    @Test
    public void newAttemptReplacesTheFormerOneOfTheSameAccount() throws Exception {
        when(temporaryService.getAccessTokenResponseByAuthorizationCode(any(), any()))
                .thenReturn(new AccessTokenResponse());
        String firstState = begin();
        clearInvocations(temporaryService);
        String secondState = begin();

        assertThrows(NoOngoingAuthorizationException.class,
                () -> authorizationHandler.completeAuthorization("code", firstState));
        assertEquals(HANDLE, authorizationHandler.completeAuthorization("code", secondState));
    }

    @Test
    public void unknownStateIsRejected() throws Exception {
        begin();

        assertThrows(NoOngoingAuthorizationException.class,
                () -> authorizationHandler.completeAuthorization("code", "forged"));

        verify(temporaryService, never()).getAccessTokenResponseByAuthorizationCode(any(), any());
    }

    @Test
    public void deactivationEndsTheAuthorization() throws Exception {
        begin();

        authorizationHandler.deactivate();

        verifyAccountIsUntouched();
        verifyTemporaryDataIsDeleted();
    }

    /**
     * @return the state sent to the authorization server
     */
    private String begin() throws Exception {
        assertEquals(LOGIN_URL, authorizationHandler.beginAuthorization("id", "secret", HANDLE, REDIRECT_URI));
        ArgumentCaptor<String> state = ArgumentCaptor.forClass(String.class);
        verify(temporaryService).getAuthorizationUrl(eq(REDIRECT_URI), any(), state.capture());
        return state.getValue();
    }

    private void verifyAccountIsUntouched() {
        verify(oauthFactory, never()).createOAuthClientService(eq(HANDLE), any(), any(), any(), any(), any(), any());
        verify(oauthFactory, never()).deleteServiceAndAccessToken(HANDLE);
    }

    private void verifyTemporaryDataIsDeleted() {
        verify(oauthFactory, times(1)).deleteServiceAndAccessToken(argThat(handle -> !HANDLE.equals(handle)));
    }
}
