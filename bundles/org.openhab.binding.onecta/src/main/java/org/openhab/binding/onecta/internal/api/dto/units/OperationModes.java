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
package org.openhab.binding.onecta.internal.api.dto.units;

import org.openhab.binding.onecta.internal.api.Enums;

/**
 * @author Alexander Drent - Initial contribution
 */
public class OperationModes {
    private OperationModeSettings heating;
    private OperationModeSettings cooling;
    private OperationModeSettings auto;
    private OperationModeSettings heatingDay;
    private OperationModeSettings heatingNight;

    public OperationModeSettings getOperationMode(Enums.OperationMode operationMode) {
        if (Enums.OperationMode.HEAT.equals(operationMode)) {
            return this.heating;
        } else if (Enums.OperationMode.COLD.equals(operationMode)) {
            return this.cooling;
        } else if (Enums.OperationMode.AUTO.equals(operationMode)) {
            return this.auto;
        } else if (Enums.OperationMode.HEATDAY.equals(operationMode)) {
            return this.heatingDay;
        } else if (Enums.OperationMode.HEATNIGHT.equals(operationMode)) {
            return this.heatingNight;
        }
        return null;
    }
}
