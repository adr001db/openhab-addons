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
import java.util.Set;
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
    private static final Path UPDATE_INSTRUCTIONS = Path.of("src/main/resources/OH-INF/update/instructions.xml");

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

    /**
     * An updated thing has to look like a new one. The types of the consumption channels were replaced, so an outdated
     * channel would delay each start of the thing.
     */
    @ParameterizedTest
    @MethodSource("handlers")
    public void updateInstructionsMatchTheThingDescription(String file, ThingTypeUID thingTypeUID) throws Exception {
        Element description = read(DESCRIPTIONS.resolve(file));
        Map<String, Element> channels = readChannels(description);
        Element instructions = Stream.of(elements(read(UPDATE_INSTRUCTIONS), "thing-type"))
                .filter(thingType -> thingTypeUID.getAsString().equals(thingType.getAttribute("uid"))).findFirst()
                .orElseThrow();

        String version = Stream.of(elements(description, "property"))
                .filter(property -> "thingTypeVersion".equals(property.getAttribute("name"))).findFirst().orElseThrow()
                .getTextContent();
        Element[] instructionSets = elements(instructions, "instruction-set");
        assertEquals(version, instructionSets[instructionSets.length - 1].getAttribute("targetVersion"));

        for (Element removed : elements(instructions, "remove-channel")) {
            assertFalse(channels.containsKey(channelIdOf(removed)), channelIdOf(removed));
        }
        Set<String> updatedChannels = new TreeSet<>();
        for (String instruction : new String[] { "update-channel", "add-channel" }) {
            for (Element updated : elements(instructions, instruction)) {
                String channelId = channelIdOf(updated);
                Element channel = Objects.requireNonNull(channels.get(channelId), channelId);
                assertEquals(thingTypeUID.getBindingId() + ":" + channel.getAttribute("typeId"),
                        textOf(updated, "type"), channelId);
                assertEquals(textOf(channel, "label"), textOf(updated, "label"), channelId);
                assertEquals(textOf(channel, "description"), textOf(updated, "description"), channelId);
                assertTrue(updatedChannels.add(channelId), channelId);
            }
        }
        assertTrue(updatedChannels.containsAll(
                channels.keySet().stream().filter(channelId -> channelId.startsWith("consumption-data-")).toList()));
    }

    private static String channelIdOf(Element instruction) {
        return instruction.getAttribute("groupIds") + "#" + instruction.getAttribute("id");
    }

    private static String textOf(Element parent, String name) {
        Element[] elements = elements(parent, name);
        return elements.length == 0 ? "" : elements[0].getTextContent().strip();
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
        Map<String, String> result = new TreeMap<>();
        readChannels(root).forEach((channelId, channel) -> result.put(channelId,
                Objects.requireNonNull(itemTypes.get(channel.getAttribute("typeId")))));
        return result;
    }

    /**
     * @return the channels of the groups by their IDs
     */
    private static Map<String, Element> readChannels(Element root) {
        Map<String, Element> groupTypes = new HashMap<>();
        for (Element groupType : elements(root, "channel-group-type")) {
            groupTypes.put(groupType.getAttribute("id"), groupType);
        }
        Map<String, Element> result = new TreeMap<>();
        for (Element group : elements(root, "channel-group")) {
            Element groupType = Objects.requireNonNull(groupTypes.get(group.getAttribute("typeId")));
            for (Element channel : elements(groupType, "channel")) {
                result.put(group.getAttribute("id") + "#" + channel.getAttribute("id"), channel);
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
