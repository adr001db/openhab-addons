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
package org.openhab.binding.onecta.internal.api.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandFloat;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandInteger;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandOnOff;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandString;

import com.google.gson.Gson;

/**
 * @author Alexander Drent - Initial contribution
 */
public class CommandsTest {

    @Test
    public void commandsAreSerialized() {
        // The binding sends commands serialized with Gson (OnectaConnectionClient), which omits null fields
        Gson mapper = new Gson();
        assertEquals("{\"value\":25.5,\"path\":\"Sample context\"}",
                mapper.toJson(new CommandFloat(25.5f, "Sample context")));

        assertEquals("{\"value\":25,\"path\":\"Sample context\"}",
                mapper.toJson(new CommandInteger(25, "Sample context")));

        assertEquals("{\"value\":\"test\"}", mapper.toJson(new CommandString("test")));
        assertEquals("{\"value\":\"test\",\"path\":\"Sample context\"}",
                mapper.toJson(new CommandString("test", "Sample context")));

        assertEquals("{\"value\":\"off\"}", mapper.toJson(new CommandOnOff(Enums.OnOff.OFF)));
    }
}
