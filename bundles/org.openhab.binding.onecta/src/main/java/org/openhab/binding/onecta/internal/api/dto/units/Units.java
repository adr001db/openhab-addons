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
package org.openhab.binding.onecta.internal.api.dto.units;

import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of all units of an Onecta account.
 *
 * @author Alexander Drent - Initial contribution
 */
public class Units {
    private final List<Unit> units;

    public Units(List<Unit> units) {
        this.units = units.stream().filter(Objects::nonNull).toList();
    }

    public List<Unit> getAll() {
        return this.units;
    }

    public Unit findById(String key) {
        return units.stream().filter(unit -> key.equals(unit.getId())).findFirst().orElse(null);
    }
}
