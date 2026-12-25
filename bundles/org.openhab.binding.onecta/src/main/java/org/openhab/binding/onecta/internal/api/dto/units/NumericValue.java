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
 * A number with its range and step size, e.g. a setpoint or a measured value.
 *
 * @author Alexander Drent - Initial contribution
 */
public class NumericValue {
    private Boolean settable;
    private Float value;
    private Float maxValue;
    private Float minValue;
    private Float stepValue;

    /**
     * @return whether commands are allowed, which is assumed if Onecta does not state anything
     */
    public boolean isSettable() {
        return !Boolean.FALSE.equals(settable);
    }

    public Float getValue() {
        return value;
    }

    public void setValue(Float value) {
        this.value = value;
    }

    public Float getMaxValue() {
        return maxValue;
    }

    public Float getMinValue() {
        return minValue;
    }

    public Float getStepValue() {
        return stepValue;
    }
}
