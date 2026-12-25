/*
 * Copyright (c) 2010-2025 Contributors to the openHAB project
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

import java.util.Objects;
import java.util.Optional;

import org.openhab.binding.onecta.internal.OnectaTranslationProvider;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.api.dto.units.GatwaySubValueString;
import org.openhab.binding.onecta.internal.api.dto.units.ManagementPoint;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.binding.BaseThingHandler;
import org.openhab.core.thing.binding.BridgeHandler;

/**
 * The {@link AbstractOnectaHandler} abstract for all Onecta Handlers
 *
 * @author Alexander Drent - Initial contribution
 */
public abstract class AbstractOnectaHandler extends BaseThingHandler {

    private Enums.ManagementPoint managementPointType;

    public AbstractOnectaHandler(Thing thing) {
        super(thing);
    }

    // ToDo hier moet nog iets mee
    public void setManagementPointType(Enums.ManagementPoint managementPointType) {
        this.managementPointType = managementPointType;
    }

    public abstract void refreshDevice();

    public Unit getUnitData() {
        return getOnectaBridgeHandler().get().getUnitData(getUnitID());
    }
    /*
     * public DataTransportService getDataTransportService() {
     * return getOnectaBridgeHandler().get().getDataTransportService();
     * }
     */

    public String getUnitID() {
        return Optional.ofNullable(thing.getConfiguration().get("unitID")).orElse("").toString();
    }

    public OnectaTranslationProvider getOnectaTranslationProvider() {

        return Objects.requireNonNull(getOnectaBridgeHandler().map(OnectaBridgeHandler::getOnectaTranslationProvider)
                .orElseThrow(() -> new RuntimeException("Translation provider is not available")));
    }

    private Optional<OnectaBridgeHandler> getOnectaBridgeHandler() {
        Bridge bridge = getBridge();
        if (bridge == null) {
            return Optional.empty();
        }

        BridgeHandler handler = bridge.getHandler();
        if (!(handler instanceof OnectaBridgeHandler)) {
            return Optional.empty();
        }

        return Optional.of((OnectaBridgeHandler) handler);
    }

    public ManagementPoint getManagementPoint(Enums.ManagementPoint managementPoint) {
        return getUnitData().findManagementPointsByType(managementPoint.getValue());
    }

    public String getPowerOnOffa() {
        return Optional.ofNullable(getManagementPoint(managementPointType)) // .
                .map(ManagementPoint::getOnOffMode) // .
                .map(GatwaySubValueString::getValue) // .
                .orElse(null);
    }
}
