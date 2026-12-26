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

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Signals that a token could not be obtained for a temporary reason. The account does not have to be paired again.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class TransientOAuthException extends OAuthException {
    private static final long serialVersionUID = 5302861094672816143L;

    public TransientOAuthException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
