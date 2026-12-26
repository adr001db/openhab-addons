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

import java.io.IOException;
import java.util.Arrays;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.config.OAuthAuthorizationHandler;
import org.openhab.core.thing.ThingRegistry;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletName;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletPattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.Servlet;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet gathers and processes required information to perform an authorization with the Onecta service
 * for an existing bridge. Required parameters are the client ID, client secret, redirect URI and the UID of the bridge.
 * If the given parameters are valid, the browser is redirected to the Onecta service login. Otherwise,
 * the browser is redirected to the previous page with an according error message.
 *
 * @author Björn Lange - Initial Contribution
 */
@Component(service = Servlet.class, immediate = true)
@HttpWhiteboardServletName(ServletUtil.ROOT_PATH + "/forwardToLogin")
@HttpWhiteboardServletPattern(ServletUtil.ROOT_PATH + "/forwardToLogin")
@NonNullByDefault
public final class ForwardToLoginServlet extends AbstractRedirectionServlet {
    private static final long serialVersionUID = -9094642228439994183L;

    public static final String CLIENT_ID_PARAMETER_NAME = "clientId";
    public static final String CLIENT_SECRET_PARAMETER_NAME = "clientSecret";
    public static final String RETURN_URL_PARAMETER_NAME = "returnUrl";
    public static final String BRIDGE_UID_PARAMETER_NAME = "bridgeUid";

    private final Logger logger = LoggerFactory.getLogger(ForwardToLoginServlet.class);

    private final OAuthAuthorizationHandler authorizationHandler;
    private final ThingRegistry thingRegistry;

    /**
     * Creates a new {@link ForwardToLoginServlet}.
     *
     * @param authorizationHandler Handler implementing the OAuth authorization process.
     * @param thingRegistry openHAB thing registry.
     */
    @Activate
    public ForwardToLoginServlet(@Reference OAuthAuthorizationHandler authorizationHandler,
            @Reference ThingRegistry thingRegistry) {
        this.authorizationHandler = authorizationHandler;
        this.thingRegistry = thingRegistry;
    }

    /**
     * The credentials are only accepted in the body of a POST request, because URLs end up in browser histories and
     * proxy logs.
     */
    @Override
    protected void doGet(@Nullable HttpServletRequest request, @Nullable HttpServletResponse response)
            throws ServletException, IOException {
        if (response != null) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @Override
    protected void doPost(@Nullable HttpServletRequest request, @Nullable HttpServletResponse response)
            throws ServletException, IOException {
        super.doGet(request, response);
    }

    @Override
    protected String getRedirectionDestination(HttpServletRequest request) {
        if (!hasValidCsrfToken(request)) {
            logger.debug("Request was not sent by the form of the binding.");
            return getErrorRedirectionUrl(PairAccountServlet.INVALID_FORM_PARAMETER_NAME);
        }

        String clientId = request.getParameter(CLIENT_ID_PARAMETER_NAME);
        String clientSecret = request.getParameter(CLIENT_SECRET_PARAMETER_NAME);
        String redirectUri = request.getParameter(RETURN_URL_PARAMETER_NAME);

        if (clientId == null || clientId.isEmpty()) {
            logger.debug("Request is missing client ID.");
            return getErrorRedirectionUrl(PairAccountServlet.MISSING_CLIENT_ID_PARAMETER_NAME);
        }
        clientId = clientId.strip();

        if (clientSecret == null || clientSecret.isEmpty()) {
            logger.debug("Request is missing client secret.");
            return getErrorRedirectionUrl(PairAccountServlet.MISSING_CLIENT_SECRET_PARAMETER_NAME);
        }
        clientSecret = clientSecret.strip();

        String bridgeUid = request.getParameter(BRIDGE_UID_PARAMETER_NAME);
        if (ServletUtil.getAccountBridgeUids(thingRegistry).stream()
                .noneMatch(uid -> uid.getAsString().equals(bridgeUid))) {
            logger.debug("Request does not refer to an existing Onecta account bridge.");
            return getErrorRedirectionUrl(PairAccountServlet.UNKNOWN_BRIDGE_PARAMETER_NAME);
        }

        if (redirectUri == null || redirectUri.isBlank()) {
            return getErrorRedirectionUrl(PairAccountServlet.MISSING_REQUEST_URL_PARAMETER_NAME);
        }

        try {
            return authorizationHandler.beginAuthorization(clientId, clientSecret, bridgeUid, redirectUri.strip());
        } catch (OAuthException e) {
            logger.warn("Failed to create authorization URL.", e);
            return getErrorRedirectionUrl(PairAccountServlet.FAILED_TO_DERIVE_REDIRECT_URL_PARAMETER_NAME);
        }
    }

    private boolean hasValidCsrfToken(HttpServletRequest request) {
        String token = request.getParameter(ServletUtil.CSRF_TOKEN_NAME);
        Cookie[] cookies = request.getCookies();
        return token != null && !token.isBlank() && cookies != null && Arrays.stream(cookies).anyMatch(
                cookie -> ServletUtil.CSRF_TOKEN_NAME.equals(cookie.getName()) && token.equals(cookie.getValue()));
    }

    private String getErrorRedirectionUrl(String errorCode) {
        return "/onecta/pair?" + errorCode + "=true";
    }
}
