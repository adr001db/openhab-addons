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

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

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
import org.openhab.binding.onecta.internal.api.dto.commands.CommandOnOff;
import org.openhab.binding.onecta.internal.api.dto.units.Unit;
import org.openhab.binding.onecta.internal.api.dto.units.Units;
import org.openhab.binding.onecta.internal.exception.DaikinCommandRejectedException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationDataException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationException;
import org.openhab.binding.onecta.internal.exception.DaikinCommunicationForbiddenException;
import org.openhab.binding.onecta.internal.exception.DaikinRateLimitException;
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

    private static final String HTTPHEADER_BEARER = "Bearer %s";
    private static final String HTTPHEADER_REMAINING_MINUTE = "X-RateLimit-Remaining-minute";
    private static final String HTTPHEADER_REMAINING_DAY = "X-RateLimit-Remaining-day";
    private static final Duration DEFAULT_RETRY_AFTER = Duration.ofMinutes(1);
    private static final long REQUEST_TIMEOUT = 20; // seconds
    private static final int MAX_ERROR_BODY_LENGTH = 200;
    private static final Gson GSON = new Gson();

    private final Logger logger = LoggerFactory.getLogger(OnectaConnectionClient.class);

    private volatile Units units = new Units(List.of());
    // guards the replacement of the units, so that no accepted change gets lost
    private final Object unitsLock = new Object();
    private final Object pollLock = new Object();
    private final AcceptedChanges acceptedChanges = new AcceptedChanges();
    private final HttpClient httpClient;
    private final OAuthTokenRefresher tokenRefresher;
    private final String serviceHandle;
    private final LongSupplier nanoTime;
    // set after Onecta reported that the rate limit is exceeded
    private volatile @Nullable Long blockedUntil;
    private volatile int rateLimitGeneration;

    /**
     * Creates a new {@link OnectaConnectionClient}.
     *
     * @param httpClient HTTP client used for the requests.
     * @param tokenRefresher Provides the access token.
     * @param serviceHandle OAuth service handle of the account this client is connected to.
     */
    public OnectaConnectionClient(HttpClient httpClient, OAuthTokenRefresher tokenRefresher, String serviceHandle) {
        this(httpClient, tokenRefresher, serviceHandle, System::nanoTime);
    }

    OnectaConnectionClient(HttpClient httpClient, OAuthTokenRefresher tokenRefresher, String serviceHandle,
            LongSupplier nanoTime) {
        this.httpClient = httpClient;
        this.tokenRefresher = tokenRefresher;
        this.serviceHandle = serviceHandle;
        this.nanoTime = nanoTime;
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

    /**
     * Ends the waiting time after an exceeded rate limit, because the limit applies to the application that was used
     * for the pairing.
     */
    public synchronized void resetRateLimit() {
        rateLimitGeneration++;
        blockedUntil = null;
    }

    /**
     * @param generation the generation at the start of the request, which may have used a former application
     */
    private synchronized void block(Duration duration, int generation) {
        if (generation == rateLimitGeneration) {
            blockedUntil = nanoTime.getAsLong() + duration.toNanos();
        }
    }

    /**
     * Polls the units. Successive polls do not overtake each other, e.g. if the account is paired during a poll.
     */
    public void refreshUnitsData() throws DaikinCommunicationException {
        synchronized (pollLock) {
            pollUnits();
        }
    }

    private void pollUnits() throws DaikinCommunicationException {
        long polledAt = nanoTime.getAsLong();
        String responseBody = send(HttpMethod.GET, getBaseUrl(""), null);
        try {
            Unit[] receivedUnits = GSON.fromJson(responseBody, Unit[].class);
            if (receivedUnits == null) {
                throw new DaikinCommunicationDataException("Empty response from Onecta received");
            }
            Units polledUnits = new Units(Arrays.asList(receivedUnits));
            synchronized (unitsLock) {
                acceptedChanges.applyTo(polledUnits, polledAt);
                units = polledUnits;
            }
        } catch (JsonSyntaxException e) {
            throw new DaikinCommunicationDataException("Invalid JSON response from Onecta received", e);
        }
    }

    /**
     * Takes over the result of a successful command, because the units are only polled every few minutes.
     *
     * @param settlingTime the time in which polled data may still contain the former value
     * @param change writes the new value to the data of the unit
     */
    public void applyAcceptedChange(String unitId, Duration settlingTime, Consumer<Unit> change) {
        synchronized (unitsLock) {
            acceptedChanges.add(unitId, nanoTime.getAsLong(), settlingTime, change);
            Unit unit = units.findById(unitId);
            if (unit != null) {
                change.accept(unit);
            }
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
        int generation = rateLimitGeneration;
        Response response = sendOnce(method, url, body);
        if (response.status() == HttpStatus.UNAUTHORIZED_401) {
            logger.debug("The access token was rejected, refreshing it.");
            refreshToken();
            response = sendOnce(method, url, body);
            if (response.status() == HttpStatus.UNAUTHORIZED_401) {
                throw new DaikinCommunicationForbiddenException("Onecta rejected the refreshed access token");
            }
        }
        if (HttpStatus.isSuccess(response.status())) {
            return response.body();
        }
        if (response.status() == HttpStatus.TOO_MANY_REQUESTS_429) {
            block(response.retryAfter(), generation);
            throw new DaikinRateLimitException(response.retryAfter());
        }
        String message = "Onecta responded with HTTP status %d: %s".formatted(response.status(),
                abbreviate(response.body()));
        if (method == HttpMethod.PATCH && HttpStatus.isClientError(response.status())) {
            throw new DaikinCommandRejectedException(message);
        }
        throw new DaikinCommunicationException(message);
    }

    private Response sendOnce(HttpMethod method, String url, @Nullable String body)
            throws DaikinCommunicationException {
        requireNotBlocked();
        String token = getToken();
        Request request = httpClient.newRequest(url).method(method)
                .headers(headers -> headers.put(HttpHeader.AUTHORIZATION, String.format(HTTPHEADER_BEARER, token)))
                .timeout(REQUEST_TIMEOUT, TimeUnit.SECONDS);
        if (body != null) {
            request.body(new StringRequestContent(MediaType.APPLICATION_JSON, body));
        }
        logger.trace("{} {} {}", method, url, body);
        try {
            ContentResponse response = request.send();
            logger.trace("Response {}: {}", response.getStatus(), response.getContentAsString());
            logger.debug("Remaining requests: {} this minute, {} today",
                    response.getHeaders().get(HTTPHEADER_REMAINING_MINUTE),
                    response.getHeaders().get(HTTPHEADER_REMAINING_DAY));
            return new Response(response.getStatus(), response.getContentAsString(), getRetryAfter(response));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DaikinCommunicationException("The request to Onecta was interrupted", e);
        } catch (TimeoutException e) {
            throw new DaikinCommunicationException("The request to Onecta timed out", e);
        } catch (ExecutionException e) {
            // Jetty reports a 401 response without a WWW-Authenticate header as failure
            if (e.getCause() instanceof HttpResponseException responseException
                    && responseException.getResponse().getStatus() == HttpStatus.UNAUTHORIZED_401) {
                return new Response(HttpStatus.UNAUTHORIZED_401, "", DEFAULT_RETRY_AFTER);
            }
            throw new DaikinCommunicationException("The request to Onecta failed: " + e.getMessage(), e);
        }
    }

    /**
     * Requests before the end of the waiting time would be rejected as well.
     */
    private void requireNotBlocked() throws DaikinRateLimitException {
        Long blockedUntil = this.blockedUntil;
        if (blockedUntil != null) {
            long remaining = blockedUntil - nanoTime.getAsLong();
            if (remaining > 0) {
                throw new DaikinRateLimitException(Duration.ofNanos(remaining));
            }
            this.blockedUntil = null;
        }
    }

    private static Duration getRetryAfter(ContentResponse response) {
        String retryAfter = response.getHeaders().get(HttpHeader.RETRY_AFTER);
        try {
            return retryAfter == null ? DEFAULT_RETRY_AFTER : Duration.ofSeconds(Long.parseLong(retryAfter.strip()));
        } catch (NumberFormatException e) {
            return DEFAULT_RETRY_AFTER;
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

    public @Nullable Unit getUnit(String unitId) {
        return units.findById(unitId);
    }

    public void setPowerOnOff(String unitId, String embeddedId, Enums.OnOff value) throws DaikinCommunicationException {
        logger.debug("setPowerOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOff commandOnOff = new CommandOnOff(value);
        sendCommand(getUrlOnOff(unitId, embeddedId), commandOnOff);
    }

    public void setPowerfulModeOnOff(String unitId, String embeddedId, Enums.OnOff value)
            throws DaikinCommunicationException {
        logger.debug("setPowerfulModeOnOff : {}, {}, {}", unitId, embeddedId, value);
        CommandOnOff commandOnOff = new CommandOnOff(value);
        sendCommand(getUrlPowerfulModeOnOff(unitId, embeddedId), commandOnOff);
    }

    public void setEconoMode(String unitId, String embeddedId, Enums.OnOff value) throws DaikinCommunicationException {
        logger.debug("setEconoMode: {}, {}, {}", unitId, embeddedId, value);
        CommandOnOff commandOnOff = new CommandOnOff(value);
        sendCommand(getEconoMode(unitId, embeddedId), commandOnOff);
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

    public void setFanMode(String unitId, String embeddedId, Enums.OperationMode currentMode, Enums.FanSpeed fanSpeed)
            throws DaikinCommunicationException {
        logger.debug("setFanMode : {}, {}, {}, {}", unitId, embeddedId, currentMode, fanSpeed);
        sendCommand(getTFanControlUrl(unitId, embeddedId), getTFanSpeedCurrentCommand(currentMode, fanSpeed));
    }

    /**
     * Sets the level that is used while the fan mode is fixed.
     */
    public void setFanLevel(String unitId, String embeddedId, Enums.OperationMode currentMode, Enums.FanSpeed fanSpeed)
            throws DaikinCommunicationException {
        logger.debug("setFanLevel : {}, {}, {}, {}", unitId, embeddedId, currentMode, fanSpeed);
        sendCommand(getTFanControlUrl(unitId, embeddedId), getTFanSpeedFixedCommand(currentMode, fanSpeed));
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
        CommandOnOff commandOnOff = new CommandOnOff(value);
        sendCommand(getStreamerMode(unitId, embeddedId), commandOnOff);
    }

    public void setSetpointLeavingWaterOffset(String unitId, String embeddedId, Enums.OperationMode operationMode,
            float value) throws DaikinCommunicationException {
        logger.debug("setSetpointLeavingWaterOffset: {}, {}, {}, {}", unitId, embeddedId, operationMode, value);
        sendCommand(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterOffsetCommand(value, operationMode));
    }

    public void setSetpointLeavingWaterTemperature(String unitId, String embeddedId, Enums.OperationMode operationMode,
            float value) throws DaikinCommunicationException {
        logger.debug("setSetpointLeavingWaterTemperature: {}, {}, {}, {}", unitId, embeddedId, operationMode, value);
        sendCommand(getTemperatureControlUrl(unitId, embeddedId),
                getSetpointLeavingWaterTemperatureCommand(value, operationMode));
    }

    private record Response(int status, String body, Duration retryAfter) {
    }
}
