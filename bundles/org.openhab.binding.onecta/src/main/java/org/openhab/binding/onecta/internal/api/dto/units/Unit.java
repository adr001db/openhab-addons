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

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.openhab.binding.onecta.internal.api.Enums;

import com.google.gson.annotations.SerializedName;

/**
 * @author Alexander Drent - Initial contribution
 */
public class Unit {
    @SerializedName("_id")
    private String id;
    @SerializedName("id")
    private UUID initID;
    private String type;
    private String deviceModel;
    private GatwaySubValueBoolean IsCloudConnectionUp;
    private List<ManagementPoint> managementPoints;
    private String embeddedId;
    private String timestamp;

    public String getId() {
        return id;
    }

    public UUID getInitID() {
        return initID;
    }

    public String getType() {
        return type;
    }

    public String getDeviceModel() {
        return deviceModel;
    }

    public GatwaySubValueBoolean getIsCloudConnectionUp() {
        return IsCloudConnectionUp;
    }

    public List<ManagementPoint> getManagementPoints() {
        return managementPoints == null ? List.of() : managementPoints;
    }

    public String getEmbeddedId() {
        return embeddedId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    /**
     * Units without a climateControl management point, like the Daikin Home Hub, are named after the first management
     * point that has a name.
     *
     * @return the name of the unit, or its ID if it has none
     */
    public String getDisplayName() {
        ManagementPoint climateControl = findManagementPointsByType(Enums.ManagementPoint.CLIMATECONTROL.getValue());
        List<ManagementPoint> candidates = climateControl == null ? getManagementPoints() : List.of(climateControl);
        return candidates.stream().filter(Objects::nonNull).map(ManagementPoint::getNameValue)
                .filter(name -> name != null && !name.isEmpty()).findFirst().orElse(id);
    }

    public ManagementPoint findManagementPointsByType(String key) {
        return getManagementPoints().stream().filter(
                managementPoint -> managementPoint != null && key.equals(managementPoint.getManagementPointType()))
                .findFirst().orElse(null);
    }
}
