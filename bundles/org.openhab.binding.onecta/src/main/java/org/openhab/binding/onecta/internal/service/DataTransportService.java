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
package org.openhab.binding.onecta.internal.service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.ActionTypesModes;
import org.openhab.binding.onecta.internal.api.dto.units.AutoFanSpeed;
import org.openhab.binding.onecta.internal.api.dto.units.Consumption;
import org.openhab.binding.onecta.internal.api.dto.units.ConsumptionData;
import org.openhab.binding.onecta.internal.api.dto.units.ConsumptionDataValue;
import org.openhab.binding.onecta.internal.api.dto.units.Electrical;
import org.openhab.binding.onecta.internal.api.dto.units.FanControl;
import org.openhab.binding.onecta.internal.api.dto.units.FanControlValue;
import org.openhab.binding.onecta.internal.api.dto.units.FanCurrentMode;
import org.openhab.binding.onecta.internal.api.dto.units.FanDirection;
import org.openhab.binding.onecta.internal.api.dto.units.FanMovement;
import org.openhab.binding.onecta.internal.api.dto.units.FanOnlyClass;
import org.openhab.binding.onecta.internal.api.dto.units.FanSpeedFixed;
import org.openhab.binding.onecta.internal.api.dto.units.GatewaySubValueBoolean;
import org.openhab.binding.onecta.internal.api.dto.units.GatewaySubValueInteger;
import org.openhab.binding.onecta.internal.api.dto.units.GatewaySubValueString;
import org.openhab.binding.onecta.internal.api.dto.units.HolidayMode;
import org.openhab.binding.onecta.internal.api.dto.units.ManagementPoint;
import org.openhab.binding.onecta.internal.api.dto.units.NumericValue;
import org.openhab.binding.onecta.internal.api.dto.units.OperationModeSettings;
import org.openhab.binding.onecta.internal.api.dto.units.SensoryData;
import org.openhab.binding.onecta.internal.api.dto.units.SensoryDataValue;
import org.openhab.binding.onecta.internal.api.dto.units.Setpoints;
import org.openhab.binding.onecta.internal.api.dto.units.TemperatureControl;
import org.openhab.binding.onecta.internal.api.dto.units.TemperatureControlValue;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 *
 * This class is responsible for storing and interpreting the per-unit data obtained from the OnectaConnectionClient.
 * 
 * @author Alexander Drent - Initial contribution
 *
 */
@NonNullByDefault
public class DataTransportService {

    private final Logger logger = LoggerFactory.getLogger(DataTransportService.class);

    private final String unitId;
    private final Enums.ManagementPoint managementPointType;
    // replaced by the polling, while commands read it in other threads
    private volatile @Nullable Unit unit;
    private final Duration settlingTime;
    private final Supplier<@Nullable OnectaConnectionClient> connectionClientSupplier;

    /**
     * @param settlingTime the time after a command in which polled data may still contain the former value
     */
    public DataTransportService(String unitId, Enums.ManagementPoint managementPointType, Duration settlingTime,
            Supplier<@Nullable OnectaConnectionClient> connectionClientSupplier) {
        this.unitId = unitId;
        this.managementPointType = managementPointType;
        this.settlingTime = settlingTime;
        this.connectionClientSupplier = connectionClientSupplier;
    }

    private OnectaConnectionClient getConnectionClient() throws DaikinCommandRejectedException {
        OnectaConnectionClient connectionClient = connectionClientSupplier.get();
        if (connectionClient == null) {
            throw new DaikinCommandRejectedException("The Onecta account is not available");
        }
        return connectionClient;
    }

    /**
     * Takes over the data of the last poll.
     */
    public void refreshUnit() {
        OnectaConnectionClient connectionClient = connectionClientSupplier.get();
        this.unit = connectionClient == null ? null : connectionClient.getUnit(unitId);
    }

    /**
     * Takes over the result of a successful command.
     */
    private void applyAcceptedChange(Consumer<ManagementPoint> change) throws DaikinCommandRejectedException {
        getConnectionClient().applyAcceptedChange(unitId, settlingTime, unit -> {
            ManagementPoint managementPoint = unit.findManagementPointsByType(managementPointType.getValue());
            if (managementPoint != null) {
                change.accept(managementPoint);
            }
        });
        // a poll may have replaced the data while the command was sent
        refreshUnit();
    }

