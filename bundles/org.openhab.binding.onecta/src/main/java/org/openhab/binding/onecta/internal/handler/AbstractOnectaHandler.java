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
package org.openhab.binding.onecta.internal.handler;

import java.util.Optional;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.binding.BaseThingHandler;

/**
 * The {@link AbstractOnectaHandler} abstract for all Onecta Handlers
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public abstract class AbstractOnectaHandler extends BaseThingHandler {

    public AbstractOnectaHandler(Thing thing) {
        super(thing);
    }

    public abstract void refreshDevice();

    /**
     * @return the connection client of the bridge, or {@code null} if the bridge is not available
     */
    protected @Nullable OnectaConnectionClient getConnectionClient() {
        Bridge bridge = getBridge();
        return bridge != null && bridge.getHandler() instanceof OnectaBridgeHandler bridgeHandler
                ? bridgeHandler.getConnectionClient()
                : null;
    }

    public String getUnitID() {
        return Optional.ofNullable(thing.getConfiguration().get("unitID")).orElse("").toString();
    }
}
