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

import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.service.DeviceDiscoveryService;
import org.openhab.core.thing.*;
import org.openhab.core.thing.binding.BaseBridgeHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link OnectaBridgeHandler} is responsible for handling commands, which are
 * sent to one of the channels.
 *
 * @author Alexander Drent - Initial contribution
 */
@NonNullByDefault
public class OnectaBridgeHandler extends BaseBridgeHandler {
    private final Logger logger = LoggerFactory.getLogger(OnectaBridgeHandler.class);

    private @Nullable ScheduledFuture<?> pollingJob;

    private final OnectaConnectionClient onectaConnectionClient;
    private volatile @Nullable Runnable unitsListener;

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
        updateStatus(ThingStatus.UNKNOWN);

        startPolling();
    }

    @Override
    public void dispose() {
        logger.debug("Handler disposed.");
        stopPolling();
    }

    /**
     * Connects right after the account was paired, instead of waiting for the next poll.
     */
    public synchronized void onAccountPaired() {
        if (pollingJob != null) {
            stopPolling();
            startPolling();
        }
    }

    private synchronized void startPolling() {
        pollingJob = scheduler.scheduleWithFixedDelay(this::pollDevices, 0,
                Integer.parseInt(thing.getConfiguration().get(CONFIG_PAR_REFRESHINTERVAL).toString()),
                TimeUnit.SECONDS);
    }

    private synchronized void stopPolling() {
        ScheduledFuture<?> pollingJob = this.pollingJob;
        if (pollingJob != null) {
            pollingJob.cancel(true);
            this.pollingJob = null;
        }
    }

    @Override
    public void handleRemoval() {
        onectaConnectionClient.removeTokens();
        super.handleRemoval();
    }

    private void pollDevices() {
        logger.debug("pollDevices.");

        try {
            onectaConnectionClient.refreshUnitsData();
        } catch (DaikinCommunicationForbiddenException e) {
            logger.debug("The Onecta account is not authorized", e);
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR,
                    "@text/offline.account-not-authorized");
            return;
        } catch (DaikinCommunicationException e) {
            if (Thread.currentThread().isInterrupted()) {
                logger.debug("Polling was cancelled");
                return;
            }
            logger.debug("Failed to refresh the Onecta units", e);
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            return;
        } catch (RuntimeException e) {
            // must not escape, otherwise the scheduler silently stops polling
            logger.warn("Unexpected error while refreshing the Onecta units: {}", e.getMessage());
            logger.debug("Unexpected error while refreshing the Onecta units", e);
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            return;
        }
        updateStatus(ThingStatus.ONLINE);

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

    @Override
    public Collection<Class<? extends ThingHandlerService>> getServices() {
        return Set.of(DeviceDiscoveryService.class);
    }
}
