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
package org.openhab.binding.onecta.internal.exception;

import java.time.Duration;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Signals that the number of requests allowed by Onecta is exceeded.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class DaikinRateLimitException extends DaikinCommunicationException {

    private static final long serialVersionUID = 2759103846618420951L;

    private final Duration retryAfter;

    public DaikinRateLimitException(Duration retryAfter) {
        super("The number of requests allowed by Onecta is exceeded, no further requests for %d minutes"
                .formatted(toMinutes(retryAfter)));
        this.retryAfter = retryAfter;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }

    /**
     * @return the waiting time in minutes, rounded up
     */
    public long getRetryAfterMinutes() {
        return toMinutes(retryAfter);
    }

    private static long toMinutes(Duration duration) {
        return duration.plusSeconds(59).toMinutes();
    }
}
