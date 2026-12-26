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

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Signals that a command cannot be executed, either because the unit does not support it or because Onecta refused it.
 * The connection to Onecta is not affected.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class DaikinCommandRejectedException extends DaikinCommunicationException {

    private static final long serialVersionUID = 8174503915267483302L;

    public DaikinCommandRejectedException(String message) {
        super(message);
    }
}
