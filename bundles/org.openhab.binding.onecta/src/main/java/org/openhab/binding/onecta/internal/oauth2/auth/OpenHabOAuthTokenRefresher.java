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
 * Handles refreshing of OAuth2 tokens managed by the openHAB runtime.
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
    public void refreshToken(String serviceHandle) {
        OAuthClientService clientService = oauthFactory.getOAuthClientService(serviceHandle);
        if (clientService == null) {
            throw new OAuthException("The account is not paired.");
        }
        execute(clientService::refreshToken);
    }

    @Override
    public Optional<String> getAccessTokenFromStorage(String serviceHandle) {
        OAuthClientService clientService = oauthFactory.getOAuthClientService(serviceHandle);
        if (clientService == null) {
            return Optional.empty();
        }
        AccessTokenResponse tokenResponse = execute(clientService::getAccessTokenResponse);
        return tokenResponse == null ? Optional.empty() : Optional.ofNullable(tokenResponse.getAccessToken());
    }

    private @Nullable AccessTokenResponse execute(TokenRequest request) {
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
    public void removeTokensFromStorage(String serviceHandle) {
        oauthFactory.deleteServiceAndAccessToken(serviceHandle);
    }

    @FunctionalInterface
    private interface TokenRequest {
        @Nullable
        AccessTokenResponse execute()
                throws org.openhab.core.auth.client.oauth2.OAuthException, IOException, OAuthResponseException;
    }
}
