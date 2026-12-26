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
package org.openhab.binding.onecta.internal.config;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Configuration of the things that represent a part of a unit.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class OnectaUnitConfiguration {

    public String unitID = "";

    /** Seconds after a command in which polled data may still contain the former value. Not used by all things. */
    public int refreshDelay = 15;
}
