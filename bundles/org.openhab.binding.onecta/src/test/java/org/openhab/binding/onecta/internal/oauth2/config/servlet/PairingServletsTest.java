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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.binding.onecta.internal.handler.OnectaBridgeHandler;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.config.OAuthAuthorizationHandler;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;

import jakarta.servlet.http.Cookie;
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

    private static final String SCRIPT = "<script>alert(1)</script>";
    private static final String CSRF_TOKEN = "token";
    private static final String REDIRECT_URI = "https://openhab/onecta/result";
    private static final String LOGIN_URL = "https://idp.example.org/authorize";

    private @Mock @NonNullByDefault({}) ThingRegistry thingRegistry;
    private @Mock @NonNullByDefault({}) OAuthAuthorizationHandler authorizationHandler;
    private @Mock @NonNullByDefault({}) HttpServletRequest request;

    @BeforeEach
    public void setUp() {
        Thing accountA = thing(THING_TYPE_BRIDGE, "onecta:account:a");
        Thing accountB = thing(THING_TYPE_BRIDGE, "onecta:account:b");
        Thing gateway = thing(THING_TYPE_GATEWAY, "onecta:gateway:a:unit");
        lenient().when(request.getRequestURL()).thenReturn(new StringBuffer("https://openhab/onecta/pair"));
        lenient().when(thingRegistry.stream()).thenAnswer(invocation -> Stream.of(accountA, accountB, gateway));
    }

    @Test
    public void authorizationUsesTheSelectedBridgeAsHandle() throws Exception {
        requestLoginFor("onecta:account:b");
        when(authorizationHandler.beginAuthorization("id", "secret", "onecta:account:b", REDIRECT_URI))
                .thenReturn(LOGIN_URL);

        String destination = new ForwardToLoginServlet(authorizationHandler, thingRegistry)
                .getRedirectionDestination(request);

        assertEquals(LOGIN_URL, destination);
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

    @Test
    public void authorizationIsNotStartedWithoutARedirectUri() {
        requestLoginFor("onecta:account:a");
        lenient().when(request.getParameter(ForwardToLoginServlet.RETURN_URL_PARAMETER_NAME)).thenReturn(null);

        String destination = new ForwardToLoginServlet(authorizationHandler, thingRegistry)
                .getRedirectionDestination(request);

        assertEquals("/onecta/pair?missingRequestUrl=true", destination);
        verifyNoInteractions(authorizationHandler);
    }

    @Test
    public void credentialsInTheUrlAreNotAccepted() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);

        new ForwardToLoginServlet(authorizationHandler, thingRegistry).doGet(request, response);

        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(authorizationHandler);
    }

    @Test
    public void requestsOfOtherWebsitesAreRejected() {
        requestLoginFor("onecta:account:a");
        ForwardToLoginServlet servlet = new ForwardToLoginServlet(authorizationHandler, thingRegistry);

        when(request.getCookies()).thenReturn(null);
        assertEquals("/onecta/pair?invalidForm=true", servlet.getRedirectionDestination(request));

        when(request.getCookies())
                .thenReturn(new Cookie[] { new Cookie(ServletUtil.CSRF_TOKEN_NAME, "another-token") });
        assertEquals("/onecta/pair?invalidForm=true", servlet.getRedirectionDestination(request));

        when(request.getCookies()).thenReturn(new Cookie[] { new Cookie(ServletUtil.CSRF_TOKEN_NAME, CSRF_TOKEN) });
        when(request.getParameter(ServletUtil.CSRF_TOKEN_NAME)).thenReturn(null);
        assertEquals("/onecta/pair?invalidForm=true", servlet.getRedirectionDestination(request));

        verifyNoInteractions(authorizationHandler);
    }

    @Test
    public void pairingPageProvidesAProtectedToken() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.isSecure()).thenReturn(true);

        String page = renderPairingPage(response);

        ArgumentCaptor<Cookie> captor = ArgumentCaptor.forClass(Cookie.class);
        verify(response).addCookie(captor.capture());
        Cookie cookie = captor.getValue();
        assertEquals(ServletUtil.CSRF_TOKEN_NAME, cookie.getName());
        assertFalse(cookie.getValue().isBlank());
        assertTrue(page.contains("<input value=\"" + cookie.getValue() + "\">"), page);
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.getSecure());
        assertEquals("Strict", cookie.getAttribute("SameSite"));
    }

    @ParameterizedTest
    @CsvSource({ "https://openhab/onecta/pair, https://openhab/onecta/result",
            "https://repair.example.org:8443/onecta/pair, https://repair.example.org:8443/onecta/result" })
    public void redirectUriBelongsToThePairingPage(String requestUrl, String redirectUri) throws Exception {
        when(request.getRequestURL()).thenReturn(new StringBuffer(requestUrl));

        String page = renderPairingPage();

        assertTrue(page.contains("<p>" + redirectUri + "</p>"), page);
    }

    @Test
    public void pairingPageEscapesRequestData() throws Exception {
        when(request.getRequestURL()).thenReturn(new StringBuffer("https://openhab/\"" + SCRIPT + "/pair"));

        String page = renderPairingPage();

        assertFalse(page.contains(SCRIPT), page);
        assertTrue(page.contains("&lt;script&gt;"), page);
    }

    @ParameterizedTest
    @ValueSource(strings = { "missingClientId", "missingClientSecret", "unknownBridge", "failedToDeriveRedirectUrl",
            "invalidForm", "missingRequestUrl" })
    public void pairingPageShowsTheError(String parameterName) throws Exception {
        assertFalse(renderPairingPage().contains("role=\"alert\""));

        lenient().when(request.getParameter(parameterName)).thenReturn("true");

        assertTrue(renderPairingPage().contains("role=\"alert\""));
    }

    @Test
    public void failurePageEscapesTheErrorCode() throws Exception {
        ResourceLoader resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.loadResourceAsString("failure.html")).thenReturn("<!-- ERROR MESSAGE TEXT -->");
        when(request.getParameter(FailureServlet.OAUTH2_ERROR_PARAMETER_NAME)).thenReturn(SCRIPT);

        String page = new FailureServlet(resourceLoader).handleGetRequest(request, mock(HttpServletResponse.class));

        assertFalse(page.contains(SCRIPT), page);
        assertTrue(page.contains("&lt;script&gt;"), page);
    }

    @Test
    public void errorCodeIsEncodedInTheRedirection() {
        when(request.getParameter(ResultServlet.ERROR_PARAMETER_NAME)).thenReturn("a&b=c\r\nd");

        assertEquals("/onecta/failure?oauth2Error=a%26b%3Dc%0D%0Ad",
                new ResultServlet(authorizationHandler, thingRegistry).getRedirectionDestination(request));
    }

    @Test
    public void rejectedLoginEndsTheAuthorization() {
        requestResultWithCode();
        when(request.getParameter(ResultServlet.ERROR_PARAMETER_NAME)).thenReturn("access_denied");

        new ResultServlet(authorizationHandler, thingRegistry).getRedirectionDestination(request);

        verify(authorizationHandler).cancelAuthorization("state");
        verifyNoMoreInteractions(authorizationHandler);
    }

    @Test
    public void pairedBridgeConnectsRightAway() throws Exception {
        OnectaBridgeHandler bridgeHandler = mock(OnectaBridgeHandler.class);
        Thing bridge = mock(Thing.class);
        when(bridge.getHandler()).thenReturn(bridgeHandler);
        when(thingRegistry.get(new ThingUID("onecta:account:b"))).thenReturn(bridge);
        requestResultWithCode();
        when(authorizationHandler.completeAuthorization("code", "state")).thenReturn("onecta:account:b");

        String destination = new ResultServlet(authorizationHandler, thingRegistry).getRedirectionDestination(request);

        assertEquals("/onecta/success", destination);
        verify(bridgeHandler).onAccountPaired();
    }

    @Test
    public void failedPairingDoesNotConnectABridge() throws Exception {
        requestResultWithCode();
        when(authorizationHandler.completeAuthorization("code", "state")).thenThrow(new OAuthException("rejected"));

        String destination = new ResultServlet(authorizationHandler, thingRegistry).getRedirectionDestination(request);

        assertEquals("/onecta/failure?failedToCompleteAuthorization=true", destination);
        verify(thingRegistry, never()).get(any());
    }

    private void requestResultWithCode() {
        lenient().when(request.getParameter(ResultServlet.CODE_PARAMETER_NAME)).thenReturn("code");
        lenient().when(request.getParameter(ResultServlet.STATE_PARAMETER_NAME)).thenReturn("state");
        lenient().when(request.getParameter(ResultServlet.ERROR_PARAMETER_NAME)).thenReturn(null);
    }

    private String renderPairingPage() throws Exception {
        return renderPairingPage(mock(HttpServletResponse.class));
    }

    private String renderPairingPage(HttpServletResponse response) throws Exception {
        ResourceLoader resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.loadResourceAsString("pairing.html")).thenReturn("""
                <!-- NO BRIDGE --><!-- ERROR MESSAGE --><p><!-- redirect_uri --></p>
                <input value="<!-- CSRF TOKEN -->"><select><!-- BRIDGE OPTIONS --></select>""");
        return new PairAccountServlet(resourceLoader, thingRegistry).handleGetRequest(request, response);
    }

    private void requestLoginFor(@Nullable String bridgeUid) {
        lenient().when(request.getCookies())
                .thenReturn(new Cookie[] { new Cookie(ServletUtil.CSRF_TOKEN_NAME, CSRF_TOKEN) });
        lenient().when(request.getParameter(ServletUtil.CSRF_TOKEN_NAME)).thenReturn(CSRF_TOKEN);
        lenient().when(request.getParameter(ForwardToLoginServlet.RETURN_URL_PARAMETER_NAME)).thenReturn(REDIRECT_URI);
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
