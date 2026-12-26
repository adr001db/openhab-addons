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

import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.THING_TYPE_BRIDGE;

import java.util.List;
import java.util.Objects;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Utility class for common servlet tasks.
 *
 * @author Björn Lange - Initial Contribution
 */
@NonNullByDefault
public final class ServletUtil {
    public static final String ROOT_PATH = "/onecta";

    /** Name of the cookie and of the form field, which have to match when the credentials are sent. */
    public static final String CSRF_TOKEN_NAME = "onectaCsrfToken";

    private ServletUtil() {
        throw new UnsupportedOperationException();
    }

    /**
     * Gets the UIDs of all Onecta account bridges.
     */
    public static List<ThingUID> getAccountBridgeUids(ThingRegistry thingRegistry) {
        return thingRegistry.stream().filter(thing -> THING_TYPE_BRIDGE.equals(thing.getThingTypeUID()))
                .map(Thing::getUID).toList();
    }

    /**
     * Gets the value of a request parameter or returns a default if the parameter is not present.
     */
    public static String getParameterValueOrDefault(HttpServletRequest request, String parameterName,
            String defaultValue) {
        String parameterValue = request.getParameter(parameterName);
        if (parameterValue == null) {
            return defaultValue;
        } else {
            return parameterValue;
        }
    }

    /**
     * Escapes a text for the use in HTML content and attributes.
     */
    public static String escapeHtml(String text) {
        return Objects.requireNonNull(StringUtils.escapeXml(text));
    }

    /**
     * Checks whether a request parameter is enabled.
     */
    public static boolean isParameterEnabled(HttpServletRequest request, String parameterName) {
        return "true".equalsIgnoreCase(getParameterValueOrDefault(request, parameterName, "false"));
    }
}
