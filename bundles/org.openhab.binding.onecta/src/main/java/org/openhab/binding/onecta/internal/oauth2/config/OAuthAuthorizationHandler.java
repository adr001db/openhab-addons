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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.config.exception.NoOngoingAuthorizationException;

/**
 * Handles OAuth 2 authorization processes.
 *
 * @author Björn Lange - Initial Contribution
 * @author Christian Schreiner - Identify the authorizations by their state
 */
@NonNullByDefault
public interface OAuthAuthorizationHandler {

    /**
     * Begins the authorization process after the user provided client ID and client secret. An authorization of the
     * same account that is still in progress is replaced. A previous successful authorization remains valid until the
     * new one is completed.
     *
     * @param clientId Client ID.
     * @param clientSecret Client secret.
     * @param handle The service handle identifying the account to authorize.
     * @param redirectUri The URI to which the user is redirected after a successful login. This should point to our own
     *            service.
     * @return The authorization URL to which the user is redirected for the log in.
     * @throws OAuthException if the authorization URL cannot be determined.
     */
    String beginAuthorization(String clientId, String clientSecret, String handle, String redirectUri)
            throws OAuthException;

    /**
     * Completes the authorization by fetching the access token response and persisting it. After this method succeeded
     * the access token can be read from the persistent storage.
     *
     * @param authorizationCode The authorization code sent by the remote service.
     * @param state The state sent by the remote service, which identifies the authorization.
     * @return The service handle identifying the authorized account.
     * @throws NoOngoingAuthorizationException if there is no such authorization in progress.
     * @throws OAuthException if the authorization failed. In this case it is no longer in progress.
     */
    String completeAuthorization(String authorizationCode, String state)
            throws NoOngoingAuthorizationException, OAuthException;

    /**
     * Ends an authorization that was rejected by the remote service.
     *
     * @param state The state sent by the remote service, which identifies the authorization.
     */
    void cancelAuthorization(String state);
}
