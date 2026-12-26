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
public class FanSpeedFixed {
    private Boolean settable;
    private Integer value;
    private Integer maxValue;
    private Integer minValue;
    private Integer stepValue;

    /**
     * @return whether commands are allowed, which is assumed if Onecta does not state anything
     */
    public boolean isSettable() {
        return !Boolean.FALSE.equals(settable);
    }

    public Integer getValue() {
        return value;
    }

    public void setValue(Integer value) {
        this.value = value;
    }

    public Integer getMaxValue() {
        return maxValue;
    }

    public Integer getMinValue() {
        return minValue;
    }

    public Integer getStepValue() {
        return stepValue;
    }
}
