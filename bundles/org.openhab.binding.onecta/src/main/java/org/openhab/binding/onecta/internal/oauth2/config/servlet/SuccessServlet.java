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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletName;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletPattern;

import jakarta.servlet.Servlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet showing the success page.
 *
 * @author Björn Lange - Initial Contribution
 */
@Component(service = Servlet.class, immediate = true)
@HttpWhiteboardServletName(ServletUtil.ROOT_PATH + "/success")
@HttpWhiteboardServletPattern(ServletUtil.ROOT_PATH + "/success")
@NonNullByDefault
public class SuccessServlet extends AbstractShowPageServlet {
    private static final long serialVersionUID = 7013060161686096950L;

    /**
     * Creates a new {@link SuccessServlet}.
     *
     * @param resourceLoader Loader for resources.
     */
    @Activate
    public SuccessServlet(@Reference ResourceLoader resourceLoader) {
        super(resourceLoader);
    }

    @Override
    protected String handleGetRequest(HttpServletRequest request, HttpServletResponse response)
            throws OnectaHttpException, IOException {
        return getResourceLoader().loadResourceAsString("success.html");
    }
}
