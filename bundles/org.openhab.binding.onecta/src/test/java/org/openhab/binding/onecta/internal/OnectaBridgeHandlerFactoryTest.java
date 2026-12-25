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
package org.openhab.binding.onecta.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.lang.reflect.Field;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.handler.OnectaBridgeHandler;
import org.openhab.binding.onecta.internal.handler.OnectaDeviceHandler;
import org.openhab.binding.onecta.internal.handler.OnectaGatewayHandler;
import org.openhab.binding.onecta.internal.handler.OnectaWaterTankHandler;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthTokenRefresher;
import org.openhab.core.io.net.http.HttpClientFactory;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.BaseThingHandlerFactory;
import org.openhab.core.thing.binding.builder.BridgeBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.osgi.framework.BundleContext;

/**
 *
 * @author Alexander Drent - Initial contribution
 *
 */
@ExtendWith(MockitoExtension.class)
public class OnectaBridgeHandlerFactoryTest {

    private OnectaBridgeHandlerFactory handler;
    @Mock
    private HttpClientFactory httpClientFactoryMock;
    @Mock
    private OAuthTokenRefresher openHabOAuthTokenRefresher;
    @Mock
    private BundleContext bundleContextMock;

    @BeforeEach
    public void setUp() {
        when(httpClientFactoryMock.getCommonHttpClient()).thenReturn(mock(HttpClient.class));
        handler = new OnectaBridgeHandlerFactory(httpClientFactoryMock, openHabOAuthTokenRefresher,
                ZoneId::systemDefault);
    }

    @Test
    public void supportsThingTypeTest() {
        assertEquals(true, handler.supportsThingType(THING_TYPE_BRIDGE));
        assertEquals(true, handler.supportsThingType(THING_TYPE_CLIMATECONTROL));
        assertEquals(true, handler.supportsThingType(THING_TYPE_GATEWAY));
        assertEquals(true, handler.supportsThingType(THING_TYPE_WATERTANK));
    }

    @Test
    public void createHandlerTest() throws NoSuchFieldException, IllegalAccessException {
        Field privateDataTransServiceField = BaseThingHandlerFactory.class.getDeclaredField("bundleContext");
        privateDataTransServiceField.setAccessible(true);
        privateDataTransServiceField.set(handler, bundleContextMock);

        assertInstanceOf(OnectaBridgeHandler.class,
                handler.createHandler(BridgeBuilder.create(THING_TYPE_BRIDGE, "account").build()));
        assertInstanceOf(OnectaDeviceHandler.class, handler.createHandler(thing(THING_TYPE_CLIMATECONTROL)));
        assertInstanceOf(OnectaGatewayHandler.class, handler.createHandler(thing(THING_TYPE_GATEWAY)));
        assertInstanceOf(OnectaWaterTankHandler.class, handler.createHandler(thing(THING_TYPE_WATERTANK)));
        assertNull(handler.createHandler(thing(new ThingTypeUID("onecta", "other"))));
    }

    private static Thing thing(ThingTypeUID thingTypeUID) {
        return ThingBuilder.create(thingTypeUID, "unit").build();
    }

    @Test
    public void eachBridgeUsesItsUidAsOAuthServiceHandle() {
        for (String uid : List.of("onecta:account:a", "onecta:account:b")) {
            Bridge bridge = mock(Bridge.class);
            when(bridge.getThingTypeUID()).thenReturn(THING_TYPE_BRIDGE);
            when(bridge.getUID()).thenReturn(new ThingUID(uid));

            OnectaBridgeHandler bridgeHandler = (OnectaBridgeHandler) Objects
                    .requireNonNull(handler.createHandler(bridge));
            bridgeHandler.getConnectionClient().removeTokens();

            verify(openHabOAuthTokenRefresher).removeTokensFromStorage(uid);
        }
    }
}
