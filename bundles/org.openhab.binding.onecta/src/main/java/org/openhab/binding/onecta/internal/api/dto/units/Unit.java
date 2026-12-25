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

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.openhab.binding.onecta.internal.api.Enums;

import com.google.gson.annotations.SerializedName;

/**
 * @author Alexander Drent - Initial contribution
 */
public class Unit {
    @SerializedName("_id")
    private String id;
    private List<ManagementPoint> managementPoints;
    private String timestamp;
    private GatewaySubValueBoolean isCloudConnectionUp;
    private final transient Instant receivedAt = Instant.now();

    public String getId() {
        return id;
    }

    public List<ManagementPoint> getManagementPoints() {
        return managementPoints == null ? List.of() : managementPoints;
    }

    public GatewaySubValueBoolean getIsCloudConnectionUp() {
        return isCloudConnectionUp;
    }

    public String getTimestamp() {
        return timestamp;
    }

    /**
     * @return the time at which this data was received from Onecta
     */
    public Instant getReceivedAt() {
        return receivedAt;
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
