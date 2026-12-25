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
package org.openhab.binding.onecta.internal.type;

import java.time.ZonedDateTime;

import javax.measure.Quantity;
import javax.measure.Unit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.onecta.internal.api.Enums;
import org.openhab.core.library.types.DateTimeType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.library.unit.SIUnits;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;

/**
 *
 * This class is responsible for transforming to a State type
 *
 * @author Alexander Drent - Initial contribution
 *
 */
@NonNullByDefault
public class TypeHandler {

    public static State stringType(@Nullable String value) {
        if (value == null) {
            return UnDefType.UNDEF;
        }
        return new StringType(value);
    }

    public static State stringType(@Nullable Enum<?> value) {
        return value == null ? UnDefType.UNDEF : new StringType(value.name());
    }

    public static <Q extends Quantity<Q>> State quantityType(@Nullable Number value, Unit<Q> unit) {
        return value == null ? UnDefType.UNDEF : new QuantityType<>(value, unit);
    }

    /**
     * @param value a temperature in °C, which is the only unit used by Onecta
     */
    public static State temperature(@Nullable Number value) {
        return quantityType(value, SIUnits.CELSIUS);
    }

    public static State dateTimeType(@Nullable ZonedDateTime value) {
        if (value == null) {
            return UnDefType.UNDEF;
        }
        return new DateTimeType(value);
    }

    /**
     * @param value the value used by the Onecta API
     */
    public static State onOffType(@Nullable String value) {
        Enums.OnOff onOff = Enums.OnOff.fromValue(value);
        return onOff == null ? UnDefType.UNDEF : OnOffType.from(onOff == Enums.OnOff.ON);
    }

    public static State onOffType(@Nullable Boolean value) {
        if (value == null) {
            return UnDefType.UNDEF;
        }
        return OnOffType.from(value);
    }
}
