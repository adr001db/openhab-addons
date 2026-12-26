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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandFloat;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandInteger;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandString;

/**
 * The {@link OnectaProperties} class provides the URLs and the bodies of the requests to Onecta.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaProperties {

    private static final String BASE_URL = "https://api.onecta.daikineurope.com/v1/gateway-devices/%s";
    private static final String BASE_URL_COMMAND = "/management-points/%s/characteristics/%s";
    private static final String COMMAND_ONOFFMODE = "onOffMode";
    private static final String COMMAND_POWERFULMODE = "powerfulMode";
    private static final String COMMAND_ECONOMODE = "econoMode";
    private static final String COMMAND_OPERATIONMODE = "operationMode";
    private static final String COMMAND_TEMPERATURECONTROL = "temperatureControl";
    private static final String COMMAND_STREAMERMODE = "streamerMode";
    private static final String COMMAND_SUBPATH_TEMPERATURECONTROL_ROOM = "/operationModes/%s/setpoints/roomTemperature";
    private static final String COMMAND_SUBPATH_TEMPERATURECONTROL_HOTWATERTANK = "/operationModes/%s/setpoints/domesticHotWaterTemperature";
    private static final String COMMAND_SUBPATH_TEMPERATURECONTROL_LEAVINGWATEROFFSET = "/operationModes/%s/setpoints/leavingWaterOffset";
    private static final String COMMAND_SUBPATH_TEMPERATURECONTROL_LEAVINGWATERTEMP = "/operationModes/%s/setpoints/leavingWaterTemperature";
    private static final String COMMAND_FANSPEED_CONTROL = "fanControl";
    private static final String COMMAND_SUBPATH_FANSPEED = "/operationModes/%s/fanSpeed/currentMode";
    private static final String COMMAND_SUBPATH_FANSPEED_FIXED = "/operationModes/%s/fanSpeed/modes/fixed";
    private static final String COMMAND_SUBPATH_FANDIRECTION_HOR = "/operationModes/%s/fanDirection/horizontal/currentMode";
    private static final String COMMAND_SUBPATH_FANDIRECTION_VER = "/operationModes/%s/fanDirection/vertical/currentMode";

    public static String getBaseUrl(String unitId) {
        String url = String.format(BASE_URL, unitId);
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static String getUrlOnOff(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_ONOFFMODE);
    }

    public static String getUrlPowerfulModeOnOff(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_POWERFULMODE);
    }

    public static String getEconoMode(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_ECONOMODE);
    }

    public static String getOperationModeUrl(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_OPERATIONMODE);
    }

    public static CommandString getOperationModeCommand(Enums.OperationMode operationMode) {
        return new CommandString(operationMode.getValue());
    }

    public static String getTemperatureControlUrl(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_TEMPERATURECONTROL);
    }

    public static CommandFloat getTemperatureRoomControlCommand(float value, Enums.OperationMode currentMode) {
        return new CommandFloat(value, String.format(COMMAND_SUBPATH_TEMPERATURECONTROL_ROOM, currentMode.getValue()));
    }

    public static CommandFloat getSetpointLeavingWaterOffsetCommand(float value, Enums.OperationMode currentMode) {
        return new CommandFloat(value,
                String.format(COMMAND_SUBPATH_TEMPERATURECONTROL_LEAVINGWATEROFFSET, currentMode.getValue()));
    }

    public static CommandFloat getSetpointLeavingWaterTemperatureCommand(float value, Enums.OperationMode currentMode) {
        return new CommandFloat(value,
                String.format(COMMAND_SUBPATH_TEMPERATURECONTROL_LEAVINGWATERTEMP, currentMode.getValue()));
    }

    public static CommandFloat getTemperatureHotWaterControlCommand(float value, Enums.OperationMode currentMode) {
        return new CommandFloat(value,
                String.format(COMMAND_SUBPATH_TEMPERATURECONTROL_HOTWATERTANK, currentMode.getValue()));
    }

    public static String getTFanControlUrl(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_FANSPEED_CONTROL);
    }

    public static CommandString getTFanSpeedCurrentCommand(Enums.OperationMode currentMode, Enums.FanSpeed fanspeed) {
        return new CommandString(fanspeed.getValueMode(),
                String.format(COMMAND_SUBPATH_FANSPEED, currentMode.getValue()));
    }

    public static CommandInteger getTFanSpeedFixedCommand(Enums.OperationMode currentMode, Enums.FanSpeed fanspeed) {
        return new CommandInteger(fanspeed.getValueSpeed(),
                String.format(COMMAND_SUBPATH_FANSPEED_FIXED, currentMode.getValue()));
    }

    public static CommandString getTFanDirectionHorCommand(Enums.OperationMode currentMode,
            Enums.FanMovementHor fanMovement) {
        return new CommandString(fanMovement.getValue(),
                String.format(COMMAND_SUBPATH_FANDIRECTION_HOR, currentMode.getValue()));
    }

    public static CommandString getTFanDirectionVerCommand(Enums.OperationMode currentMode,
            Enums.FanMovementVer fanMovement) {
        return new CommandString(fanMovement.getValue(),
                String.format(COMMAND_SUBPATH_FANDIRECTION_VER, currentMode.getValue()));
    }

    public static String getStreamerMode(String unitId, String embeddedId) {
        return String.format(getBaseUrl(unitId) + BASE_URL_COMMAND, embeddedId, COMMAND_STREAMERMODE);
    }
}
