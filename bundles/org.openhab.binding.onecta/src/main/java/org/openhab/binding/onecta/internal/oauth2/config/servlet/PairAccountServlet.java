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
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletName;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletPattern;

import jakarta.servlet.Servlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet showing the pair account page.
 *
 * @author Björn Lange - Initial Contribution
 */
@Component(service = Servlet.class, immediate = true)
@HttpWhiteboardServletName(ServletUtil.ROOT_PATH + "/pair")
@HttpWhiteboardServletPattern(ServletUtil.ROOT_PATH + "/pair")
@NonNullByDefault
public final class PairAccountServlet extends AbstractShowPageServlet {
    private static final long serialVersionUID = 6565378471951635420L;

    public static final String MISSING_CLIENT_ID_PARAMETER_NAME = "missingClientId";
    public static final String MISSING_CLIENT_SECRET_PARAMETER_NAME = "missingClientSecret";
    public static final String UNKNOWN_BRIDGE_PARAMETER_NAME = "unknownBridge";
    public static final String FAILED_TO_DERIVE_REDIRECT_URL_PARAMETER_NAME = "failedToDeriveRedirectUrl";
    public static final String INVALID_FORM_PARAMETER_NAME = "invalidForm";
    public static final String MISSING_REQUEST_URL_PARAMETER_NAME = "missingRequestUrl";

    private static final String PAIR_ACCOUNT_SKELETON = "pairing.html";

    private static final String BRIDGE_OPTIONS_PLACEHOLDER = "<!-- BRIDGE OPTIONS -->";
    private static final String NO_BRIDGE_PLACEHOLDER = "<!-- NO BRIDGE -->";
    private static final String ERROR_MESSAGE_PLACEHOLDER = "<!-- ERROR MESSAGE -->";

    private static final String CSRF_TOKEN_PLACEHOLDER = "<!-- CSRF TOKEN -->";
    private static final String REDIRECT_URI_PLACEHOLDER = "<!-- redirect_uri -->";

    private final ThingRegistry thingRegistry;

    /**
     * Creates a new {@link PairAccountServlet}.
     *
     * @param resourceLoader Loader for resources.
     * @param thingRegistry openHAB thing registry.
     */
    @Activate
    public PairAccountServlet(@Reference ResourceLoader resourceLoader, @Reference ThingRegistry thingRegistry) {
        super(resourceLoader);
        this.thingRegistry = thingRegistry;
    }

    @Override
    protected String handleGetRequest(HttpServletRequest request, HttpServletResponse response)
            throws OnectaHttpException, IOException {
        String skeleton = getResourceLoader().loadResourceAsString(PAIR_ACCOUNT_SKELETON);
        skeleton = renderBridges(skeleton);
        skeleton = renderErrorMessage(request, skeleton);
        skeleton = renderRedirectUri(request, skeleton);
        skeleton = renderCsrfToken(request, response, skeleton);
        return skeleton;
    }

    private String renderBridges(String skeleton) {
        List<ThingUID> bridgeUids = ServletUtil.getAccountBridgeUids(thingRegistry);
        String options = bridgeUids.stream().map(uid -> "<option value=\"" + uid + "\">" + uid + "</option>")
                .collect(Collectors.joining("\n"));
        String noBridgeMessage = bridgeUids.isEmpty()
                ? "<div class=\"alert\" role=\"alert\">There is no Onecta Account thing yet. Please create one in openHAB before pairing.</div>"
                : "";
        return skeleton.replace(BRIDGE_OPTIONS_PLACEHOLDER, options).replace(NO_BRIDGE_PLACEHOLDER, noBridgeMessage);
    }

    private String renderRedirectUri(HttpServletRequest request, String skeleton) {
        return skeleton.replace(REDIRECT_URI_PLACEHOLDER,
                ServletUtil.escapeHtml(deriveRedirectUri(request.getRequestURL().toString())));
    }

    private String deriveRedirectUri(String requestUrl) {
        int end = requestUrl.lastIndexOf('/');
        return requestUrl.substring(0, end + 1) + "result";
    }

    /**
     * Other websites can neither read the token nor set the cookie, therefore they cannot send the form.
     */
    private String renderCsrfToken(HttpServletRequest request, HttpServletResponse response, String skeleton) {
        String token = UUID.randomUUID().toString();
        Cookie cookie = new Cookie(ServletUtil.CSRF_TOKEN_NAME, token);
        cookie.setPath(ServletUtil.ROOT_PATH);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setAttribute("SameSite", "Strict");
        response.addCookie(cookie);
        response.setHeader("Cache-Control", "no-store");
        return skeleton.replace(CSRF_TOKEN_PLACEHOLDER, token);
    }

    private String renderErrorMessage(HttpServletRequest request, String skeleton) {
        String message = getErrorMessage(request);
        return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                message == null ? "" : "<div class=\"alert\" role=\"alert\">" + message + "</div>");
    }

    private @Nullable String getErrorMessage(HttpServletRequest request) {
        if (ServletUtil.isParameterEnabled(request, MISSING_CLIENT_ID_PARAMETER_NAME)) {
            return "Missing client ID.";
        } else if (ServletUtil.isParameterEnabled(request, MISSING_CLIENT_SECRET_PARAMETER_NAME)) {
            return "Missing client secret.";
        } else if (ServletUtil.isParameterEnabled(request, UNKNOWN_BRIDGE_PARAMETER_NAME)) {
            return "Please select an existing Onecta Account thing.";
        } else if (ServletUtil.isParameterEnabled(request, FAILED_TO_DERIVE_REDIRECT_URL_PARAMETER_NAME)) {
            return "Failed to derive redirect URL.";
        } else if (ServletUtil.isParameterEnabled(request, INVALID_FORM_PARAMETER_NAME)) {
            return "The form is outdated or cookies are disabled. Please try again.";
        } else if (ServletUtil.isParameterEnabled(request, MISSING_REQUEST_URL_PARAMETER_NAME)) {
            return "Missing redirect URI. Please try again.";
        }
        return null;
    }
}
