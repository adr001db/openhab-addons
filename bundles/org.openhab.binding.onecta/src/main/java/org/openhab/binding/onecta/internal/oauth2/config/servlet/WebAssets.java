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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardResource;

/**
 * Publishes the static files used by the pages of the servlets.
 *
 * @author Christian Schreiner - Initial contribution
 */
@Component(service = WebAssets.class, immediate = true)
@HttpWhiteboardResource(pattern = ServletUtil.ROOT_PATH + "/assets/*", prefix = ResourceLoader.BASE_PATH + "/assets")
@NonNullByDefault
public class WebAssets {
}