    /**
     * Commands that the unit does not support would only waste one of the few requests per day. Onecta also rejects
     * commands for settings that it does not report ("CHARACTERISTIC_MISSING"), even if the Daikin app offers them.
     */
    private void requireSettable(Function<ManagementPoint, @Nullable GatewaySubValueString> selector, String value,
            String name) throws DaikinCommandRejectedException {
        ManagementPoint managementPoint = getManagementPoint(managementPointType);
        if (managementPoint == null) {
            throw new DaikinCommandRejectedException("There is no data of unit " + unitId);
        }
        GatewaySubValueString setting = selector.apply(managementPoint);
        if (setting == null) {
            throw new DaikinCommandRejectedException("Onecta does not offer the " + name + " for this unit");
        }
        requireSettable(setting.isSettable(), name);
        requireSupportedValue(setting.getValues(), value, name);
    }

    private static void requireSettable(boolean isSettable, String name) throws DaikinCommandRejectedException {
        if (!isSettable) {
            throw new DaikinCommandRejectedException("The unit currently does not allow to change the " + name);
        }
    }

    private void applyAcceptedValue(Function<ManagementPoint, @Nullable GatewaySubValueString> selector, String value)
            throws DaikinCommandRejectedException {
        applyAcceptedChange(managementPoint -> Optional.ofNullable(selector.apply(managementPoint))
                .ifPresent(data -> data.setValue(value)));
    }

    public boolean isAvailable() {
        return getManagementPoint(managementPointType) != null;
    }

    /**
     * @return whether the unit is connected to the cloud. Otherwise its data is outdated.
     */
    public boolean isConnected() {
        Unit unit = this.unit;
        return unit != null && Optional.ofNullable(unit.getIsCloudConnectionUp()).map(GatewaySubValueBoolean::getValue)
                .orElse(true);
    }

    /**
     * @return the time at which the data was received, or {@code null} if there is none
     */
    public @Nullable Instant getReceivedAt() {
        Unit unit = this.unit;
        return unit == null ? null : unit.getReceivedAt();
    }

    private @Nullable ManagementPoint getManagementPoint(Enums.ManagementPoint managementPoint) {
        Unit unit = this.unit;
        return unit == null ? null : unit.findManagementPointsByType(managementPoint.getValue());
    }

    private String getEmbeddedId() throws DaikinCommandRejectedException {
        ManagementPoint managementPoint = getManagementPoint(managementPointType);
        String embeddedId = managementPoint == null ? null : managementPoint.getEmbeddedId();
        if (embeddedId == null) {
            throw new DaikinCommandRejectedException("There is no data of unit " + unitId);
        }
        return embeddedId;
    }

