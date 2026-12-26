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

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.config.OnectaUnitConfiguration;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
import org.openhab.binding.onecta.internal.service.DataTransportService;
import org.openhab.binding.onecta.internal.type.TypeHandler;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.unit.SIUnits;
import org.openhab.core.library.unit.Units;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.binding.BaseThingHandler;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link AbstractOnectaHandler} abstract for all Onecta Handlers
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - Common handling of commands and polled data
 */
@NonNullByDefault
public abstract class AbstractOnectaHandler extends BaseThingHandler {

    /** two days in periods of two hours */
    protected static final int PERIODS = 24;
    /** the last and the current week */
    protected static final int DAYS = 14;
    /** the last and the current year */
    protected static final int MONTHS = 24;

    private static final String PROPERTY_NAME = "name";
    private static final long UPDATE_DELAY_MILLIS = 1000;

    private final Logger logger = LoggerFactory.getLogger(AbstractOnectaHandler.class);
    private final Enums.ManagementPoint managementPointType;
    private final TimeZoneProvider timeZoneProvider;
    // created with each initialization, because the configuration may have changed
    private volatile @Nullable DataTransportService dataTransportService;
    private int runningCommands;
    private @Nullable ScheduledFuture<?> updateJob;
    // replaced by tests
    ScheduledExecutorService updateScheduler = scheduler;

    /**
     * @param managementPointType the part of the unit that is represented by the thing
     */
    protected AbstractOnectaHandler(Thing thing, Enums.ManagementPoint managementPointType,
            TimeZoneProvider timeZoneProvider) {
        super(thing);
        this.timeZoneProvider = timeZoneProvider;
        this.managementPointType = managementPointType;
    }

    @Override
    public void initialize() {
        OnectaUnitConfiguration config = getConfigAs(OnectaUnitConfiguration.class);
        if (config.unitID.isBlank()) {
            updateStatus(ThingStatusDetail.CONFIGURATION_ERROR, "@text/offline.missing-unit-id");
            return;
        }
        if (getBridge() == null) {
            updateStatus(ThingStatusDetail.CONFIGURATION_ERROR, "@text/offline.missing-bridge");
            return;
        }
        dataTransportService = new DataTransportService(config.unitID, managementPointType,
                Duration.ofSeconds(config.refreshDelay), this::getConnectionClient);
        updateStatus(ThingStatus.UNKNOWN);
        updateFromBridge();
    }

    @Override
    public void dispose() {
        dataTransportService = null;
        synchronized (this) {
            cancelUpdate();
        }
        super.dispose();
    }

    @Override
    public void bridgeStatusChanged(ThingStatusInfo bridgeStatusInfo) {
        if (dataTransportService != null) {
            updateFromBridge();
        }
    }

    /**
     * While the status of the bridge is unknown, its first poll is still pending. It updates the thing.
     */
    private void updateFromBridge() {
        if (isBridgeOnline()) {
            refreshDevice();
        } else {
            Bridge bridge = getBridge();
            if (bridge != null && bridge.getStatus() == ThingStatus.OFFLINE) {
                updateStatus(ThingStatusDetail.BRIDGE_OFFLINE, null);
            }
        }
    }

    /**
     * @return whether the thing was neither disposed nor initialized again while a command was sent
     */
    private boolean isCurrent(DataTransportService data) {
        return data.equals(dataTransportService);
    }

    private boolean isBridgeOnline() {
        Bridge bridge = getBridge();
        return bridge != null && bridge.getStatus() == ThingStatus.ONLINE;
    }

    /**
     * Takes over the data of the last poll.
     */
    public void refreshDevice() {
        DataTransportService data = dataTransportService;
        if (data == null) {
            // not initialized yet
            return;
        }
        data.refreshUnit();
        if (!data.isAvailable()) {
            updateStatus(ThingStatusDetail.CONFIGURATION_ERROR, "@text/offline.unknown-unit-id");
            return;
        }
        if (!data.isConnected()) {
            updateStatus(ThingStatusDetail.COMMUNICATION_ERROR, "@text/offline.unit-not-connected");
            return;
        }
        updateStatus(ThingStatus.ONLINE);
        Map<String, String> properties = editProperties();
        readProperties(data, (name, value) -> {
            if (value != null && !value.isEmpty()) {
                properties.put(name, value);
            }
        });
        updateProperties(properties);
        // the items already show the values of the pending commands
        if (!isCommandPending()) {
            readStates(data, this::updateState);
        }
    }

