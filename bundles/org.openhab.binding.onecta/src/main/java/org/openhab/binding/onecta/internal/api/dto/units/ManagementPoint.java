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
public class ManagementPoint {
    private String embeddedId;
    private String managementPointType;
    private GatewaySubValueBoolean daylightSavingTimeEnabled;
    private GatewaySubValueString errorCode;
    private GatewaySubValueString firmwareVersion;
    private GatewaySubValueBoolean isInErrorState;
    private GatewaySubValueBoolean ledEnabled;
    private GatewaySubValueString ipAddress;
    private GatewaySubValueString macAddress;
    private GatewaySubValueString modelInfo;
    private GatewaySubValueString regionCode;
    private GatewaySubValueString serialNumber;
    private GatewaySubValueString ssid;
    private GatewaySubValueString timeZone;
    private GatewaySubValueString wifiConnectionSSID;
    private GatewaySubValueInteger wifiConnectionStrength;
    private ConsumptionData consumptionData;
    private GatewaySubValueString econoMode;
    private FanControl fanControl;
    private HolidayMode holidayMode;
    private GatewaySubValueBoolean isHolidayModeActive;
    private GatewaySubValueBoolean isInEmergencyState;
    private GatewaySubValueString heatupMode;
    private GatewaySubValueString setpointMode;
    private GatewaySubValueBoolean isInWarningState;
    private GatewaySubValueBoolean isInInstallerState;
    private Name name;
    private GatewaySubValueString onOffMode;
    private GatewaySubValueString operationMode;
    private GatewaySubValueString powerfulMode;
    private SensoryData sensoryData;
    private GatewaySubValueString streamerMode;
    private TemperatureControl temperatureControl;

    public String getEmbeddedId() {
        return embeddedId;
    }

    public String getManagementPointType() {
        return managementPointType;
    }

    public GatewaySubValueBoolean getDaylightSavingTimeEnabled() {
        return daylightSavingTimeEnabled;
    }

    public GatewaySubValueString getErrorCode() {
        return errorCode;
    }

    public GatewaySubValueString getFirmwareVersion() {
        return firmwareVersion;
    }

    public GatewaySubValueBoolean getIsInErrorState() {
        return isInErrorState;
    }

    public GatewaySubValueBoolean getIsInInstallerState() {
        return isInInstallerState;
    }

    public GatewaySubValueBoolean getIsInWarningState() {
        return isInWarningState;
    }

    public GatewaySubValueBoolean getIsLedEnabled() {
        return ledEnabled;
    }

    public GatewaySubValueString getIpAddress() {
        return ipAddress;
    }

    public GatewaySubValueString getMacAddress() {
        return macAddress;
    }

    public GatewaySubValueString getModelInfo() {
        return modelInfo;
    }

    public GatewaySubValueString getRegionCode() {
        return regionCode;
    }

    public GatewaySubValueString getSerialNumber() {
        return serialNumber;
    }

    public GatewaySubValueString getSsid() {
        return ssid;
    }

    public GatewaySubValueString getTimeZone() {
        return timeZone;
    }

    public GatewaySubValueString getWifiConnectionSSID() {
        return wifiConnectionSSID;
    }

    public GatewaySubValueInteger getWifiConnectionStrength() {
        return wifiConnectionStrength;
    }

    public ConsumptionData getConsumptionData() {
        return consumptionData;
    }

    public HolidayMode getHolidayMode() {
        return holidayMode;
    }

    public GatewaySubValueBoolean getisHolidayModeActive() {
        return isHolidayModeActive;
    }

    public GatewaySubValueBoolean getIsInEmergencyState() {
        return isInEmergencyState;
    }

    public Name getName() {
        return name;
    }

    public String getNameValue() {
        return name != null ? name.getValue() : "";
    }

    public GatewaySubValueString getOnOffMode() {
        return onOffMode;
    }

    public GatewaySubValueString getOperationMode() {
        return operationMode;
    }

    public GatewaySubValueString getHeatupMode() {
        return heatupMode;
    }

    public GatewaySubValueString getSetpointMode() {
        return setpointMode;
    }

    public GatewaySubValueString getPowerfulMode() {
        return powerfulMode;
    }

    public SensoryData getSensoryData() {
        return sensoryData;
    }

    public GatewaySubValueString getStreamerMode() {
        return streamerMode;
    }

    public TemperatureControl getTemperatureControl() {
        return temperatureControl;
    }

    public FanControl getFanControl() {
        return fanControl;
    }

    public GatewaySubValueString getEconoMode() {
        return econoMode;
    }
}
