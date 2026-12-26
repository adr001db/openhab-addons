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
import java.util.Iterator;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingRegistry;
import org.openhab.core.thing.ThingStatus;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletName;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletPattern;

import jakarta.servlet.Servlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet showing the account overview page.
 *
 * @author Björn Lange - Initial Contribution
 */
@Component(service = Servlet.class, immediate = true)
@HttpWhiteboardServletName(ServletUtil.ROOT_PATH)
@HttpWhiteboardServletPattern({ ServletUtil.ROOT_PATH, ServletUtil.ROOT_PATH + "/" })
@NonNullByDefault
public final class AccountOverviewServlet extends AbstractShowPageServlet {
    private static final long serialVersionUID = -4551210904923220429L;
    private static final String ACCOUNTS_SKELETON = "index.html";

    private static final String BRIDGES_TITLE_PLACEHOLDER = "<!-- BRIDGES TITLE -->";
    private static final String BRIDGES_PLACEHOLDER = "<!-- BRIDGES -->";
    private static final String NO_SSL_WARNING_PLACEHOLDER = "<!-- NO SSL WARNING -->";

    private final ThingRegistry thingRegistry;

    /**
     * Creates a new {@link AccountOverviewServlet}.
     *
     * @param resourceLoader Loader to use for resources.
     * @param thingRegistry openHAB thing registry.
     */
    @Activate
    public AccountOverviewServlet(@Reference ResourceLoader resourceLoader, @Reference ThingRegistry thingRegistry) {
        super(resourceLoader);
        this.thingRegistry = thingRegistry;
    }

    @Override
    protected String handleGetRequest(HttpServletRequest request, HttpServletResponse response)
            throws OnectaHttpException, IOException {
        String skeleton = getResourceLoader().loadResourceAsString(ACCOUNTS_SKELETON);
        skeleton = renderBridges(skeleton);
        skeleton = renderSslWarning(request, skeleton);
        return skeleton;
    }

    private String renderBridges(String skeleton) {
        List<Thing> bridges = thingRegistry.stream().filter(this::isOnectaBridge).collect(Collectors.toList());
        if (bridges.isEmpty()) {
            return renderNoBridges(skeleton);
        } else {
            return renderBridgesIntoSkeleton(skeleton, bridges);
        }
    }

    private String renderNoBridges(String skeleton) {
        return skeleton
                .replace(BRIDGES_TITLE_PLACEHOLDER,
                        "There is no account yet. Create a Thing of the type Onecta Account first.")
                .replace(BRIDGES_PLACEHOLDER, "");
    }

    private String renderBridgesIntoSkeleton(String skeleton, List<Thing> bridges) {
        StringBuilder builder = new StringBuilder();

        int index = 0;
        Iterator<Thing> bridgeIterator = bridges.iterator();
        while (bridgeIterator.hasNext()) {
            builder.append(renderBridge(bridgeIterator.next(), index));
            index++;
        }

        return skeleton.replace(BRIDGES_TITLE_PLACEHOLDER, "Accounts").replace(BRIDGES_PLACEHOLDER, builder.toString());
    }

    private String renderBridge(Thing bridge, int index) {
        StringBuilder builder = new StringBuilder();
        builder.append("                    <li>\n");

        String thingUid = bridge.getUID().getAsString();
        String thingId = bridge.getUID().getId();
        builder.append("                        ");
        builder.append(thingUid.substring(0, thingUid.length() - thingId.length()));
        builder.append(" ");
        builder.append(thingId);

        builder.append("\n");

        builder.append("                        <span class=\"status ");
        final ThingStatus status = bridge.getStatus();
        if (status == ThingStatus.ONLINE) {
            builder.append("online");
        } else {
            builder.append("offline");
        }
        builder.append("\">");
        builder.append(status.toString());
        builder.append("</span>\n");

        builder.append("                    </li>");

        return builder.toString();
    }

    private boolean isOnectaBridge(Thing thing) {
        return OnectaBridgeConstants.THING_TYPE_BRIDGE.equals(thing.getThingTypeUID());
    }

    private String renderSslWarning(HttpServletRequest request, String skeleton) {
        if (!request.isSecure()) {
            return skeleton.replace(NO_SSL_WARNING_PLACEHOLDER, "<div class=\"alert\" role=\"alert\">\n"
                    + "                    Warning: We strongly advise to proceed only with SSL enabled for a secure data exchange.\n"
                    + "                    See <a href=\"https://www.openhab.org/docs/installation/security.html\">Securing access to openHAB</a> for details.\n"
                    + "                </div>");
        } else {
            return skeleton.replace(NO_SSL_WARNING_PLACEHOLDER, "");
        }
    }
}
