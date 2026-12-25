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

import static org.openhab.binding.onecta.internal.api.OnectaProperties.*;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.HttpResponseException;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.client.StringRequestContent;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpMethod;
import org.eclipse.jetty.http.HttpStatus;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandOnOf;
import org.openhab.binding.onecta.internal.api.dto.commands.CommandTrueFalse;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationDataException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthException;
import org.openhab.binding.onecta.internal.oauth2.auth.OAuthTokenRefresher;
import org.openhab.binding.onecta.internal.oauth2.auth.TransientOAuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import jakarta.ws.rs.core.MediaType;

/**
 * Client for the Onecta API. Each instance belongs to one account and holds the unit data received last.
 *
 * @author Alexander Drent - Initial contribution
 * @author Christian Schreiner - One client per account
 */
@NonNullByDefault
public class OnectaConnectionClient {

    private static final Logger logger = LoggerFactory.getLogger(OnectaConnectionClient.class);
    private static final String HTTPHEADER_X_API_KEY = "x-api-key";
    private static final String HTTPHEADER_BEARER = "Bearer %s";
    private static final String USER_AGENT_VALUE = "Daikin/1.6.1.4681 CFNetwork/1209 Darwin/20.2.0";
    private static final String HTTPHEADER_X_API_KEY_VALUE = "xw6gvOtBHq5b1pyceadRp6rujSNSZdjx2AqT03iC";
    private static final long REQUEST_TIMEOUT = 60; // seconds
    private static final int MAX_ERROR_BODY_LENGTH = 200;
    private static final Gson GSON = new Gson();

    private volatile Units units = new Units(List.of());
    private final HttpClient httpClient;
    private final OAuthTokenRefresher tokenRefresher;
    private final String serviceHandle;

    /**
     * Creates a new {@link OnectaConnectionClient}.
     *
     * @param httpClient HTTP client used for the requests.
     * @param tokenRefresher Provides the access token.
     * @param serviceHandle OAuth service handle of the account this client is connected to.
     */
    public OnectaConnectionClient(HttpClient httpClient, OAuthTokenRefresher tokenRefresher, String serviceHandle) {
        this.httpClient = httpClient;
        this.tokenRefresher = tokenRefresher;
        this.serviceHandle = serviceHandle;
    }

    public Units getUnits() {
        return units;
    }

    /**
     * Removes the stored tokens. The account has to be paired again afterwards.
     */
    public void removeTokens() {
        tokenRefresher.removeTokensFromStorage(serviceHandle);
    }

    public void refreshUnitsData() throws DaikinCommunicationException {
        String responseBody = send(HttpMethod.GET, getBaseUrl(""), null);
        try {
            Unit[] receivedUnits = GSON.fromJson(responseBody, Unit[].class);
            if (receivedUnits == null) {
                throw new DaikinCommunicationDataException("Empty response from Onecta received");
            }
            units = new Units(List.of(receivedUnits));
        } catch (JsonSyntaxException e) {
            throw new DaikinCommunicationDataException("Invalid JSON response from Onecta received", e);
        }
    }

    private void sendCommand(String url, Object command) throws DaikinCommunicationException {
        send(HttpMethod.PATCH, url, GSON.toJson(command));
    }

    /**
     * Sends a request and returns the body of the response. If the access token is rejected, it is refreshed and the
     * request is repeated once. No other failure leads to a repetition.
     */
    private String send(HttpMethod method, String url, @Nullable String body) throws DaikinCommunicationException {
        Response response = sendOnce(method, url, body);
        if (response.status() == HttpStatus.UNAUTHORIZED_401) {
            logger.debug("The access token was rejected, refreshing it.");
            refreshToken();
            response = sendOnce(method, url, body);
            if (response.status() == HttpStatus.UNAUTHORIZED_401) {
                throw new DaikinCommunicationForbiddenException("Onecta rejected the refreshed access token");
            }
        }
        if (!HttpStatus.isSuccess(response.status())) {
            throw new DaikinCommunicationException("Onecta responded with HTTP status %d: %s"
                    .formatted(response.status(), abbreviate(response.body())));
        }
        return response.body();
    }

