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

import static org.openhab.binding.onecta.internal.constants.OnectaClimateControlConstants.*;
import static org.openhab.binding.onecta.internal.constants.OnectaWaterTankConstants.*;
import static org.openhab.binding.onecta.internal.type.TypeHandler.*;

import java.util.function.BiConsumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.service.DataTransportService;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.thing.Thing;
import org.openhab.core.types.Command;
import org.openhab.core.types.State;

/**
 * The {@link OnectaWaterTankHandler} is responsible for handling commands, which are
 * sent to one of the channels.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaWaterTankHandler extends AbstractOnectaHandler {

    public OnectaWaterTankHandler(Thing thing, TimeZoneProvider timeZoneProvider) {
        super(thing, Enums.ManagementPoint.WATERTANK, timeZoneProvider);
    }

    @Override
    protected void sendCommand(DataTransportService data, String channelId, Command command)
            throws DaikinCommunicationException {
        switch (channelId) {
            case CHANNEL_HWT_POWER -> data.setPowerOnOff(toOnOff(command));
            case CHANNEL_HWT_POWERFUL_MODE -> data.setPowerfulModeOnOff(toOnOff(command));
            case CHANNEL_HWT_SETTEMP -> data.setCurrentTankTemperatureSet(toCelsius(command));
            default -> super.sendCommand(data, channelId, command);
        }
    }

    @Override
    protected void readStates(DataTransportService data, BiConsumer<String, State> consumer) {
        consumer.accept(CHANNEL_HWT_POWER, onOffType(data.getPowerOnOff()));
        consumer.accept(CHANNEL_HWT_POWERFUL_MODE, onOffType(data.getPowerfulModeOnOff()));
        consumer.accept(CHANNEL_HWT_SETTEMP, temperature(data.getCurrentTankTemperatureSet()));

        consumer.accept(CHANNEL_HWT_OPERATION_MODE, stringType(data.getCurrentOperationMode()));
        consumer.accept(CHANNEL_HWT_ERRORCODE, stringType(data.getErrorCode()));
        consumer.accept(CHANNEL_HWT_IS_IN_EMERGENCY_STATE, onOffType(data.getIsInEmergencyState()));
        consumer.accept(CHANNEL_HWT_IS_IN_ERROR_STATE, onOffType(data.getIsInErrorState()));
        consumer.accept(CHANNEL_HWT_IS_IN_INSTALLER_STATE, onOffType(data.getIsInInstallerState()));
        consumer.accept(CHANNEL_HWT_IS_IN_WARNING_STATE, onOffType(data.getIsInWarningState()));
        consumer.accept(CHANNEL_HWT_IS_HOLIDAY_MODE_ACTIVE, onOffType(data.getIsHolidayModeActive()));
        consumer.accept(CHANNEL_HWT_HEATUP_MODE, stringType(data.getHeatupMode()));
        consumer.accept(CHANNEL_HWT_SETPOINT_MODE, stringType(data.getSetpointMode()));
        consumer.accept(CHANNEL_HWT_TANK_TEMPERATURE, temperature(data.getTankTemperature()));
        consumer.accept(CHANNEL_HWT_SETTEMP_MIN, temperature(data.getCurrentTankTemperatureSetMin()));
        consumer.accept(CHANNEL_HWT_SETTEMP_MAX, temperature(data.getCurrentTankTemperatureSetMax()));
        consumer.accept(CHANNEL_HWT_SETTEMP_STEP, temperature(data.getCurrentTankTemperatureSetStep()));

        readConsumption(consumer, CHANNEL_AC_ENERGY_HEATING_DAY, PERIODS, data.getConsumptionHeatingDay());
        readConsumption(consumer, CHANNEL_AC_ENERGY_HEATING_WEEK, DAYS, data.getConsumptionHeatingWeek());
        readConsumption(consumer, CHANNEL_AC_ENERGY_HEATING_MONTH, MONTHS, data.getConsumptionHeatingMonth());

        // calculate current day and year energy consumption
        consumer.accept(CHANNEL_AC_ENERGY_HEATING_CURRENT_DAY,
                getCurrentDayConsumption(data.getConsumptionHeatingWeek(), data.getReceivedAt()));
        consumer.accept(CHANNEL_AC_ENERGY_HEATING_CURRENT_YEAR,
                getCurrentYearConsumption(data.getConsumptionHeatingMonth(), data.getReceivedAt()));
    }
}
