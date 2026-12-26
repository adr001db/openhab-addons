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

import java.io.IOException;
import java.util.Optional;
import java.util.function.Supplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.auth.client.oauth2.AccessTokenResponse;
import org.openhab.core.auth.client.oauth2.OAuthClientService;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.auth.client.oauth2.OAuthResponseException;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * Handles refreshing of OAuth2 tokens managed by the openHAB runtime. The access is synchronized, because a running
 * refresh would overwrite tokens that are imported or restore tokens that are removed in the meantime.
 *
 * @author Björn Lange - Initial contribution
 */
@Component
@NonNullByDefault
public final class OpenHabOAuthTokenRefresher implements OAuthTokenRefresher {
    private final OAuthFactory oauthFactory;

    @Activate
    public OpenHabOAuthTokenRefresher(@Reference OAuthFactory oauthFactory) {
        this.oauthFactory = oauthFactory;
    }

    @Override
    public synchronized void refreshToken(String serviceHandle) throws OAuthException {
        OAuthClientService clientService = oauthFactory.getOAuthClientService(serviceHandle);
        if (clientService == null) {
            throw new OAuthException("The account is not paired.");
        }
        try {
            execute(clientService::refreshToken);
        } catch (TransientOAuthException e) {
            if (e.getCause() instanceof org.openhab.core.auth.client.oauth2.OAuthException
                    && !hasRefreshToken(clientService)) {
                throw new OAuthException("There is no refresh token.", e);
            }
            throw e;
        }
    }

    @Override
    public synchronized Optional<String> getAccessTokenFromStorage(String serviceHandle) throws OAuthException {
        OAuthClientService clientService = oauthFactory.getOAuthClientService(serviceHandle);
        if (clientService == null) {
            return Optional.empty();
        }
        AccessTokenResponse tokenResponse = execute(clientService::getAccessTokenResponse);
        return tokenResponse == null ? Optional.empty() : Optional.ofNullable(tokenResponse.getAccessToken());
    }

    private boolean hasRefreshToken(OAuthClientService clientService) throws OAuthException {
        AccessTokenResponse tokenResponse = execute(clientService::getAccessTokenResponse);
        return tokenResponse != null && tokenResponse.getRefreshToken() != null;
    }

    private @Nullable AccessTokenResponse execute(TokenRequest request) throws OAuthException {
        try {
            return request.execute();
        } catch (org.openhab.core.auth.client.oauth2.OAuthException e) {
            throw new TransientOAuthException("Failed to obtain an access token: " + e.getMessage(), e);
        } catch (IOException e) {
            if (e.getCause() instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new TransientOAuthException("Network error while obtaining an access token: " + e.getMessage(), e);
        } catch (OAuthResponseException e) {
            throw new OAuthException("Onecta rejected the token request: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void importTokens(Supplier<OAuthClientService> clientService, AccessTokenResponse tokenResponse)
            throws OAuthException {
        try {
            clientService.get().importAccessTokenResponse(tokenResponse);
        } catch (org.openhab.core.auth.client.oauth2.OAuthException e) {
            throw new OAuthException("Failed to store the tokens: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void removeTokensFromStorage(String serviceHandle) {
        oauthFactory.deleteServiceAndAccessToken(serviceHandle);
    }

    @FunctionalInterface
    private interface TokenRequest {
        @Nullable
        AccessTokenResponse execute()
                throws org.openhab.core.auth.client.oauth2.OAuthException, IOException, OAuthResponseException;
    }
}
