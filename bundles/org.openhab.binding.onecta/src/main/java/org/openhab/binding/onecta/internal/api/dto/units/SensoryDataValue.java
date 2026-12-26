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

/**
 * @author Alexander Drent - Initial contribution
 */
public class SensoryDataValue {
    private NumericValue roomTemperature;
    private NumericValue roomHumidity;
    private NumericValue outdoorTemperature;
    private NumericValue leavingWaterTemperature;
    private NumericValue tankTemperature;

    public NumericValue getRoomTemperature() {
        return roomTemperature;
    }

    public NumericValue getRoomHumidity() {
        return roomHumidity;
    }

    public NumericValue getOutdoorTemperature() {
        return outdoorTemperature;
    }

    public NumericValue getLeavingWaterTemperature() {
        return leavingWaterTemperature;
    }

    public NumericValue getTankTemperature() {
        return tankTemperature;
    }
}
