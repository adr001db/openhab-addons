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
package org.openhab.binding.onecta.internal.api.dto.commands;

/**
 * @author Alexander Drent - Initial contribution
 */
public class CommandString {
    public String value;

    public String path;

    public CommandString(String value) {
        this.value = value;
    }

    public CommandString(String value, String path) {
        this.value = value;
        this.path = path;
    }
}