    private Response sendOnce(HttpMethod method, String url, @Nullable String body)
            throws DaikinCommunicationException {
        String token = getToken();
        Request request = httpClient.newRequest(url).method(method)
                .headers(headers -> headers.put(HttpHeader.AUTHORIZATION, String.format(HTTPHEADER_BEARER, token))
                        .put(HttpHeader.USER_AGENT, USER_AGENT_VALUE)
                        .put(HTTPHEADER_X_API_KEY, HTTPHEADER_X_API_KEY_VALUE))
                .timeout(REQUEST_TIMEOUT, TimeUnit.SECONDS);
        if (body != null) {
            request.body(new StringRequestContent(MediaType.APPLICATION_JSON, body));
        }
        logger.trace("{} {} {}", method, url, body);
        try {
            ContentResponse response = request.send();
            logger.trace("Response {}: {}", response.getStatus(), response.getContentAsString());
            return new Response(response.getStatus(), response.getContentAsString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DaikinCommunicationException("The request to Onecta was interrupted", e);
        } catch (TimeoutException e) {
            throw new DaikinCommunicationException("The request to Onecta timed out", e);
        } catch (ExecutionException e) {
            // Jetty reports a 401 response without a WWW-Authenticate header as failure
            if (e.getCause() instanceof HttpResponseException responseException
                    && responseException.getResponse().getStatus() == HttpStatus.UNAUTHORIZED_401) {
                return new Response(HttpStatus.UNAUTHORIZED_401, "");
            }
            throw new DaikinCommunicationException("The request to Onecta failed: " + e.getMessage(), e);
        }
    }

    private String getToken() throws DaikinCommunicationException {
        try {
            return tokenRefresher.getAccessTokenFromStorage(serviceHandle)
                    .orElseThrow(() -> new DaikinCommunicationForbiddenException("The account is not paired"));
        } catch (OAuthException e) {
            throw toCommunicationException(e);
        }
    }

    private void refreshToken() throws DaikinCommunicationException {
        try {
            tokenRefresher.refreshToken(serviceHandle);
        } catch (OAuthException e) {
            throw toCommunicationException(e);
        }
    }

    private static DaikinCommunicationException toCommunicationException(OAuthException e) {
        String message = Objects.requireNonNullElse(e.getMessage(), "Failed to obtain an access token");
        return e instanceof TransientOAuthException ? new DaikinCommunicationException(message, e)
                : new DaikinCommunicationForbiddenException(message, e);
    }

    private static String abbreviate(String text) {
        return text.length() <= MAX_ERROR_BODY_LENGTH ? text : text.substring(0, MAX_ERROR_BODY_LENGTH) + "...";
    }

    public Unit getUnit(String unitId) {
        return units.findById(unitId);
    }

    public void setPowerOnOff(String unitId, String embeddedId, Enums.OnOff value) throws DaikinCommunicationException {
        logger.debug("setPowerOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        sendCommand(getUrlOnOff(unitId, embeddedId), commandOnOf);
    }

    public void setPowerfulModeOnOff(String unitId, String embeddedId, Enums.OnOff value)
            throws DaikinCommunicationException {
        logger.debug("setPowerfulModeOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        sendCommand(getUrlPowerfulModeOnOff(unitId, embeddedId), commandOnOf);
    }

    public void setEconoMode(String unitId, String embeddedId, Enums.OnOff value) throws DaikinCommunicationException {
        logger.debug("setEconoMode: {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        sendCommand(getEconoMode(unitId, embeddedId), commandOnOf);
    }

    public void setCurrentOperationMode(String unitId, String embeddedId, Enums.OperationMode operationMode)
            throws DaikinCommunicationException {
        logger.debug("setCurrentOperationMode : {}, {}, {}", unitId, embeddedId, operationMode.getValue());
        sendCommand(getOperationModeUrl(unitId, embeddedId), getOperationModeCommand(operationMode));
    }

    public void setCurrentTemperatureRoomSet(String unitId, String embeddedId, Enums.OperationMode currentMode,
            float value) throws DaikinCommunicationException {
        logger.debug("setCurrentTemperatureRoomSet : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        sendCommand(getTemperatureControlUrl(unitId, embeddedId), getTemperatureRoomControlCommand(value, currentMode));
    }

    public void setCurrentTemperatureHotWaterSet(String unitId, String embeddedId, Enums.OperationMode currentMode,
            float value) throws DaikinCommunicationException {
        logger.debug("setCurrentTemperatureHotWaterSet : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        sendCommand(getTemperatureControlUrl(unitId, embeddedId),
                getTemperatureHotWaterControlCommand(value, currentMode));
    }

    public void setFanSpeed(String unitId, String embeddedId, Enums.OperationMode currentMode, Enums.FanSpeed fanspeed)
            throws DaikinCommunicationException {
        logger.debug("setFanSpeed : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        sendCommand(getTFanControlUrl(unitId, embeddedId), getTFanSpeedCurrentCommand(currentMode, fanspeed));
        if (fanspeed.getValueMode().equals(Enums.FanSpeedMode.FIXED.getValue())) {
            sendCommand(getTFanControlUrl(unitId, embeddedId), getTFanSpeedFixedCommand(currentMode, fanspeed));
        }
    }

    public void setCurrentFanDirection(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovement fanMovement) throws DaikinCommunicationException {
        logger.debug("setCurrentFanDirection : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        switch (fanMovement) {
            case STOPPED:
                sendCommand(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.STOPPED));
                sendCommand(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.STOPPED));
                break;
            case VERTICAL:
                sendCommand(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.STOPPED));
                sendCommand(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.SWING));
                break;
            case HORIZONTAL:
                sendCommand(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.SWING));
                sendCommand(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.STOPPED));
                break;
            case VERTICAL_AND_HORIZONTAL:
                sendCommand(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.SWING));
                sendCommand(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.SWING));
                break;
            default:
                break;
        }
    }

    public void setCurrentFanDirectionHor(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovementHor fanMovement) throws DaikinCommunicationException {
        logger.debug("setCurrentFanDirectionHor : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        sendCommand(url, getTFanDirectionHorCommand(currentMode, fanMovement));
    }

    public void setCurrentFanDirectionVer(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovementVer fanMovement) throws DaikinCommunicationException {
        logger.debug("setCurrentFanDirectionVer : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        sendCommand(url, getTFanDirectionVerCommand(currentMode, fanMovement));
    }

    public void setStreamerMode(String unitId, String embeddedId, Enums.OnOff value)
            throws DaikinCommunicationException {
        logger.debug("setStreamerMode: {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        sendCommand(getStreamerMode(unitId, embeddedId), commandOnOf);
    }

    public void setHolidayMode(String unitId, String embeddedId, Enums.OnOff value)
            throws DaikinCommunicationException {
        logger.debug("setHolidayMode: {}, {}, {}", unitId, embeddedId, value);
        CommandTrueFalse commandTrueFalse = new CommandTrueFalse(value);
        sendCommand(getHolidayMode(unitId, embeddedId), commandTrueFalse);
    }

    public void setSetpointLeavingWaterOffset(String unitId, String embeddedId, Enums.OperationMode operationMode,
            Float value) throws DaikinCommunicationException {
        logger.debug("setRefreshToken: {}, {}, {}. {}", unitId, embeddedId, operationMode, value);
        sendCommand(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterOffsetCommand(value, operationMode));
    }

    public void setSetpointLeavingWaterTemperature(String unitId, String embeddedId, Enums.OperationMode operationMode,
            Float value) throws DaikinCommunicationException {
        logger.debug("setRefreshToken: {}, {}, {}, {}", unitId, embeddedId, operationMode, value);
        sendCommand(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterTemperatureCommand(value, operationMode));
    }

    private record Response(int status, String body) {
    }
}
