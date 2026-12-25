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

import static org.openhab.binding.onecta.internal.api.Enums.ManagementPoint;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.OnectaTranslationProvider;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.handler.OnectaBridgeHandler;
import org.openhab.core.config.discovery.AbstractThingHandlerDiscoveryService;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ServiceScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link DeviceDiscoveryService} discovers the units of an Onecta account.
 *
 * @author Alexander Drent - Initial contribution
 */
@Component(scope = ServiceScope.PROTOTYPE, service = DeviceDiscoveryService.class)
@NonNullByDefault
public class DeviceDiscoveryService extends AbstractThingHandlerDiscoveryService<OnectaBridgeHandler> {
    private final Logger logger = LoggerFactory.getLogger(DeviceDiscoveryService.class);
    private static final int TIMEOUT_SECONDS = 10;
    private final OnectaTranslationProvider translationProvider;
    private Set<ThingUID> polledThings = Set.of();

    @Activate
    public DeviceDiscoveryService(@Reference OnectaTranslationProvider translationProvider) {
        super(OnectaBridgeHandler.class, Set.copyOf(DISCOVERABLE_THING_TYPES.values()), TIMEOUT_SECONDS);
        this.translationProvider = translationProvider;
    }

    @Override
    public void startScan() {
        logger.debug("Starting discovery.");
        scheduler.execute(this::scan);
    }

    /**
     * The units only change when the bridge polls them.
     */
    @Override
    protected void startBackgroundDiscovery() {
        logger.debug("Starting background discovery");
        thingHandler.setUnitsListener(this::updateResults);
        updateResults();
    }

    @Override
    protected void stopBackgroundDiscovery() {
        logger.debug("Stopping background discovery");
        thingHandler.setUnitsListener(null);
    }

    /**
     * Only the results of units that were removed from the account are removed. Removing all older results could hit
     * the current ones as well, because the inbox receives them asynchronously.
     */
    private synchronized void updateResults() {
        Set<ThingUID> currentThings = scan();
        polledThings.stream().filter(thingUID -> !currentThings.contains(thingUID)).forEach(this::thingRemoved);
        polledThings = currentThings;
    }

    /**
     * @return the discovered things
     */
    protected Set<ThingUID> scan() {
        logger.debug("Scanning for devices");

        Set<ThingUID> thingUIDs = new HashSet<>();
        for (Unit unit : thingHandler.getUnits()) {
            thingDiscover(unit, thingUIDs);
        }
        return thingUIDs;
    }

    private void thingDiscover(Unit unit, Set<ThingUID> thingUIDs) {
        String unitId = unit.getId();
        if (unitId == null || unitId.isBlank()) {
            logger.debug("Ignoring a unit without an ID");
            return;
        }
        String unitName = unit.getDisplayName();

        for (Map.Entry<ManagementPoint, ThingTypeUID> entry : DISCOVERABLE_THING_TYPES.entrySet()) {
            ManagementPoint onectaManagementPoint = entry.getKey();
            ThingTypeUID thingTypeUID = entry.getValue();

            if (unit.findManagementPointsByType(onectaManagementPoint.getValue()) != null) {
                ThingUID bridgeUID = this.thingHandler.getThing().getUID();
                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put(CONFIG_PAR_UNITID, unitId);

                ThingUID thingUID = new ThingUID(thingTypeUID, bridgeUID, unitId);
                DiscoveryResult discoveryResult = DiscoveryResultBuilder.create(thingUID).withProperties(properties)
                        .withRepresentationProperty(CONFIG_PAR_UNITID).withBridge(bridgeUID)
                        .withLabel(translationProvider.getText("discovery.found.thing.inbox",
                                translationProvider.getText("thing-type.onecta." + thingTypeUID.getId() + ".label"),
                                unitName))
                        .build();

                thingDiscovered(discoveryResult);
                thingUIDs.add(thingUID);
                logger.debug("Discovered a onecta {} unit '{}' with ID '{}'", onectaManagementPoint.getValue(),
                        unitName, unitId);
            }
        }
    }

    @Override
    protected void thingDiscovered(DiscoveryResult discoveryResult) {
        super.thingDiscovered(discoveryResult);
    }
}
