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

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;

import com.google.gson.Gson;

/**
 *
 * @author Alexander Drent - Initial contribution
 *
 */
@NonNullByDefault
public class AcceptedChangesTest {

    // close to the overflow, because System.nanoTime() may be so as well
    private static final long START = Long.MAX_VALUE - 1000;
    private static final Duration SETTLING_TIME = Duration.ofNanos(2000);

    private final AcceptedChanges acceptedChanges = new AcceptedChanges();
    private final List<String> applied = new ArrayList<>();

    @Test
    public void changeIsAppliedUntilItIsSettled() {
        accept("1", START, "on");

        assertEquals(List.of("on"), appliedAt(START));
        assertEquals(List.of("on"), appliedAt(START + 1999));
        assertEquals(List.of(), appliedAt(START + 2000));
    }

    @Test
    public void dataRequestedBeforeTheChangeNeverContainsIt() {
        acceptedChanges.add("1", START, Duration.ZERO, unit -> applied.add("on"));

        assertEquals(List.of("on"), appliedAt(START - 1));
        assertEquals(List.of(), appliedAt(START));
    }

    @Test
    public void changesAreAppliedInTheirOrder() {
        accept("1", START, "on");
        accept("1", START + 1500, "off");

        assertEquals(List.of("on", "off"), appliedAt(START + 1500));
        assertEquals(List.of("off"), appliedAt(START + 2500));
    }

    @Test
    public void changesOfMissingUnitsAreIgnored() {
        accept("2", START, "on");

        assertEquals(List.of(), appliedAt(START));
    }

    private void accept(String unitId, long nanoTime, String name) {
        acceptedChanges.add(unitId, nanoTime, SETTLING_TIME, unit -> applied.add(name));
    }

    private List<String> appliedAt(long polledAt) {
        applied.clear();
        acceptedChanges.applyTo(
                new Units(List.of(Objects.requireNonNull(new Gson().fromJson("{\"_id\":\"1\"}", Unit.class)))),
                polledAt);
        return List.copyOf(applied);
    }
}
