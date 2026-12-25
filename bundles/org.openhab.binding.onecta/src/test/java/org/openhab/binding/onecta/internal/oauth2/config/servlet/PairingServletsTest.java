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
package org.openhab.binding.onecta.internal.oauth2.config.servlet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.util.stream.Stream;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.oauth2.config.OAuthAuthorizationHandler;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Tests for selecting the bridge to pair in {@link PairAccountServlet} and {@link ForwardToLoginServlet}.
 *
 * @author Christian Schreiner - Initial contribution
 */
@ExtendWith(MockitoExtension.class)
@NonNullByDefault
public class PairingServletsTest {

    private static final String LOGIN_URL = "https://idp.example.org/authorize";

    private @Mock @NonNullByDefault({}) ThingRegistry thingRegistry;
    private @Mock @NonNullByDefault({}) OAuthAuthorizationHandler authorizationHandler;
    private @Mock @NonNullByDefault({}) HttpServletRequest request;

    @BeforeEach
    public void setUp() {
        Thing accountA = thing(THING_TYPE_BRIDGE, "onecta:account:a");
        Thing accountB = thing(THING_TYPE_BRIDGE, "onecta:account:b");
        Thing gateway = thing(THING_TYPE_GATEWAY, "onecta:gateway:a:unit");
        lenient().when(thingRegistry.stream()).thenAnswer(invocation -> Stream.of(accountA, accountB, gateway));
    }

    @Test
    public void authorizationUsesTheSelectedBridgeAsHandle() {
        requestLoginFor("onecta:account:b");
        lenient().when(request.getParameter(ForwardToLoginServlet.RETURN_URL_PARAMETER_NAME))
                .thenReturn("https://openhab/onecta/result");
        when(authorizationHandler.getAuthorizationUrl("https://openhab/onecta/result")).thenReturn(LOGIN_URL);

        String destination = new ForwardToLoginServlet(authorizationHandler, thingRegistry)
                .getRedirectionDestination(request);

        assertEquals(LOGIN_URL, destination);
        verify(authorizationHandler).beginAuthorization("id", "secret", "onecta:account:b");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "onecta:account:missing", "onecta:gateway:a:unit", "not a uid" })
    public void authorizationIsNotStartedForAnUnknownBridge(@Nullable String bridgeUid) {
        requestLoginFor(bridgeUid);

        String destination = new ForwardToLoginServlet(authorizationHandler, thingRegistry)
                .getRedirectionDestination(request);

        assertEquals("/onecta/pair?unknownBridge=true", destination);
        verifyNoInteractions(authorizationHandler);
    }

    @Test
    public void pairingPageOffersOnlyAccountBridges() throws Exception {
        String page = renderPairingPage();

        assertTrue(page.contains("<option value=\"onecta:account:a\">"));
        assertTrue(page.contains("<option value=\"onecta:account:b\">"));
        assertFalse(page.contains("onecta:gateway"));
        assertFalse(page.contains("There is no Onecta Account thing yet"));
    }

    @Test
    public void pairingPageAsksForABridgeWhenThereIsNone() throws Exception {
        when(thingRegistry.stream()).thenReturn(Stream.empty());

        assertTrue(renderPairingPage().contains("There is no Onecta Account thing yet"));
    }

    private String renderPairingPage() throws Exception {
        ResourceLoader resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.loadResourceAsString("pairing.html"))
                .thenReturn("<!-- NO BRIDGE --><select><!-- BRIDGE OPTIONS --></select>");
        when(request.getRequestURL()).thenReturn(new StringBuffer("https://openhab/onecta/pair"));
        return new PairAccountServlet(resourceLoader, thingRegistry).handleGetRequest(request,
                mock(HttpServletResponse.class));
    }

    private void requestLoginFor(@Nullable String bridgeUid) {
        lenient().when(request.getParameter(ForwardToLoginServlet.CLIENT_ID_PARAMETER_NAME)).thenReturn("id");
        lenient().when(request.getParameter(ForwardToLoginServlet.CLIENT_SECRET_PARAMETER_NAME)).thenReturn("secret");
        lenient().when(request.getParameter(ForwardToLoginServlet.BRIDGE_UID_PARAMETER_NAME)).thenReturn(bridgeUid);
    }

    private static Thing thing(ThingTypeUID thingTypeUid, String uid) {
        Thing thing = mock(Thing.class);
        lenient().when(thing.getThingTypeUID()).thenReturn(thingTypeUid);
        lenient().when(thing.getUID()).thenReturn(new ThingUID(uid));
        return thing;
    }
}
