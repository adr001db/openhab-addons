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
package org.openhab.binding.onecta.internal.api;

import java.util.Arrays;
import java.util.Objects;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * The values used by the Onecta API and their names in openHAB.
 *
 * The {@code fromValue} methods return {@code null} for values that are not known to the binding, because another value
 * would pretend a state the unit does not have.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class Enums {

    private interface ApiValue {
        String getValue();
    }

    private static <E extends Enum<E> & ApiValue> @Nullable E find(Class<E> type, @Nullable String value) {
        if (value == null) {
            return null;
        }
        for (E constant : Objects.requireNonNull(type.getEnumConstants())) {
            if (constant.getValue().equals(value)) {
                return constant;
            }
        }
        return null;
    }

    public enum OnOff implements ApiValue {
        ON("on"),
        OFF("off");

        private final String value;

        OnOff(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable OnOff fromValue(@Nullable String value) {
            return find(OnOff.class, value);
        }
    }

    public enum OperationMode implements ApiValue {
        AUTO("auto"),
        DEHUMIDIFIER("dry"),
        COLD("cooling"),
        HEAT("heating"),
        FAN("fanOnly"),
        HUMIDIFIER("humidification"),
        HEATDAY("heatingDay"),
        HEATNIGHT("heatingNight"),
        STANDBY("standby");

        private final String value;

        OperationMode(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable OperationMode fromValue(@Nullable String value) {
            return find(OperationMode.class, value);
        }
    }

    public enum HeatupMode implements ApiValue {
        REHEATONLY("reheatOnly"),
        SCHEDULEONLY("scheduleOnly"),
        REHEATSCHEDULE("reheatSchedule"),
        SCHEDULEDREHEAT("scheduledReheat");

        private final String value;

        HeatupMode(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable HeatupMode fromValue(@Nullable String value) {
            return find(HeatupMode.class, value);
        }
    }

    public enum SetpointMode implements ApiValue {
        WEATHERDEPENDENT("weatherDependent"),
        WEATHERDEPENDENTHEATINGFIXEDCOOLING("weatherDependentHeatingFixedCooling"),
        WEATHERDEPENDENTCOOLINGFIXEDHEATING("weatherDependentCoolingFixedHeating"),
        FIXED("fixed");

        private final String value;

        SetpointMode(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable SetpointMode fromValue(@Nullable String value) {
            return find(SetpointMode.class, value);
        }
    }

    public enum ManagementPoint {
        GATEWAY("gateway"),
        CLIMATECONTROL("climateControl"),
        WATERTANK("domesticHotWaterTank");

        private final String value;

        ManagementPoint(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }

    public enum FanSpeed implements ApiValue {
        AUTO("auto"),
        SILENCE("quiet"),
        LEVEL_1("fixed_1"),
        LEVEL_2("fixed_2"),
        LEVEL_3("fixed_3"),
        LEVEL_4("fixed_4"),
        LEVEL_5("fixed_5");

        public static final String MODE_FIXED = "fixed";

        private final String value;
        private final String mode;
        private final int speed;

        FanSpeed(String value) {
            this.value = value;
            String[] parts = value.split("_");
            this.mode = parts[0];
            this.speed = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
        }

        @Override
        public String getValue() {
            return value;
        }

        public int getValueSpeed() {
            return speed;
        }

        public String getValueMode() {
            return mode;
        }

        public static @Nullable FanSpeed fromValue(@Nullable String value) {
            return find(FanSpeed.class, value);
        }
    }

    public enum FanMovementHor implements ApiValue {
        STOPPED("stop"),
        SWING("swing");

        private final String value;

        FanMovementHor(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable FanMovementHor fromValue(@Nullable String value) {
            return find(FanMovementHor.class, value);
        }
    }

    public enum FanMovementVer implements ApiValue {
        STOPPED("stop"),
        SWING("swing"),
        WINDNICE("windNice"),
        FLOORHEATING("floorHeatingAirflow");

        private final String value;

        FanMovementVer(String value) {
            this.value = value;
        }

        @Override
        public String getValue() {
            return value;
        }

        public static @Nullable FanMovementVer fromValue(@Nullable String value) {
            return find(FanMovementVer.class, value);
        }
    }

    /**
     * Combines the movement in both directions.
     */
    public enum FanMovement {
        STOPPED(FanMovementHor.STOPPED, FanMovementVer.STOPPED),
        VERTICAL(FanMovementHor.STOPPED, FanMovementVer.SWING),
        VERTICAL_EXTRA(FanMovementHor.STOPPED, FanMovementVer.WINDNICE),
        HORIZONTAL(FanMovementHor.SWING, FanMovementVer.STOPPED),
        VERTICAL_AND_HORIZONTAL(FanMovementHor.SWING, FanMovementVer.SWING),
        VERTICAL_AND_HORIZONTAL_EXTRA(FanMovementHor.SWING, FanMovementVer.WINDNICE);

        private final FanMovementHor horizontal;
        private final FanMovementVer vertical;

        FanMovement(FanMovementHor horizontal, FanMovementVer vertical) {
            this.horizontal = horizontal;
            this.vertical = vertical;
        }

        public FanMovementHor getHorizontal() {
            return horizontal;
        }

        public FanMovementVer getVertical() {
            return vertical;
        }

        /**
         * @return the combination of both movements, or {@code null} if there is none
         */
        public static @Nullable FanMovement of(FanMovementHor horizontal, FanMovementVer vertical) {
            return Arrays.stream(values())
                    .filter(movement -> movement.horizontal == horizontal && movement.vertical == vertical).findFirst()
                    .orElse(null);
        }
    }
}
