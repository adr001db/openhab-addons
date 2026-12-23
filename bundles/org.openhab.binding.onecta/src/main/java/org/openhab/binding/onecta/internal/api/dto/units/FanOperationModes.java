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
public class FanOperationModes {

    private FanOnlyClass heating;
    private FanOnlyClass cooling;
    private FanOnlyClass auto;
    private FanOnlyClass dry;
    private FanOnlyClass fanOnly;

    public FanOnlyClass getFanOperationMode(Enums.OperationMode operationMode) {
        if (Enums.OperationMode.HEAT.equals(operationMode)) {
            return this.heating;
        } else if (Enums.OperationMode.COLD.equals(operationMode)) {
            return this.cooling;
        } else if (Enums.OperationMode.AUTO.equals(operationMode)) {
            return this.auto;
        } else if (Enums.OperationMode.FAN.equals(operationMode)) {
            return this.fanOnly;
        } else if (Enums.OperationMode.DEHUMIDIFIER.equals(operationMode)) {
            return this.dry;
        } else
            return null;
    }

    public FanOnlyClass getHeating() {
        return heating;
    }

    public FanOnlyClass getCooling() {
        return cooling;
    }

    public FanOnlyClass getAuto() {
        return auto;
    }

    public FanOnlyClass getDry() {
        return dry;
    }

    public FanOnlyClass getFanOnly() {
        return fanOnly;
    }
}
