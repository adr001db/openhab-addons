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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.api.OnectaConnectionClient;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.types.Command;
import org.openhab.core.types.State;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Connects the handlers of the units with a mocked bridge and with real responses of Onecta.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
public abstract class AbstractHandlerTest {

    /** has only a vertical swing, supports the airflow for floor heating while heating */
    protected static final String UNIT_VERTICAL_SWING = "1ce8c13f-5271-4343-ac9f-a1b2c3d4e5f6";
    /** has both swings, supports windNice */
    protected static final String UNIT_BOTH_SWINGS = "5e41c4af-a5b8-4175-ac76-a1b2c3d4e5f6";
    /** heat pump with leaving water setpoints and a hot water tank, but without fan control */
    protected static final String UNIT_HEAT_PUMP = "c9cd8376-a32d-423b-acff-a1b2c3d4e5f6";

    private static final ZoneId TIME_ZONE = ZoneId.of("Europe/Amsterdam");
    private static final ThingUID BRIDGE_UID = new ThingUID(THING_TYPE_BRIDGE, "account");

    protected @Mock @NonNullByDefault({}) ThingHandlerCallback callback;
    protected @Mock @NonNullByDefault({}) OnectaConnectionClient connectionClient;
    protected @Mock @NonNullByDefault({}) Bridge bridge;
    private @Mock @NonNullByDefault({}) OnectaBridgeHandler bridgeHandler;

    protected @Mock @NonNullByDefault({}) ScheduledExecutorService updateScheduler;

    protected @NonNullByDefault({}) Thing thing;
    private @Nullable Runnable scheduledUpdate;

    @BeforeEach
    public void setUpBridge() {
        lenient().when(callback.getBridge(BRIDGE_UID)).thenReturn(bridge);
        lenient().when(bridge.getHandler()).thenReturn(bridgeHandler);
        lenient().when(bridge.getStatus()).thenReturn(ThingStatus.ONLINE);
        lenient().when(bridgeHandler.getConnectionClient()).thenReturn(connectionClient);
        lenient().doAnswer(invocation -> {
            Unit unit = connectionClient.getUnit(invocation.getArgument(0));
            Consumer<Unit> change = invocation.getArgument(2);
            if (unit != null) {
                change.accept(unit);
            }
            return null;
        }).when(connectionClient).applyAcceptedChange(any(), any(), any());
        lenient().when(updateScheduler.schedule(any(Runnable.class), anyLong(), any())).thenAnswer(invocation -> {
            Runnable update = invocation.getArgument(0);
            scheduledUpdate = update;
            ScheduledFuture<?> future = mock(ScheduledFuture.class);
            lenient().when(future.cancel(anyBoolean())).thenAnswer(cancellation -> {
                scheduledUpdate = null;
                return true;
            });
            return future;
        });
    }

    protected <H extends AbstractOnectaHandler> H createHandler(ThingTypeUID thingTypeUID,
            BiFunction<Thing, TimeZoneProvider, H> constructor, String unitId) {
        thing = ThingBuilder.create(thingTypeUID, new ThingUID(thingTypeUID, BRIDGE_UID, "unit")).withBridge(BRIDGE_UID)
                .withConfiguration(new Configuration(Map.of(CONFIG_PAR_UNITID, unitId))).build();
        H handler = constructor.apply(thing, () -> TIME_ZONE);
        handler.setCallback(callback);
        handler.updateScheduler = updateScheduler;
        return handler;
    }

    protected static JsonObject readUnit(String unitId) {
        try {
            for (JsonElement unit : JsonParser
                    .parseString(Files.readString(Path.of("src/test/resources/aircoUnits.json"))).getAsJsonArray()) {
                if (unitId.equals(unit.getAsJsonObject().get("_id").getAsString())) {
                    return unit.getAsJsonObject();
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalArgumentException("Unknown unit " + unitId);
    }

    protected static JsonObject managementPoint(JsonObject unit, String type) {
        JsonArray managementPoints = unit.getAsJsonArray("managementPoints");
        for (JsonElement managementPoint : managementPoints) {
            JsonObject object = managementPoint.getAsJsonObject();
            if (object.has("managementPointType") && type.equals(object.get("managementPointType").getAsString())) {
                return object;
            }
        }
        throw new IllegalArgumentException("Unknown management point " + type);
    }

    /**
     * Sets the data returned by the next poll.
     */
    protected void unitReports(JsonObject unit) {
        String unitId = unit.get("_id").getAsString();
        lenient().when(connectionClient.getUnit(unitId))
                .thenReturn(Objects.requireNonNull(new Gson().fromJson(unit, Unit.class)));
    }

    /**
     * Sends a command that is not followed by another one.
     */
    protected void sendCommand(AbstractOnectaHandler handler, String channelId, Command command) {
        sendCommandOfSeveral(handler, channelId, command);
        runScheduledUpdate();
    }

    protected void sendCommandOfSeveral(AbstractOnectaHandler handler, String channelId, Command command) {
        handler.handleCommand(new ChannelUID(thing.getUID(), channelId), command);
    }

    protected void runScheduledUpdate() {
        Runnable update = scheduledUpdate;
        scheduledUpdate = null;
        if (update != null) {
            update.run();
        }
    }

    /**
     * @return the last state of each channel
     */
    protected Map<String, State> updatedStates() {
        ArgumentCaptor<ChannelUID> channels = ArgumentCaptor.forClass(ChannelUID.class);
        ArgumentCaptor<State> states = ArgumentCaptor.forClass(State.class);
        verify(callback, atLeast(0)).stateUpdated(channels.capture(), states.capture());
        Map<String, State> result = new LinkedHashMap<>();
        for (int i = 0; i < channels.getAllValues().size(); i++) {
            result.put(channels.getAllValues().get(i).getId(), states.getAllValues().get(i));
        }
        return result;
    }

    protected List<ThingStatusInfo> updatedStatuses() {
        ArgumentCaptor<ThingStatusInfo> statuses = ArgumentCaptor.forClass(ThingStatusInfo.class);
        verify(callback, atLeast(0)).statusUpdated(any(), statuses.capture());
        return statuses.getAllValues();
    }

    protected @Nullable ThingStatus lastStatus() {
        List<ThingStatusInfo> statuses = updatedStatuses();
        return statuses.isEmpty() ? null : statuses.getLast().getStatus();
    }

    protected @Nullable ThingStatusDetail lastStatusDetail() {
        List<ThingStatusInfo> statuses = updatedStatuses();
        return statuses.isEmpty() ? null : statuses.getLast().getStatusDetail();
    }
}
