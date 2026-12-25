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
package org.openhab.binding.onecta.internal.handler;

import static org.junit.jupiter.api.Assertions.*;
import static org.openhab.binding.onecta.internal.constants.OnectaBridgeConstants.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.library.types.DateTimeType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Compares the channels updated by the handlers with the thing descriptions.
 *
 * @author Christian Schreiner - Initial contribution
 */
@NonNullByDefault
public class ThingDescriptionTest extends AbstractHandlerTest {

    private static final Path DESCRIPTIONS = Path.of("src/main/resources/OH-INF/thing");

    private static Stream<Arguments> handlers() {
        BiFunction<Thing, TimeZoneProvider, AbstractOnectaHandler> climateControl = OnectaDeviceHandler::new;
        BiFunction<Thing, TimeZoneProvider, AbstractOnectaHandler> gateway = OnectaGatewayHandler::new;
        BiFunction<Thing, TimeZoneProvider, AbstractOnectaHandler> waterTank = OnectaWaterTankHandler::new;
        return Stream.of(
                Arguments.of("onecta-climatecontrol.xml", THING_TYPE_CLIMATECONTROL, climateControl,
                        UNIT_VERTICAL_SWING),
                Arguments.of("onecta-gateway.xml", THING_TYPE_GATEWAY, gateway, UNIT_VERTICAL_SWING),
                Arguments.of("onecta-watertank.xml", THING_TYPE_WATERTANK, waterTank, UNIT_HEAT_PUMP));
    }

    @ParameterizedTest
    @MethodSource("handlers")
    public void handlerUpdatesExactlyTheDescribedChannels(String file, ThingTypeUID thingTypeUID,
            BiFunction<Thing, TimeZoneProvider, AbstractOnectaHandler> constructor, String unitId) throws Exception {
        JsonObject unit = readUnit(unitId);
        // the heat pump of the example does not report the consumption of its tank
        JsonElement consumption = managementPoint(readUnit(UNIT_VERTICAL_SWING), "climateControl")
                .get("consumptionData");
        unit.getAsJsonArray("managementPoints")
                .forEach(managementPoint -> managementPoint.getAsJsonObject().add("consumptionData", consumption));
        unitReports(unit);
        AbstractOnectaHandler handler = createHandler(thingTypeUID, constructor, unitId);

        handler.initialize();

        Map<String, String> itemTypes = readItemTypes(DESCRIPTIONS.resolve(file));
        Map<String, State> states = updatedStates();
        assertEquals(new TreeSet<>(itemTypes.keySet()), new TreeSet<>(states.keySet()));
        states.forEach((channelId, state) -> {
            if (state != UnDefType.UNDEF) {
                assertEquals(stateTypeOf(Objects.requireNonNull(itemTypes.get(channelId))), state.getClass(),
                        channelId);
            }
        });
    }

    @Test
    public void definitionsAreUnique() throws Exception {
        Map<String, Integer> definitions = new HashMap<>();
        try (Stream<Path> files = Files.list(DESCRIPTIONS)) {
            for (Path file : files.toList()) {
                for (String type : new String[] { "channel-type", "channel-group-type" }) {
                    for (Element element : elements(read(file), type)) {
                        definitions.merge(type + " " + element.getAttribute("id"), 1, Integer::sum);
                    }
                }
            }
        }

        definitions.values().removeIf(count -> count == 1);
        assertEquals(Map.of(), definitions);
    }

    private static Class<?> stateTypeOf(String itemType) {
        return switch (itemType) {
            case "Switch" -> OnOffType.class;
            case "String" -> StringType.class;
            case "DateTime" -> DateTimeType.class;
            default -> {
                assertTrue(itemType.startsWith("Number:"), itemType);
                yield QuantityType.class;
            }
        };
    }

    /**
     * @return the item types by the IDs of the channels
     */
    private static Map<String, String> readItemTypes(Path file) throws Exception {
        Element root = read(file);
        Map<String, String> itemTypes = new HashMap<>();
        for (Path fileWithTypes : new Path[] { file, DESCRIPTIONS.resolve("channel-types.xml") }) {
            for (Element channelType : elements(read(fileWithTypes), "channel-type")) {
                itemTypes.put(channelType.getAttribute("id"),
                        elements(channelType, "item-type")[0].getTextContent().strip());
            }
        }
        Map<String, Element> groupTypes = new HashMap<>();
        for (Element groupType : elements(root, "channel-group-type")) {
            groupTypes.put(groupType.getAttribute("id"), groupType);
        }
        Map<String, String> result = new TreeMap<>();
        for (Element group : elements(root, "channel-group")) {
            Element groupType = Objects.requireNonNull(groupTypes.get(group.getAttribute("typeId")));
            for (Element channel : elements(groupType, "channel")) {
                result.put(group.getAttribute("id") + "#" + channel.getAttribute("id"),
                        Objects.requireNonNull(itemTypes.get(channel.getAttribute("typeId"))));
            }
        }
        return result;
    }

    private static Element read(Path file) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile()).getDocumentElement();
    }

    private static Element[] elements(Element parent, String name) {
        NodeList nodes = parent.getElementsByTagName(name);
        Element[] elements = new Element[nodes.getLength()];
        for (int i = 0; i < elements.length; i++) {
            elements[i] = (Element) nodes.item(i);
        }
        return elements;
    }
}
