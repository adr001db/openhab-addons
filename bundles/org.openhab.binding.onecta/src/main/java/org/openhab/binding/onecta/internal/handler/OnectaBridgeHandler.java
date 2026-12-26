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

import static org.openhab.binding.onecta.internal.config.OnectaAccountConfiguration.MIN_REFRESH_INTERVAL;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.DISCOVERABLE_THING_TYPES;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.config.OnectaAccountConfiguration;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
import org.openhab.binding.onecta.internal.service.DeviceDiscoveryService;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.BaseBridgeHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link OnectaBridgeHandler} polls the units of an Onecta account and passes the data to the handlers of the
 * units.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaBridgeHandler extends BaseBridgeHandler {
    // set by the framework
    private static final String PROPERTY_THING_TYPE_VERSION = "thingTypeVersion";

    private final Logger logger = LoggerFactory.getLogger(OnectaBridgeHandler.class);

    private @Nullable ScheduledFuture<?> pollingJob;
    // incremented when the polling is stopped, so that a poll that is still running does not publish its result
    private volatile int pollingGeneration;
    // whether the current poll follows one that exceeded the rate limit
    private volatile boolean isRetryAfterRateLimit;

    private final OnectaConnectionClient onectaConnectionClient;
    private volatile @Nullable Runnable unitsListener;
    // replaced by tests
    ScheduledExecutorService pollingScheduler = scheduler;

    public OnectaBridgeHandler(Bridge bridge, OnectaConnectionClient onectaConnectionClient) {
        super(bridge);
        this.onectaConnectionClient = onectaConnectionClient;
    }

    public OnectaConnectionClient getConnectionClient() {
        return onectaConnectionClient;
    }

    /**
     * @param unitsListener is called after each successful poll
     */
    public void setUnitsListener(@Nullable Runnable unitsListener) {
        this.unitsListener = unitsListener;
    }

    public List<Unit> getUnits() {
        return onectaConnectionClient.getUnits().getAll();
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
    }

    @Override
    public void initialize() {
        logger.debug("initialize.");
        if (getConfigAs(OnectaAccountConfiguration.class).refreshInterval < MIN_REFRESH_INTERVAL) {
            updateStatus(ThingStatusDetail.CONFIGURATION_ERROR,
                    "@text/offline.refresh-interval-too-short [\"" + MIN_REFRESH_INTERVAL + "\"]");
            return;
        }
        updateStatus(ThingStatus.UNKNOWN);

        startPolling(Duration.ZERO);
    }

    @Override
    public void dispose() {
        logger.debug("Handler disposed.");
        stopPolling();
        super.dispose();
    }

    /**
     * Connects right after the account was paired, instead of waiting for the next poll.
     */
    public synchronized void onAccountPaired() {
        onectaConnectionClient.resetRateLimit();
        if (pollingJob != null) {
            stopPolling();
            startPolling(Duration.ZERO);
        }
    }

    private synchronized void startPolling(Duration initialDelay) {
        int generation = pollingGeneration;
        pollingJob = pollingScheduler.scheduleWithFixedDelay(() -> pollDevices(generation), initialDelay.toSeconds(),
                getConfigAs(OnectaAccountConfiguration.class).refreshInterval, TimeUnit.SECONDS);
    }

    /**
     * Polls right after a waiting time that is shorter than the refresh interval, e.g. if the limit per minute is
     * exceeded. Rejected requests count as well, therefore there is only one such attempt until the next success.
     */
    private synchronized void retryAfterRateLimit(int generation, Duration waitingTime) {
        // one second more, because the seconds are rounded down
        Duration delay = waitingTime.plusSeconds(1);
        if (generation == pollingGeneration && pollingJob != null && !isRetryAfterRateLimit
                && delay.toSeconds() < getConfigAs(OnectaAccountConfiguration.class).refreshInterval) {
            isRetryAfterRateLimit = true;
            stopPolling();
            startPolling(delay);
        }
    }

    private synchronized void stopPolling() {
        pollingGeneration++;
        ScheduledFuture<?> pollingJob = this.pollingJob;
        if (pollingJob != null) {
            // An interruption could lose a new refresh token that Onecta has already issued. For the same reason the
            // OAuth service is not released, which would close it immediately. It does not keep any resources.
            pollingJob.cancel(false);
            this.pollingJob = null;
        }
    }

    @Override
    public void handleRemoval() {
        onectaConnectionClient.removeTokens();
        super.handleRemoval();
    }

    void pollDevices(int generation) {
        logger.debug("pollDevices.");

        try {
            onectaConnectionClient.refreshUnitsData();
        } catch (DaikinCommunicationForbiddenException e) {
            logger.debug("The Onecta account is not authorized", e);
            setOffline(generation, ThingStatusDetail.AUTHORIZATION_PENDING, "@text/offline.account-not-authorized");
            return;
        } catch (DaikinRateLimitException e) {
            logger.debug("The Onecta units were not refreshed: {}", e.getMessage());
            setOffline(generation, ThingStatusDetail.COMMUNICATION_ERROR,
                    "@text/offline.rate-limit-exceeded [\"" + e.getRetryAfterMinutes() + "\"]");
            retryAfterRateLimit(generation, e.getRetryAfter());
            return;
        } catch (DaikinCommunicationException e) {
            logger.debug("Failed to refresh the Onecta units", e);
            setOffline(generation, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            return;
        } catch (RuntimeException e) {
            // must not escape, otherwise the scheduler silently stops polling
            logger.warn("Unexpected error while refreshing the Onecta units: {}", e.getMessage());
            logger.debug("Unexpected error while refreshing the Onecta units", e);
            setOffline(generation, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            return;
        }
        if (generation != pollingGeneration) {
            return;
        }
        isRetryAfterRateLimit = false;
        updateStatus(ThingStatus.ONLINE);
        updateUnitProperties();

        Runnable unitsListener = this.unitsListener;
        if (unitsListener != null) {
            try {
                unitsListener.run();
            } catch (RuntimeException e) {
                logger.warn("Failed to discover the units: {}", e.getMessage());
                logger.debug("Failed to discover the units", e);
            }
        }
        for (Thing thing : getThing().getThings()) {
            if (thing.isEnabled() && thing.getHandler() instanceof AbstractOnectaHandler handler) {
                try {
                    handler.refreshDevice();
                } catch (RuntimeException e) {
                    logger.warn("Failed to refresh {}: {}", thing.getUID(), e.getMessage());
                    logger.debug("Failed to refresh {}", thing.getUID(), e);
                }
            }
        }
    }

    private void setOffline(int generation, ThingStatusDetail detail, @Nullable String description) {
        if (generation == pollingGeneration) {
            updateStatus(detail, description);
        }
    }

    /**
     * Lists the units with the types of their things, because textual configurations need the IDs.
     */
    private void updateUnitProperties() {
        Map<String, String> unitProperties = new HashMap<>();
        for (Unit unit : getUnits()) {
            String unitId = unit.getId();
            if (unitId != null && !unitId.isBlank()) {
                List<String> thingTypes = DISCOVERABLE_THING_TYPES.entrySet().stream()
                        .filter(entry -> unit.findManagementPointsByType(entry.getKey().getValue()) != null)
                        .map(entry -> entry.getValue().getId()).toList();
                unitProperties.put(unitId, unit.getDisplayName() + " (" + String.join(", ", thingTypes) + ")");
            }
        }
        // units that were removed from the account
        editProperties().keySet().stream().filter(name -> !unitProperties.containsKey(name))
                .filter(name -> !PROPERTY_THING_TYPE_VERSION.equals(name)).forEach(name -> updateProperty(name, null));
        updateProperties(unitProperties);
    }

    @Override
    public Collection<Class<? extends ThingHandlerService>> getServices() {
        return Set.of(DeviceDiscoveryService.class);
    }
}