    /**
     * @return the current operation mode, or {@code null} if the management point does not report one
     */
    public Enums.@Nullable OperationMode getCurrentOperationMode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)) //
                .map(ManagementPoint::getOperationMode) //
                .map(GatewaySubValueString::getValue) //
                .map(Enums.OperationMode::fromValue) //
                .orElse(null);
    }

    /**
     * Commands address the settings of the current operation mode, so they are impossible without one.
     */
    private Enums.OperationMode requireCurrentOperationMode() throws DaikinCommandRejectedException {
        Enums.OperationMode operationMode = getCurrentOperationMode();
        if (operationMode == null) {
            throw new DaikinCommandRejectedException("The operation mode of unit " + unitId + " is unknown");
        }
        return operationMode;
    }

    public Enums.@Nullable SetpointMode getSetpointMode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)) //
                .map(ManagementPoint::getSetpointMode) //
                .map(GatewaySubValueString::getValue) //
                .map(Enums.SetpointMode::fromValue) //
                .orElse(null);
    }

    public Enums.@Nullable HeatupMode getHeatupMode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)) //
                .map(ManagementPoint::getHeatupMode) //
                .map(GatewaySubValueString::getValue) //
                .map(Enums.HeatupMode::fromValue) //
                .orElse(null);
    }

    public void setCurrentOperationMode(Enums.OperationMode value) throws DaikinCommunicationException {
        requireSettable(ManagementPoint::getOperationMode, value.getValue(), "operation mode");
        getConnectionClient().setCurrentOperationMode(unitId, getEmbeddedId(), value);
        applyAcceptedValue(ManagementPoint::getOperationMode, value.getValue());
    }

    private Optional<FanOnlyClass> getFanSettings() {
        return Optional.ofNullable(getManagementPoint(Enums.ManagementPoint.CLIMATECONTROL))
                .flatMap(managementPoint -> getFanSettings(managementPoint, getCurrentOperationMode()));
    }

    private static Optional<FanOnlyClass> getFanSettings(ManagementPoint managementPoint,
            Enums.@Nullable OperationMode operationMode) {
        return Optional.ofNullable(managementPoint.getFanControl()).map(FanControl::getValue)
                .map(FanControlValue::getOperationModes).map(modes -> modes.getFanOperationMode(operationMode));
    }

    private @Nullable FanCurrentMode getFanDirectionHor() {
        return getFanSettings().map(FanOnlyClass::getFanDirection).map(FanDirection::getHorizontal)
                .map(FanMovement::getCurrentMode).orElse(null);
    }

    private @Nullable FanCurrentMode getFanDirectionVer() {
        return getFanSettings().map(FanOnlyClass::getFanDirection).map(FanDirection::getVertical)
                .map(FanMovement::getCurrentMode).orElse(null);
    }

    public Enums.@Nullable FanSpeed getCurrentFanspeed() {
        Optional<AutoFanSpeed> fanSpeed = getFanSettings().map(FanOnlyClass::getFanSpeed);
        String fanMode = fanSpeed.map(AutoFanSpeed::getCurrentMode).map(FanCurrentMode::getValue).orElse(null);

        if (Enums.FanSpeed.MODE_FIXED.equals(fanMode)) {
            Integer level = fanSpeed.map(AutoFanSpeed::getModes).map(ActionTypesModes::getFixed)
                    .map(FanSpeedFixed::getValue).orElse(null);
            return level == null ? null : Enums.FanSpeed.fromValue(fanMode + "_" + level);
        }
        return Enums.FanSpeed.fromValue(fanMode);
    }

    /**
     * Sets the fan mode and, if it is fixed, also the level.
     */
    public void setFanSpeed(Enums.FanSpeed value) throws DaikinCommunicationException {
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        boolean isFixed = Enums.FanSpeed.MODE_FIXED.equals(value.getValueMode());
        Optional<AutoFanSpeed> settings = getFanSettings().map(FanOnlyClass::getFanSpeed);
        // check both first, otherwise only a part of the command would be executed
        requireSupported(settings.map(AutoFanSpeed::getCurrentMode).orElse(null), value.getValueMode(), "fan mode");
        if (isFixed) {
            requireSupportedLevel(settings.map(AutoFanSpeed::getModes).map(ActionTypesModes::getFixed).orElse(null),
                    value.getValueSpeed());
        }

        getConnectionClient().setFanMode(unitId, getEmbeddedId(), operationMode, value);
        applyAcceptedChange(
                managementPoint -> getFanSettings(managementPoint, operationMode).map(FanOnlyClass::getFanSpeed)
                        .map(AutoFanSpeed::getCurrentMode).ifPresent(mode -> mode.setValue(value.getValueMode())));
        if (isFixed) {
            getConnectionClient().setFanLevel(unitId, getEmbeddedId(), operationMode, value);
            applyAcceptedChange(managementPoint -> getFanSettings(managementPoint, operationMode)
                    .map(FanOnlyClass::getFanSpeed).map(AutoFanSpeed::getModes).map(ActionTypesModes::getFixed)
                    .ifPresent(level -> level.setValue(value.getValueSpeed())));
        }
    }

    public Enums.@Nullable FanMovementHor getCurrentFanDirectionHor() {
        FanCurrentMode direction = getFanDirectionHor();
        return direction == null ? null : Enums.FanMovementHor.fromValue(direction.getValue());
    }

    public Enums.@Nullable FanMovementVer getCurrentFanDirectionVer() {
        FanCurrentMode direction = getFanDirectionVer();
        return direction == null ? null : Enums.FanMovementVer.fromValue(direction.getValue());
    }

    /**
     * @return the combination of both directions, or {@code null} if there is none for the current settings. A
     *         direction the unit does not have counts as stopped.
     */
    public Enums.@Nullable FanMovement getCurrentFanDirection() {
        boolean hasHorizontal = getFanDirectionHor() != null;
        boolean hasVertical = getFanDirectionVer() != null;
        if (!hasHorizontal && !hasVertical) {
            // e.g. heat pumps, which have no fan control
            return null;
        }
        Enums.FanMovementHor horizontal = hasHorizontal ? getCurrentFanDirectionHor() : Enums.FanMovementHor.STOPPED;
        Enums.FanMovementVer vertical = hasVertical ? getCurrentFanDirectionVer() : Enums.FanMovementVer.STOPPED;
        return horizontal == null || vertical == null ? null : Enums.FanMovement.of(horizontal, vertical);
    }

    /**
     * Sets the direction in both axes. An axis the unit does not have is left out, because Onecta rejects it.
     */
    public void setCurrentFanDirection(Enums.FanMovement value) throws DaikinCommunicationException {
        boolean hasHorizontal = getFanDirectionHor() != null;
        boolean hasVertical = getFanDirectionVer() != null;
        // check both axes first, otherwise only a part of the command would be executed
        if (hasHorizontal || value.getHorizontal() != Enums.FanMovementHor.STOPPED) {
            requireSupported(getFanDirectionHor(), value.getHorizontal().getValue(), "horizontal fan direction");
        }
        if (hasVertical || value.getVertical() != Enums.FanMovementVer.STOPPED || !hasHorizontal) {
            requireSupported(getFanDirectionVer(), value.getVertical().getValue(), "vertical fan direction");
        }
        if (hasHorizontal) {
            setCurrentFanDirectionHor(value.getHorizontal());
        }
        if (hasVertical) {
            setCurrentFanDirectionVer(value.getVertical());
        }
    }

    public void setCurrentFanDirectionHor(Enums.FanMovementHor value) throws DaikinCommunicationException {
        requireSupported(getFanDirectionHor(), value.getValue(), "horizontal fan direction");
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setCurrentFanDirectionHor(unitId, getEmbeddedId(), operationMode, value);
        applyAcceptedChange(managementPoint -> getFanSettings(managementPoint, operationMode)
                .map(FanOnlyClass::getFanDirection).map(FanDirection::getHorizontal).map(FanMovement::getCurrentMode)
                .ifPresent(direction -> direction.setValue(value.getValue())));
    }

    public void setCurrentFanDirectionVer(Enums.FanMovementVer value) throws DaikinCommunicationException {
        requireSupported(getFanDirectionVer(), value.getValue(), "vertical fan direction");
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setCurrentFanDirectionVer(unitId, getEmbeddedId(), operationMode, value);
        applyAcceptedChange(managementPoint -> getFanSettings(managementPoint, operationMode)
                .map(FanOnlyClass::getFanDirection).map(FanDirection::getVertical).map(FanMovement::getCurrentMode)
                .ifPresent(direction -> direction.setValue(value.getValue())));
    }

    private static void requireSupported(@Nullable FanCurrentMode setting, String value, String name)
            throws DaikinCommandRejectedException {
        if (setting == null) {
            throw new DaikinCommandRejectedException("The unit has no " + name + " in the current operation mode");
        }
        requireSettable(setting.isSettable(), name);
        requireSupportedValue(setting.getValues(), value, name);
    }

    private static void requireSupportedValue(String @Nullable [] supportedValues, String value, String name)
            throws DaikinCommandRejectedException {
        if (supportedValues != null && !List.of(supportedValues).contains(value)) {
            throw new DaikinCommandRejectedException(
                    "The unit currently does not support the " + name + " \"" + value + "\"");
        }
    }

    private static void requireSupportedLevel(@Nullable FanSpeedFixed setting, int level)
            throws DaikinCommandRejectedException {
        if (setting == null) {
            throw new DaikinCommandRejectedException("The unit has no fan levels in the current operation mode");
        }
        requireSettable(setting.isSettable(), "fan level");
        Integer min = setting.getMinValue();
        Integer max = setting.getMaxValue();
        if (min != null && level < min || max != null && level > max) {
            throw new DaikinCommandRejectedException(
                    "The fan level %d is out of the range from %d to %d".formatted(level, min, max));
        }
    }

    public @Nullable String getPowerOnOff() {
        return Optional.ofNullable(getManagementPoint(managementPointType)) // .
                .map(ManagementPoint::getOnOffMode) // .
                .map(GatewaySubValueString::getValue) // .
                .orElse(null);
    }

    public @Nullable String getPowerfulModeOnOff() {
        return Optional.ofNullable(getManagementPoint(managementPointType)) //
                .map(ManagementPoint::getPowerfulMode) //
                .map(GatewaySubValueString::getValue) //
                .orElse(null);
    }

    public void setPowerOnOff(Enums.OnOff value) throws DaikinCommunicationException {
        requireSettable(ManagementPoint::getOnOffMode, value.getValue(), "power switch");
        getConnectionClient().setPowerOnOff(unitId, getEmbeddedId(), value);
        applyAcceptedValue(ManagementPoint::getOnOffMode, value.getValue());
    }

    public void setPowerfulModeOnOff(Enums.OnOff value) throws DaikinCommunicationException {
        requireSettable(ManagementPoint::getPowerfulMode, value.getValue(), "powerful mode");
        getConnectionClient().setPowerfulModeOnOff(unitId, getEmbeddedId(), value);
        applyAcceptedValue(ManagementPoint::getPowerfulMode, value.getValue());
    }

    public @Nullable String getEconoMode() {
        return Optional.ofNullable(getManagementPoint(Enums.ManagementPoint.CLIMATECONTROL)) //
                .map(ManagementPoint::getEconoMode) //
                .map(GatewaySubValueString::getValue) //
                .orElse(null);
    }

    public void setEconoMode(Enums.OnOff value) throws DaikinCommunicationException {
        requireSettable(ManagementPoint::getEconoMode, value.getValue(), "econo mode");
        getConnectionClient().setEconoMode(unitId, getEmbeddedId(), value);
        applyAcceptedValue(ManagementPoint::getEconoMode, value.getValue());
    }

    public @Nullable String getUnitName() {
        return Optional.ofNullable(getManagementPoint(managementPointType)) //
                .map(ManagementPoint::getNameValue) //
                .orElse(null);
    }

    private @Nullable NumericValue getSetpoint(Function<Setpoints, @Nullable NumericValue> selector) {
        ManagementPoint managementPoint = getManagementPoint(managementPointType);
        return managementPoint == null ? null : getSetpoint(managementPoint, getCurrentOperationMode(), selector);
    }

    private static @Nullable NumericValue getSetpoint(ManagementPoint managementPoint,
            Enums.@Nullable OperationMode operationMode, Function<Setpoints, @Nullable NumericValue> selector) {
        return Optional.ofNullable(managementPoint.getTemperatureControl()) //
                .map(TemperatureControl::getValue) //
                .map(TemperatureControlValue::getOperationModes) //
                .map(modes -> modes.getOperationMode(operationMode)) //
                .map(OperationModeSettings::getSetpoints) //
                .map(selector::apply) //
                .orElse(null);
    }

    /**
     * Rounds a temperature to the steps of the setpoint, e.g. after a conversion from °F.
     *
     * @throws DaikinCommandRejectedException if the setpoint is not available or the temperature is out of range
     */
    private static float toSetpoint(@Nullable NumericValue setpoint, float value)
            throws DaikinCommandRejectedException {
        if (setpoint == null) {
            throw new DaikinCommandRejectedException("The unit has no such setpoint in the current operation mode");
        }
        requireSettable(setpoint.isSettable(), "setpoint");
        Float min = setpoint.getMinValue();
        Float max = setpoint.getMaxValue();
        Float step = setpoint.getStepValue();
        float rounded = value;
        if (step != null && step > 0) {
            double base = min == null ? 0 : min;
            rounded = (float) (base + Math.round((value - base) / step) * step.doubleValue());
        }
        if (min != null && rounded < min || max != null && rounded > max) {
            throw new DaikinCommandRejectedException(
                    "The temperature %s °C is out of the range from %s to %s °C".formatted(value, min, max));
        }
        return rounded;
    }

    private void applyAcceptedSetpoint(Enums.OperationMode operationMode,
            Function<Setpoints, @Nullable NumericValue> selector, float value) throws DaikinCommandRejectedException {
        applyAcceptedChange(
                managementPoint -> Optional.ofNullable(getSetpoint(managementPoint, operationMode, selector))
                        .ifPresent(setpoint -> setpoint.setValue(value)));
    }

    private static @Nullable Number valueOf(@Nullable NumericValue setpoint) {
        return setpoint == null ? null : setpoint.getValue();
    }

    private static @Nullable Number minOf(@Nullable NumericValue setpoint) {
        return setpoint == null ? null : setpoint.getMinValue();
    }

    private static @Nullable Number maxOf(@Nullable NumericValue setpoint) {
        return setpoint == null ? null : setpoint.getMaxValue();
    }

    private static @Nullable Number stepOf(@Nullable NumericValue setpoint) {
        return setpoint == null ? null : setpoint.getStepValue();
    }

    public @Nullable Number getCurrentTemperatureSet() {
        return valueOf(getSetpoint(Setpoints::getRoomTemperature));
    }

    public void setCurrentTemperatureSet(float value) throws DaikinCommunicationException {
        float setpoint = toSetpoint(getSetpoint(Setpoints::getRoomTemperature), value);
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setCurrentTemperatureRoomSet(unitId, getEmbeddedId(), operationMode, setpoint);
        applyAcceptedSetpoint(operationMode, Setpoints::getRoomTemperature, setpoint);
    }

    public @Nullable Number getCurrentTemperatureSetMin() {
        return minOf(getSetpoint(Setpoints::getRoomTemperature));
    }

    public @Nullable Number getCurrentTemperatureSetMax() {
        return maxOf(getSetpoint(Setpoints::getRoomTemperature));
    }

    public @Nullable Number getCurrentTemperatureSetStep() {
        return stepOf(getSetpoint(Setpoints::getRoomTemperature));
    }

    public @Nullable Number getCurrentTankTemperatureSet() {
        return valueOf(getSetpoint(Setpoints::getdomesticHotWaterTemperature));
    }

    public void setCurrentTankTemperatureSet(float value) throws DaikinCommunicationException {
        float setpoint = toSetpoint(getSetpoint(Setpoints::getdomesticHotWaterTemperature), value);
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setCurrentTemperatureHotWaterSet(unitId, getEmbeddedId(), operationMode, setpoint);
        applyAcceptedSetpoint(operationMode, Setpoints::getdomesticHotWaterTemperature, setpoint);
    }

    public @Nullable Number getCurrentTankTemperatureSetMin() {
        return minOf(getSetpoint(Setpoints::getdomesticHotWaterTemperature));
    }

    public @Nullable Number getCurrentTankTemperatureSetMax() {
        return maxOf(getSetpoint(Setpoints::getdomesticHotWaterTemperature));
    }

    public @Nullable Number getCurrentTankTemperatureSetStep() {
        return stepOf(getSetpoint(Setpoints::getdomesticHotWaterTemperature));
    }

    public @Nullable Number getSetpointLeavingWaterTemperature() {
        return valueOf(getSetpoint(Setpoints::getLeavingWaterTemperature));
    }

    public void setSetpointLeavingWaterTemperature(float value) throws DaikinCommunicationException {
        float setpoint = toSetpoint(getSetpoint(Setpoints::getLeavingWaterTemperature), value);
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setSetpointLeavingWaterTemperature(unitId, getEmbeddedId(), operationMode, setpoint);
        applyAcceptedSetpoint(operationMode, Setpoints::getLeavingWaterTemperature, setpoint);
    }

    public @Nullable Number getSetpointLeavingWaterOffset() {
        return valueOf(getSetpoint(Setpoints::getLeavingWaterOffset));
    }

    public void setSetpointLeavingWaterOffset(float value) throws DaikinCommunicationException {
        float setpoint = toSetpoint(getSetpoint(Setpoints::getLeavingWaterOffset), value);
        Enums.OperationMode operationMode = requireCurrentOperationMode();
        getConnectionClient().setSetpointLeavingWaterOffset(unitId, getEmbeddedId(), operationMode, setpoint);
        applyAcceptedSetpoint(operationMode, Setpoints::getLeavingWaterOffset, setpoint);
    }

    public @Nullable Number getIndoorTemperature() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getSensoryData)//
                .map(SensoryData::getValue)//
                .map(SensoryDataValue::getRoomTemperature)//
                .map(NumericValue::getValue).orElse(null);
    }

    public @Nullable Number getLeavingWaterTemperature() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getSensoryData)//
                .map(SensoryData::getValue)//
                .map(SensoryDataValue::getLeavingWaterTemperature)//
                .map(NumericValue::getValue).orElse(null);
    }

    public @Nullable Number getTankTemperature() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getSensoryData)//
                .map(SensoryData::getValue)//
                .map(SensoryDataValue::getTankTemperature)//
                .map(NumericValue::getValue).orElse(null);
    }

    public @Nullable Number getIndoorHumidity() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getSensoryData)//
                .map(SensoryData::getValue)//
                .map(SensoryDataValue::getRoomHumidity)//
                .map(NumericValue::getValue).orElse(null);
    }

    public @Nullable ZonedDateTime getTimeStamp() {
        Unit unit = this.unit;
        String timestamp = unit == null ? null : unit.getTimestamp();
        if (timestamp == null) {
            return null;
        }
        try {
            return ZonedDateTime.parse(timestamp);
        } catch (DateTimeParseException e) {
            logger.debug("Unit {} reports the invalid timestamp \"{}\"", unitId, timestamp);
            return null;
        }
    }

    public @Nullable Number getOutdoorTemperature() {
        return Optional.ofNullable(getManagementPoint(Enums.ManagementPoint.CLIMATECONTROL))//
                .map(ManagementPoint::getSensoryData)//
                .map(SensoryData::getValue)//
                .map(SensoryDataValue::getOutdoorTemperature)//
                .map(NumericValue::getValue)//
                .orElse(null);
    }

    public @Nullable String getStreamerMode() {
        return Optional.ofNullable(getManagementPoint(Enums.ManagementPoint.CLIMATECONTROL))//
                .map(ManagementPoint::getStreamerMode)//
                .map(GatewaySubValueString::getValue)//
                .orElse(null);
    }

    public void setStreamerMode(Enums.OnOff value) throws DaikinCommunicationException {
        requireSettable(ManagementPoint::getStreamerMode, value.getValue(), "streamer");
        getConnectionClient().setStreamerMode(unitId, getEmbeddedId(), value);
        applyAcceptedValue(ManagementPoint::getStreamerMode, value.getValue());
    }

    public @Nullable Boolean getHolidayMode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getHolidayMode)//
                .map(HolidayMode::getValue)//
                .orElse(null);
    }

    public @Nullable Boolean getIsHolidayModeActive() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getisHolidayModeActive)//
                .map(GatewaySubValueBoolean::getValue)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionCoolingDay() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getCooling)//
                .map(Consumption::getDay)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionCoolingWeek() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getCooling)//
                .map(Consumption::getWeek)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionCoolingMonth() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getCooling)//
                .map(Consumption::getMonth)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionHeatingDay() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getHeating)//
                .map(Consumption::getDay)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionHeatingWeek() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getHeating)//
                .map(Consumption::getWeek)//
                .orElse(null);
    }

    public Float @Nullable [] getConsumptionHeatingMonth() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))//
                .map(ManagementPoint::getConsumptionData)//
                .map(ConsumptionData::getValue)//
                .map(ConsumptionDataValue::getElectrical)//
                .map(Electrical::getHeating)//
                .map(Consumption::getMonth)//
                .orElse(null);
    }

    public @Nullable Boolean getDaylightSavingTimeEnabled() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getDaylightSavingTimeEnabled).map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable String getFirmwareVersion() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getFirmwareVersion).map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable Boolean getIsInErrorState() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getIsInErrorState)
                .map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable String getErrorCode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getErrorCode)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable Boolean getIsInEmergencyState() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getIsInEmergencyState).map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable Boolean getIsInInstallerState() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getIsInInstallerState).map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable Boolean getIsInWarningState() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getIsInWarningState).map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable Boolean getIsLedEnabled() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getIsLedEnabled)
                .map(GatewaySubValueBoolean::getValue).orElse(null);
    }

    public @Nullable String getRegionCode() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getRegionCode)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getSerialNumber() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getSerialNumber)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getSsid() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getSsid)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getTimeZone() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getTimeZone)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getWifiConnectionSsid() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getWifiConnectionSSID).map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable Integer getWifiConnectionStrength() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType))
                .map(ManagementPoint::getWifiConnectionStrength).map(GatewaySubValueInteger::getValue).orElse(null);
    }

    public @Nullable String getModelInfo() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getModelInfo)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getIpAddress() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getIpAddress)
                .map(GatewaySubValueString::getValue).orElse(null);
    }

    public @Nullable String getMacAddress() {
        return Optional.ofNullable(getManagementPoint(this.managementPointType)).map(ManagementPoint::getMacAddress)
                .map(GatewaySubValueString::getValue).orElse(null);
    }
}