    private synchronized boolean isCommandPending() {
        return runningCommands > 0 || updateJob != null;
    }

    private synchronized void beginCommand() {
        cancelUpdate();
        runningCommands++;
    }

    /**
     * Updates the channels after the last one of several successive commands. An update after each of them would reset
     * the items to the values of commands that are already outdated.
     */
    private synchronized void endCommand() {
        runningCommands--;
        if (runningCommands == 0 && dataTransportService != null) {
            updateJob = updateScheduler.schedule(this::updateStates, UPDATE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    private synchronized void cancelUpdate() {
        ScheduledFuture<?> updateJob = this.updateJob;
        if (updateJob != null) {
            updateJob.cancel(false);
            this.updateJob = null;
        }
    }

    /**
     * A command can affect several channels, e.g. each operation mode has its own setpoint. If it failed, the item has
     * to be reset.
     */
    private void updateStates() {
        synchronized (this) {
            updateJob = null;
        }
        DataTransportService data = dataTransportService;
        if (data != null && data.isAvailable()) {
            readStates(data, this::updateState);
        }
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        if (command instanceof RefreshType) {
            refreshChannel(channelUID);
            return;
        }
        DataTransportService data = dataTransportService;
        if (data == null) {
            return;
        }

        beginCommand();
        try {
            sendCommand(data, channelUID.getId(), command);
            if (isCurrent(data) && isBridgeOnline() && data.isConnected()) {
                updateStatus(ThingStatus.ONLINE);
            }
        } catch (DaikinCommandRejectedException | DaikinRateLimitException e) {
            // the connection to the unit is not affected
            logger.warn("Cannot execute the command {} for {}: {}", command, channelUID, e.getMessage());
        } catch (DaikinCommunicationException e) {
            logger.debug("Failed to send the command {} for {}", command, channelUID, e);
            if (isCurrent(data) && isBridgeOnline()) {
                updateStatus(ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            }
        } finally {
            endCommand();
        }
    }

    /**
     * Sends a command to the unit.
     *
     * @throws DaikinCommandRejectedException if the channel or the unit does not support the command
     * @throws DaikinCommunicationException if the command could not be sent
     */
    protected void sendCommand(DataTransportService data, String channelId, Command command)
            throws DaikinCommunicationException {
        throw new DaikinCommandRejectedException("The channel is read-only");
    }

    protected static Enums.OnOff toOnOff(Command command) throws DaikinCommandRejectedException {
        if (command instanceof OnOffType) {
            return command == OnOffType.ON ? Enums.OnOff.ON : Enums.OnOff.OFF;
        }
        throw new DaikinCommandRejectedException("ON or OFF expected");
    }

    protected static <E extends Enum<E>> E toEnum(Class<E> type, Command command)
            throws DaikinCommandRejectedException {
        E[] constants = Objects.requireNonNull(type.getEnumConstants());
        for (E constant : constants) {
            if (constant.name().equals(command.toString())) {
                return constant;
            }
        }
        throw new DaikinCommandRejectedException("One of " + Arrays.toString(constants) + " expected");
    }

    /**
     * @param command a temperature in any unit, or a number in °C
     */
    protected static float toCelsius(Command command) throws DaikinCommandRejectedException {
        if (command instanceof DecimalType number) {
            return number.floatValue();
        }
        if (command instanceof QuantityType<?> quantity) {
            QuantityType<?> celsius = quantity.toUnit(SIUnits.CELSIUS);
            if (celsius != null) {
                return celsius.floatValue();
            }
        }
        throw new DaikinCommandRejectedException("Temperature expected");
    }

    /**
     * Passes the static data of the unit to the consumer.
     */
    protected void readProperties(DataTransportService data, BiConsumer<String, @Nullable String> consumer) {
        consumer.accept(PROPERTY_NAME, data.getUnitName());
    }

    /**
     * Passes the state of each channel to the consumer, according to the last poll and the commands sent since then.
     */
    protected abstract void readStates(DataTransportService data, BiConsumer<String, State> consumer);

    /**
     * Updates a single channel with the known data. The cloud is not contacted, because the number of
     * requests per day is limited.
     */
    protected void refreshChannel(ChannelUID channelUID) {
        DataTransportService data = dataTransportService;
        if (data == null || !data.isAvailable()) {
            return;
        }
        readStates(data, (channelId, state) -> {
            if (channelId.equals(channelUID.getId())) {
                updateState(channelId, state);
            }
        });
    }

    /**
     * @param count the number of channels
     * @param consumption the values of the channels, or {@code null} if the unit does not report them
     */
    protected static void readConsumption(BiConsumer<String, State> consumer, String channelIdFormat, int count,
            Float @Nullable [] consumption) {
        for (int i = 0; i < count; i++) {
            consumer.accept(String.format(channelIdFormat, i),
                    consumption == null || consumption.length <= i ? UnDefType.UNDEF
                            : TypeHandler.quantityType(consumption[i], Units.KILOWATT_HOUR));
        }
    }

    /**
     * @param weekly the consumption of the days of the last week, followed by those of the current week
     * @param receivedAt the time at which the data was received
     */
    protected State getCurrentDayConsumption(Float @Nullable [] weekly, @Nullable Instant receivedAt) {
        if (receivedAt == null) {
            return UnDefType.UNDEF;
        }
        ZonedDateTime dateTime = receivedAt.atZone(timeZoneProvider.getTimeZone());
        int day = dateTime.getDayOfWeek().getValue() - 1;
        if (weekly == null || weekly.length <= 7 + day) {
            return UnDefType.UNDEF;
        }
        Float consumption = weekly[7 + day];
        // the days to come are null
        boolean isFormerWeek = day == 0
                && Arrays.stream(weekly, 8, weekly.length).anyMatch(laterDay -> laterDay != null);
        return TypeHandler
                .quantityType(isBeforeFirstUpdateOfDay(dateTime, consumption == null || isFormerWeek) ? Float.valueOf(0)
                        : consumption, Units.KILOWATT_HOUR);
    }

    /**
     * @param monthly the consumption of the months of the last year, followed by those of the current year
     * @param receivedAt the time at which the data was received
     */
    protected State getCurrentYearConsumption(Float @Nullable [] monthly, @Nullable Instant receivedAt) {
        if (monthly == null || monthly.length < 24 || receivedAt == null) {
            return UnDefType.UNDEF;
        }
        double total = 0;
        ZonedDateTime dateTime = receivedAt.atZone(timeZoneProvider.getTimeZone());
        // the months to come are 0 or null
        boolean isFormerYear = Arrays.stream(monthly, 13, 24)
                .anyMatch(laterMonth -> laterMonth != null && laterMonth > 0);
        if (dateTime.getDayOfYear() > 1 || !isBeforeFirstUpdateOfDay(dateTime, isFormerYear)) {
            for (int i = 12; i < 24; i++) {
                Float consumption = monthly[i];
                if (consumption != null) {
                    total += consumption;
                }
            }
        }
        return new QuantityType<>(Math.round(total * 10) / 10D, Units.KILOWATT_HOUR);
    }

    /**
     * Onecta records the consumption in periods of two hours and publishes the first one between 02:00 and 04:00. Until
     * then, there is no consumption of the day. On the first day of a week or year, the values may still be those of
     * the former one.
     *
     * @param isOutdated whether the values do not contain the current day yet
     */
    private static boolean isBeforeFirstUpdateOfDay(ZonedDateTime dateTime, boolean isOutdated) {
        return dateTime.getHour() < 4 && isOutdated;
    }

    /**
     * @return the connection client of the bridge, or {@code null} if the bridge is not available
     */
    protected @Nullable OnectaConnectionClient getConnectionClient() {
        Bridge bridge = getBridge();
        return bridge != null && bridge.getHandler() instanceof OnectaBridgeHandler bridgeHandler
                ? bridgeHandler.getConnectionClient()
                : null;
    }
}
