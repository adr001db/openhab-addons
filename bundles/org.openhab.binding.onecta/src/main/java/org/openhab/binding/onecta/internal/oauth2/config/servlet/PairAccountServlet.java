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
import java.util.Objects;
import java.util.stream.Collectors;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet showing the pair account page.
 *
 * @author Björn Lange - Initial Contribution
 */
@NonNullByDefault
public final class PairAccountServlet extends AbstractShowPageServlet {
    private static final long serialVersionUID = 6565378471951635420L;

    public static final String CLIENT_ID_PARAMETER_NAME = "clientId";
    public static final String CLIENT_SECRET_PARAMETER_NAME = "clientSecret";

    public static final String MISSING_CLIENT_ID_PARAMETER_NAME = "missingClientId";
    public static final String MISSING_CLIENT_SECRET_PARAMETER_NAME = "missingClientSecret";
    public static final String UNKNOWN_BRIDGE_PARAMETER_NAME = "unknownBridge";
    public static final String FAILED_TO_DERIVE_REDIRECT_URL_PARAMETER_NAME = "failedToDeriveRedirectUrl";
    public static final String ONGOING_AUTHORIZATION_IN_STEP1_EXPIRES_IN_MINUTES_PARAMETER_NAME = "ongoingAuthorizationInStep1ExpiresInMinutes";
    public static final String ONGOING_AUTHORIZATION_UNKNOWN_EXPIRY_TIME = "unknown";
    public static final String NO_ONGOING_AUTHORIZATION_IN_STEP2_PARAMETER_NAME = "noOngoingAuthorizationInStep2";
    public static final String MISSING_REQUEST_URL_PARAMETER_NAME = "missingRequestUrl";

    private static final String PAIR_ACCOUNT_SKELETON = "pairing.html";

    private static final String CLIENT_ID_PLACEHOLDER = "<!-- CLIENT ID -->";
    private static final String CLIENT_SECRET_PLACEHOLDER = "<!-- CLIENT SECRET -->";
    private static final String BRIDGE_OPTIONS_PLACEHOLDER = "<!-- BRIDGE OPTIONS -->";
    private static final String NO_BRIDGE_PLACEHOLDER = "<!-- NO BRIDGE -->";
    private static final String ERROR_MESSAGE_PLACEHOLDER = "<!-- ERROR MESSAGE -->";

    private static final String REDIRECT_URI_PLACEHOLDER = "<!-- redirect_uri -->";

    private final ThingRegistry thingRegistry;

    /**
     * Creates a new {@link PairAccountServlet}.
     *
     * @param resourceLoader Loader for resources.
     * @param thingRegistry openHAB thing registry.
     */
    public PairAccountServlet(ResourceLoader resourceLoader, ThingRegistry thingRegistry) {
        super(resourceLoader);
        this.thingRegistry = thingRegistry;
    }

    @Override
    protected String handleGetRequest(HttpServletRequest request, HttpServletResponse response)
            throws OnectaHttpException, IOException {
        String skeleton = getResourceLoader().loadResourceAsString(PAIR_ACCOUNT_SKELETON);
        skeleton = renderClientIdAndClientSecret(request, skeleton);
        skeleton = renderBridges(skeleton);
        skeleton = renderErrorMessage(request, skeleton);
        skeleton = renderRedirectUri(request, skeleton);
        return skeleton;
    }

    private String renderBridges(String skeleton) {
        List<ThingUID> bridgeUids = ServletUtil.getAccountBridgeUids(thingRegistry);
        String options = bridgeUids.stream().map(uid -> "<option value=\"" + uid + "\">" + uid + "</option>")
                .collect(Collectors.joining("\n"));
        String noBridgeMessage = bridgeUids.isEmpty()
                ? "<div class=\"alert alert-danger\" role=\"alert\">There is no Onecta Account thing yet. Please create one in openHAB before pairing.</div>"
                : "";
        return skeleton.replace(BRIDGE_OPTIONS_PLACEHOLDER, options).replace(NO_BRIDGE_PLACEHOLDER, noBridgeMessage);
    }

    private String renderRedirectUri(HttpServletRequest request, String skeleton) {
        return skeleton.replace(REDIRECT_URI_PLACEHOLDER, deriveRedirectUri(request.getRequestURL().toString()));
    }

    private String deriveRedirectUri(String requestUrl) {
        return requestUrl.replace("pair", "result");
    }

    private String renderClientIdAndClientSecret(HttpServletRequest request, String skeleton) {
        String prefilledClientId = Objects.requireNonNullElse(request.getParameter(CLIENT_ID_PARAMETER_NAME), "");
        String prefilledClientSecret = Objects.requireNonNullElse(request.getParameter(CLIENT_SECRET_PARAMETER_NAME),
                "");
        return skeleton.replace(CLIENT_ID_PLACEHOLDER, prefilledClientId).replace(CLIENT_SECRET_PLACEHOLDER,
                prefilledClientSecret);
    }

    private String renderErrorMessage(HttpServletRequest request, String skeleton) {
        if (ServletUtil.isParameterEnabled(request, MISSING_CLIENT_ID_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                    "<div class=\"alert alert-danger\" role=\"alert\">Missing client ID.</div>");
        } else if (ServletUtil.isParameterEnabled(request, MISSING_CLIENT_SECRET_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,

                    "<div class=\"alert alert-danger\" role=\"alert\">Missing client secret.</div>");
        } else if (ServletUtil.isParameterEnabled(request, UNKNOWN_BRIDGE_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                    "<div class=\"alert alert-danger\" role=\"alert\">Please select an existing Onecta Account thing.</div>");
        } else if (ServletUtil.isParameterEnabled(request, FAILED_TO_DERIVE_REDIRECT_URL_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                    "<div class=\"alert alert-danger\" role=\"alert\">Failed to derive redirect URL.</div>");
        } else if (ServletUtil.isParameterPresent(request,
                ONGOING_AUTHORIZATION_IN_STEP1_EXPIRES_IN_MINUTES_PARAMETER_NAME)) {
            String minutesUntilExpiry = request
                    .getParameter(ONGOING_AUTHORIZATION_IN_STEP1_EXPIRES_IN_MINUTES_PARAMETER_NAME);
            if (ONGOING_AUTHORIZATION_UNKNOWN_EXPIRY_TIME.equals(minutesUntilExpiry)) {
                return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                        "<div class=\"alert alert-danger\" role=\"alert\">There is an authorization ongoing at the moment. Please complete that authorization prior to starting a new one or try again later.</div>");
            } else {
                return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                        "<div class=\"alert alert-danger\" role=\"alert\">There is an authorization ongoing at the moment. Please complete that authorization prior to starting a new one or try again in "
                                + minutesUntilExpiry + " minutes.</div>");
            }
        } else if (ServletUtil.isParameterEnabled(request, NO_ONGOING_AUTHORIZATION_IN_STEP2_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                    "<div class=\"alert alert-danger\" role=\"alert\">Failed to start auhtorization process. Are you trying to perform multiple authorizations at the same time?</div>");
        } else if (ServletUtil.isParameterEnabled(request, MISSING_REQUEST_URL_PARAMETER_NAME)) {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER,
                    "<div class=\"alert alert-danger\" role=\"alert\">Missing request URL. Please try again.</div>");
        } else {
            return skeleton.replace(ERROR_MESSAGE_PLACEHOLDER, "");
        }
    }
}
