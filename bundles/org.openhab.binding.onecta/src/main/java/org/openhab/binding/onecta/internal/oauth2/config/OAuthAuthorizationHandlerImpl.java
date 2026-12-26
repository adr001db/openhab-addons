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

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthTokenRefresher;
import org.openhab.binding.onecta.internal.oauth2.config.exception.NoOngoingAuthorizationException;
import org.openhab.core.auth.client.oauth2.AccessTokenResponse;
import org.openhab.core.auth.client.oauth2.OAuthClientService;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.auth.client.oauth2.OAuthResponseException;
import org.openhab.core.common.ThreadPoolManager;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

/**
 * {@link OAuthAuthorizationHandler} implementation handling the OAuth 2 authorization via openHAB services.
 *
 * The core stores the client ID and the client secret as soon as a client service is created. Therefore a temporary
 * service handle is used until the authorization is completed, otherwise an aborted attempt would destroy the existing
 * authorization of the account.
 *
 * @author Björn Lange - Initial Contribution
 * @author Christian Schreiner - Keep the existing authorization until the new one is completed
 */
@Component(service = OAuthAuthorizationHandler.class)
@NonNullByDefault
public final class OAuthAuthorizationHandlerImpl implements OAuthAuthorizationHandler {
    private static final String TOKEN_URL = OnectaBridgeConstants.THIRD_PARTY_ENDPOINTS_BASENAME + "/token";
    private static final String AUTHORIZATION_URL = OnectaBridgeConstants.THIRD_PARTY_ENDPOINTS_BASENAME + "/authorize";
    private static final String SCOPE = "openid onecta:basic.integration";
    private static final String TEMPORARY_HANDLE_SUFFIX = ":pairing";

    private static final long AUTHORIZATION_TIMEOUT_IN_MINUTES = 5;

    private record Authorization(String handle, String clientId, String clientSecret, String redirectUri,
            ScheduledFuture<?> timeout) {
        String temporaryHandle() {
            return handle + TEMPORARY_HANDLE_SUFFIX;
        }
    }

    private final OAuthFactory oauthFactory;
    private final OAuthTokenRefresher tokenRefresher;
    private final ThingRegistry thingRegistry;
    private final ScheduledExecutorService scheduler;
    private final Map<String, Authorization> authorizationsByState = new ConcurrentHashMap<>();

    /**
     * Creates a new {@link OAuthAuthorizationHandlerImpl}.
     *
     * @param oauthFactory Factory for accessing the {@link OAuthClientService}.
     * @param tokenRefresher Stores the tokens of the accounts.
     * @param thingRegistry openHAB thing registry.
     */
    @Activate
    public OAuthAuthorizationHandlerImpl(@Reference OAuthFactory oauthFactory,
            @Reference OAuthTokenRefresher tokenRefresher, @Reference ThingRegistry thingRegistry) {
        this(oauthFactory, tokenRefresher, thingRegistry,
                ThreadPoolManager.getScheduledPool(ThreadPoolManager.THREAD_POOL_NAME_COMMON));
    }

    OAuthAuthorizationHandlerImpl(OAuthFactory oauthFactory, OAuthTokenRefresher tokenRefresher,
            ThingRegistry thingRegistry, ScheduledExecutorService scheduler) {
        this.oauthFactory = oauthFactory;
        this.tokenRefresher = tokenRefresher;
        this.thingRegistry = thingRegistry;
        this.scheduler = scheduler;
    }

    @Deactivate
    void deactivate() {
        List.copyOf(authorizationsByState.keySet()).forEach(this::cancelAuthorization);
    }

    @Override
    public synchronized String beginAuthorization(String clientId, String clientSecret, String handle,
            String redirectUri) throws OAuthException {
        authorizationsByState.entrySet().stream().filter(entry -> entry.getValue().handle().equals(handle))
                .map(Map.Entry::getKey).toList().forEach(this::cancelAuthorization);

        String state = UUID.randomUUID().toString();
        Authorization authorization = new Authorization(handle, clientId, clientSecret, redirectUri, scheduler
                .schedule(() -> cancelAuthorization(state), AUTHORIZATION_TIMEOUT_IN_MINUTES, TimeUnit.MINUTES));
        authorizationsByState.put(state, authorization);
        try {
            return createClientService(authorization, authorization.temporaryHandle()).getAuthorizationUrl(redirectUri,
                    SCOPE, state);
        } catch (org.openhab.core.auth.client.oauth2.OAuthException e) {
            cancelAuthorization(state);
            throw new OAuthException("Failed to determine authorization URL: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized String completeAuthorization(String authorizationCode, String state)
            throws NoOngoingAuthorizationException, OAuthException {
        Authorization authorization = authorizationsByState.get(state);
        if (authorization == null) {
            throw new NoOngoingAuthorizationException("There is no ongoing authorization.");
        }
        if (thingRegistry.get(new ThingUID(authorization.handle())) == null) {
            // nobody would delete the tokens
            cancelAuthorization(state);
            throw new NoOngoingAuthorizationException("The account was removed during the authorization.");
        }

        try {
            AccessTokenResponse tokenResponse = createClientService(authorization, authorization.temporaryHandle())
                    .getAccessTokenResponseByAuthorizationCode(authorizationCode, authorization.redirectUri());
            tokenRefresher.importTokens(() -> createClientService(authorization, authorization.handle()),
                    tokenResponse);
            return authorization.handle();
        } catch (IOException e) {
            throw new OAuthException("Network error while retrieving token response: " + e.getMessage(), e);
        } catch (OAuthResponseException e) {
            throw new OAuthException("Failed to retrieve token response: " + e.getMessage(), e);
        } catch (org.openhab.core.auth.client.oauth2.OAuthException e) {
            throw new OAuthException("Error while processing Onecta service response: " + e.getMessage(), e);
        } finally {
            cancelAuthorization(state);
        }
    }

    @Override
    public synchronized void cancelAuthorization(String state) {
        Authorization authorization = authorizationsByState.remove(state);
        if (authorization != null) {
            authorization.timeout().cancel(false);
            oauthFactory.deleteServiceAndAccessToken(authorization.temporaryHandle());
        }
    }

    private OAuthClientService createClientService(Authorization authorization, String serviceHandle) {
        return oauthFactory.createOAuthClientService(serviceHandle, TOKEN_URL, AUTHORIZATION_URL,
                authorization.clientId(), authorization.clientSecret(), null, false);
    }
}
