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

import java.util.Optional;
import java.util.function.Supplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.core.auth.client.oauth2.AccessTokenResponse;
import org.openhab.core.auth.client.oauth2.OAuthClientService;

/**
 * An {@link OAuthTokenRefresher} offers convenient access to OAuth 2 authentication related functionality,
 * especially refreshing the access token.
 *
 * @author Roland Edelhoff - Initial contribution
 * @author Björn Lange - Allow removing tokens from the storage
 */
@NonNullByDefault
public interface OAuthTokenRefresher {
    /**
     * Refreshes the access and refresh tokens for the given service handle.
     *
     * This call will succeed if the access token is still valid or a valid refresh token exists, which can be used to
     * refresh the expired access token. If refreshing fails, an {@link OAuthException} is thrown.
     *
     * @param serviceHandle The service handle identifying the internal OAuth configuration.
     * @throws TransientOAuthException if the token cannot be refreshed for a temporary reason
     * @throws OAuthException if the token cannot be refreshed and the account has to be paired again
     */
    void refreshToken(String serviceHandle) throws OAuthException;

    /**
     * Gets the currently stored access token from persistent storage. An expired token is refreshed.
     *
     * @param serviceHandle The service handle identifying the internal OAuth configuration.
     * @return The currently stored access token or an empty {@link Optional} if there is no stored token.
     * @throws TransientOAuthException if the token cannot be obtained for a temporary reason
     * @throws OAuthException if the token cannot be refreshed and the account has to be paired again
     */
    Optional<String> getAccessTokenFromStorage(String serviceHandle) throws OAuthException;

    /**
     * Stores the tokens of a new pairing. A running refresh of the former tokens is awaited, because it would overwrite
     * the new ones otherwise.
     *
     * @param clientService The service of the account.
     * @param tokenResponse The tokens to store.
     * @throws OAuthException if the tokens cannot be stored
     */
    void importTokens(Supplier<OAuthClientService> clientService, AccessTokenResponse tokenResponse)
            throws OAuthException;

    /**
     * Removes the tokens from persistent storage.
     *
     * Note: Calling this method will force the user to run through the pairing process again in order to obtain a
     * working bridge.
     *
     * @param serviceHandle The service handle identifying the internal OAuth configuration.
     */
    void removeTokensFromStorage(String serviceHandle);
}
