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
package org.openhab.binding.onecta.internal.api;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;

/**
 * Remembers the changes that Onecta accepted recently. It takes some time until Onecta reports them, so a poll shortly
 * after a command still contains the former values.
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - Applies the changes to the polled data
 */
@NonNullByDefault
class AcceptedChanges {

    private record Change(String unitId, long settledAt, Consumer<Unit> change) {
    }

    private final List<Change> changes = new ArrayList<>();

    /**
     * @param nanoTime the time at which the change was accepted
     * @param settlingTime the time Onecta needs until it reports the change
     */
    synchronized void add(String unitId, long nanoTime, Duration settlingTime, Consumer<Unit> change) {
        changes.add(new Change(unitId, nanoTime + settlingTime.toNanos(), change));
    }

    /**
     * Applies the changes that may be missing in the polled data, in the order in which they were accepted.
     *
     * @param polledAt the time at which the data was requested
     */
    synchronized void applyTo(Units units, long polledAt) {
        changes.removeIf(change -> change.settledAt() - polledAt <= 0);
        for (Change change : changes) {
            @Nullable
            Unit unit = units.findById(change.unitId());
            if (unit != null) {
                change.change().accept(unit);
            }
        }
    }
}
