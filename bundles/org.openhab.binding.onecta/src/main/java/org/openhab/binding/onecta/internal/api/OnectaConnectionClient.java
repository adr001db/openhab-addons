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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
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
    private static final Long REQUEST_TIMEOUT = 60L; // 60 seconds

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

    private void fetchAccessToken() throws DaikinCommunicationException {
        logger.debug("Refresh token.");
        try {
            tokenRefresher.refreshToken(serviceHandle);
        } catch (OAuthException e) {
            throw new DaikinCommunicationException(e);
        }
    }

    private String getToken() throws DaikinCommunicationException {
        return tokenRefresher.getAccessTokenFromStorage(serviceHandle)
                .orElseThrow(() -> new DaikinCommunicationException("No access token available"));
    }

    private ContentResponse doBearerRequestGet(Boolean refreshed) throws DaikinCommunicationException {
        ContentResponse response = null;
        logger.debug("doBearerRequestGet : Accesstoken refreshed {}", refreshed.toString());
        try {
            String testUrl = getBaseUrl("");
            String bearer = String.format(HTTPHEADER_BEARER, getToken());
            response = httpClient.newRequest(testUrl).method(HttpMethod.GET)
                    .headers(headers -> headers.put(HttpHeader.AUTHORIZATION, bearer)
                            .put(HttpHeader.USER_AGENT, USER_AGENT_VALUE)
                            .put(HTTPHEADER_X_API_KEY, HTTPHEADER_X_API_KEY_VALUE))
                    .timeout(REQUEST_TIMEOUT, TimeUnit.SECONDS).send();

            logger.trace("Resonse : {}", response.getContentAsString());
            logger.debug("Headers : {}", response.getHeaders().toString());

            if (response.getStatus() == HttpStatus.UNAUTHORIZED_401 && !refreshed) {
                this.fetchAccessToken();
                return doBearerRequestGet(true);
            }

        } catch (DaikinCommunicationException | ExecutionException | InterruptedException | TimeoutException e) {
            if (!refreshed) {
                try {
                    this.fetchAccessToken();
                    return doBearerRequestGet(true);
                } catch (DaikinCommunicationException ex) {
                    throw new DaikinCommunicationException(ex);
                }
            } else {
                throw new DaikinCommunicationException(e);
            }
        }

        return response;
    }

    private ContentResponse doBearerRequestPatch(String url, Object body) {
        return doBearerRequestPatch(url, body, false);
    }

    private ContentResponse doBearerRequestPatch(String url, Object body, Boolean refreshed) {
        ContentResponse response = null;
        try {
            String bearer = String.format(HTTPHEADER_BEARER, getToken());
            response = httpClient.newRequest(url).method(HttpMethod.PATCH)
                    .body(new StringRequestContent(MediaType.APPLICATION_JSON, new Gson().toJson(body)))
                    .headers(headers -> headers.put(HttpHeader.AUTHORIZATION, bearer)
                            .put(HttpHeader.USER_AGENT, USER_AGENT_VALUE)
                            .put(HTTPHEADER_X_API_KEY, HTTPHEADER_X_API_KEY_VALUE))
                    .timeout(REQUEST_TIMEOUT, TimeUnit.SECONDS).send();

            logger.trace("Request : {}", response.getRequest().getURI().toString());
            logger.trace("Body    : {}", new Gson().toJson(body));
            logger.trace("Resonse : {}", response.getContentAsString());
            logger.debug("Headers : {}", response.getHeaders().toString());

            if (response.getStatus() == HttpStatus.UNAUTHORIZED_401 && !refreshed) {
                this.fetchAccessToken();
                return doBearerRequestPatch(url, body, true);
            }
        } catch (DaikinCommunicationException | ExecutionException | InterruptedException | TimeoutException e) {
            if (!refreshed) {
                try {
                    this.fetchAccessToken();
                    return doBearerRequestPatch(url, body, true);
                } catch (DaikinCommunicationException ex) {
                    throw new RuntimeException(ex);
                }
            }
        }
        if (response == null) {
            throw new RuntimeException("Response is null");
        }
        return response;
    }

    public void refreshUnitsData() throws DaikinCommunicationException {

        ContentResponse response = doBearerRequestGet(false);
        String responseString = response.getContentAsString();

        logger.trace("Response body: {}", responseString);
        if (response.getStatus() == HttpStatus.OK_200) {
            try {
                Unit[] receivedUnits = new Gson().fromJson(responseString, Unit[].class);
                if (receivedUnits == null) {
                    throw new DaikinCommunicationDataException("Empty response from Onecta received");
                }
                units = new Units(List.of(receivedUnits));
            } catch (JsonSyntaxException ex) {
                logger.error("Response body: {}", responseString);
                throw new DaikinCommunicationDataException(
                        String.format("Not a valid json response from Onecta received: (%s)", ex.getMessage()));
            }
        } else {
            throw new DaikinCommunicationForbiddenException(
                    String.format("refreshUnitsData resonse (%s) : (%s)", response.getStatus(), responseString));
        }
    }

    public Unit getUnit(String unitId) {
        return units.findById(unitId);
    }

    public void setPowerOnOff(String unitId, String embeddedId, Enums.OnOff value) {
        logger.debug("setPowerOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        doBearerRequestPatch(getUrlOnOff(unitId, embeddedId), commandOnOf);
    }

    public void setPowerfulModeOnOff(String unitId, String embeddedId, Enums.OnOff value) {
        logger.debug("setPowerfulModeOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        doBearerRequestPatch(getUrlPowerfulModeOnOff(unitId, embeddedId), commandOnOf);
    }

    public void setEconoMode(String unitId, String embeddedId, Enums.OnOff value) {
        logger.debug("setEconoMode: {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        doBearerRequestPatch(getEconoMode(unitId, embeddedId), commandOnOf);
    }

    public void setCurrentOperationMode(String unitId, String embeddedId, Enums.OperationMode operationMode) {
        logger.debug("setCurrentOperationMode : {}, {}, {}", unitId, embeddedId, operationMode.getValue());
        doBearerRequestPatch(getOperationModeUrl(unitId, embeddedId), getOperationModeCommand(operationMode));
    }

    public void setCurrentTemperatureRoomSet(String unitId, String embeddedId, Enums.OperationMode currentMode,
            float value) {
        logger.debug("setCurrentTemperatureRoomSet : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        doBearerRequestPatch(getTemperatureControlUrl(unitId, embeddedId),
                getTemperatureRoomControlCommand(value, currentMode));
    }

    public void setCurrentTemperatureHotWaterSet(String unitId, String embeddedId, Enums.OperationMode currentMode,
            float value) {
        logger.debug("setCurrentTemperatureHotWaterSet : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        doBearerRequestPatch(getTemperatureControlUrl(unitId, embeddedId),
                getTemperatureHotWaterControlCommand(value, currentMode));
    }

    public void setFanSpeed(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanSpeed fanspeed) {
        logger.debug("setFanSpeed : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        doBearerRequestPatch(getTFanControlUrl(unitId, embeddedId), getTFanSpeedCurrentCommand(currentMode, fanspeed));
        if (fanspeed.getValueMode().equals(Enums.FanSpeedMode.FIXED.getValue())) {
            doBearerRequestPatch(getTFanControlUrl(unitId, embeddedId),
                    getTFanSpeedFixedCommand(currentMode, fanspeed));
        }
    }

    public void setCurrentFanDirection(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovement fanMovement) {
        logger.debug("setCurrentFanDirection : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        switch (fanMovement) {
            case STOPPED:
                doBearerRequestPatch(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.STOPPED));
                doBearerRequestPatch(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.STOPPED));
                break;
            case VERTICAL:
                doBearerRequestPatch(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.STOPPED));
                doBearerRequestPatch(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.SWING));
                break;
            case HORIZONTAL:
                doBearerRequestPatch(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.SWING));
                doBearerRequestPatch(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.STOPPED));
                break;
            case VERTICAL_AND_HORIZONTAL:
                doBearerRequestPatch(url, getTFanDirectionHorCommand(currentMode, Enums.FanMovementHor.SWING));
                doBearerRequestPatch(url, getTFanDirectionVerCommand(currentMode, Enums.FanMovementVer.SWING));
                break;
            default:
                break;
        }
    }

    public void setCurrentFanDirectionHor(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovementHor fanMovement) {
        logger.debug("setCurrentFanDirectionHor : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        doBearerRequestPatch(url, getTFanDirectionHorCommand(currentMode, fanMovement));
    }

    public void setCurrentFanDirectionVer(String unitId, String embeddedId, Enums.OperationMode currentMode,
            Enums.FanMovementVer fanMovement) {
        logger.debug("setCurrentFanDirectionVer : {}, {}, {}", unitId, embeddedId, currentMode.getValue());
        String url = getTFanControlUrl(unitId, embeddedId);
        doBearerRequestPatch(url, getTFanDirectionVerCommand(currentMode, fanMovement));
    }

    public void setStreamerMode(String unitId, String embeddedId, Enums.OnOff value) {
        logger.debug("setStreamerMode: {}, {}, {}", unitId, embeddedId, value);
        CommandOnOf commandOnOf = new CommandOnOf(value);
        doBearerRequestPatch(getStreamerMode(unitId, embeddedId), commandOnOf);
    }

    public void setHolidayMode(String unitId, String embeddedId, Enums.OnOff value) {
        logger.debug("setHolidayMode: {}, {}, {}", unitId, embeddedId, value);
        CommandTrueFalse commandTrueFalse = new CommandTrueFalse(value);
        doBearerRequestPatch(getHolidayMode(unitId, embeddedId), commandTrueFalse);
    }

    public void setSetpointLeavingWaterOffset(String unitId, String embeddedId, Enums.OperationMode operationMode,
            Float value) {
        logger.debug("setRefreshToken: {}, {}, {}. {}", unitId, embeddedId, operationMode, value);
        doBearerRequestPatch(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterOffsetCommand(value, operationMode));
    }

    public void setSetpointLeavingWaterTemperature(String unitId, String embeddedId, Enums.OperationMode operationMode,
            Float value) {
        logger.debug("setRefreshToken: {}, {}, {}, {}", unitId, embeddedId, operationMode, value);
        doBearerRequestPatch(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterTemperatureCommand(value, operationMode));
    }
}
