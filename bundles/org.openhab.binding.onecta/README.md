# Daikin Onecta Binding

This binding integrates Daikin air conditioners and heat pumps that are connected to Onecta, the cloud platform of Daikin.
The units have to be registered with the Daikin Onecta app first.
After pairing the account, the binding discovers all units of the account.

## Supported Things

| Thing                     | Type   | Description                                                      |
|---------------------------|--------|------------------------------------------------------------------|
| `account`                 | Bridge | Connection to one Onecta account                                 |
| `climate-control`         | Thing  | Air conditioner, or the space heating and cooling of a heat pump |
| `gateway`                 | Thing  | Network adapter of a unit                                        |
| `domestic-hot-water-tank` | Thing  | Domestic hot water tank of a heat pump                           |

A unit usually consists of several Things, which share the same unit ID.
Units connected through Daikin Home Controls (EKRACPUR1PA) or the Daikin HomeHub (EKRHH) cannot be controlled, because Onecta does not support these gateways for other applications.

## Discovery

The account is not discovered, so create the `account` Bridge manually.
As soon as the account is paired and `ONLINE`, the Things of its units appear in the Inbox.
New units are found with the next poll.

## Binding Configuration

The binding itself has no configuration.
Onecta requires each user to register a personal application, see [Pairing the Account](#pairing-the-account).

## Thing Configuration

### `account`

| Name              | Type    | Description                                     | Default | Required | Advanced |
|-------------------|---------|-------------------------------------------------|---------|----------|----------|
| `refreshInterval` | integer | Time between two polls in seconds, at least 450 | 600     | no       | no       |

Onecta allows 200 requests per day and 20 per minute for each application registered in the developer portal.
Polls and commands both count, and some commands need more than one request.
With the default interval, polling uses 144 requests per day.
Daikin also recommends not to start and stop the compressor more often than every 10 minutes, so avoid Rules that switch a unit frequently.
If a limit is exceeded, the binding sends no requests until Onecta accepts them again.
Commands during this time are not executed and logged as a warning, and the account goes `OFFLINE` with the next poll.

The properties of the `account` Bridge list the available units with their IDs, names and types.

### `climate-control`, `domestic-hot-water-tank` and `gateway`

| Name           | Type    | Description                                                                                      | Default | Required | Advanced |
|----------------|---------|--------------------------------------------------------------------------------------------------|---------|----------|----------|
| `unitID`       | text    | ID of the unit, see the properties of the `account` Bridge                                       | N/A     | yes      | no       |
| `refreshDelay` | integer | Seconds after a command in which a poll may return the old value, at least 5 (not for `gateway`) | 15      | no       | no       |

Onecta needs some time to process a command.
A poll during this time still returns the old value and would reset the Item.
Therefore, the value of an accepted command takes precedence over the polled one until the `refreshDelay` has passed.

## Channels

Channels that a unit does not support have the state `UNDEF`.
This also applies to functions of the Daikin app that Onecta does not offer to openHAB for the unit, e.g. the streamer or the econo mode of some units.
Commands for such Channels, for read-only settings and for unsupported values are rejected.
If a heat pump has several heating zones, the binding only supports the first one.

### Channels of `climate-control`

| Channel                          | Type                 | Read/Write | Description                                                                                                                                                                                                       |
|----------------------------------|----------------------|------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `basic#power`                    | Switch               | RW         | Switches the unit on and off                                                                                                                                                                                      |
| `basic#setpoint-temp`            | Number:Temperature   | RW         | Setpoint of the room temperature in the current operation mode                                                                                                                                                    |
| `basic#setpoint-temp-min`        | Number:Temperature   | R          | Lowest possible setpoint                                                                                                                                                                                          |
| `basic#setpoint-temp-max`        | Number:Temperature   | R          | Highest possible setpoint                                                                                                                                                                                         |
| `basic#setpoint-temp-step`       | Number:Temperature   | R          | Step size of the setpoint                                                                                                                                                                                         |
| `basic#indoor-temp`              | Number:Temperature   | R          | Indoor temperature                                                                                                                                                                                                |
| `basic#outdoor-temp`             | Number:Temperature   | R          | Outdoor temperature                                                                                                                                                                                               |
| `basic#leaving-water-temp`       | Number:Temperature   | R          | Temperature of the leaving water (heat pumps only)                                                                                                                                                                |
| `basic#humidity`                 | Number:Dimensionless | R          | Indoor humidity                                                                                                                                                                                                   |
| `basic#operation-mode`           | String               | RW         | Operation mode: `AUTO`, `DEHUMIDIFIER`, `COLD`, `HEAT`, `FAN`, `HUMIDIFIER`, `HEATDAY`, `HEATNIGHT`, depending on the unit. `STANDBY` is only reported, e.g. if another unit of a multi-split system has priority |
| `basic#fan-speed`                | String               | RW         | Fan speed: `AUTO`, `SILENCE`, `LEVEL_1`, `LEVEL_2`, `LEVEL_3`, `LEVEL_4`, `LEVEL_5`                                                                                                                               |
| `basic#fan-dir-hor`              | String               | RW         | Horizontal swing: `STOPPED`, `SWING`                                                                                                                                                                              |
| `basic#fan-dir-ver`              | String               | RW         | Vertical swing: `STOPPED`, `SWING`, `WINDNICE`, `FLOORHEATING`                                                                                                                                                    |
| `basic#fan-dir`                  | String               | RW         | Combination of the horizontal and the vertical swing: `STOPPED`, `VERTICAL`, `VERTICAL_EXTRA`, `HORIZONTAL`, `VERTICAL_AND_HORIZONTAL`, `VERTICAL_AND_HORIZONTAL_EXTRA`                                           |
| `basic#econo-mode`               | Switch               | RW         | Reduces the maximum power consumption                                                                                                                                                                             |
| `basic#streamer`                 | Switch               | RW         | Air purification by the streamer                                                                                                                                                                                  |
| `basic#powerful-mode`            | Switch               | RW         | Maximum power for a short time                                                                                                                                                                                    |
| `basic#holiday-mode`             | Switch               | R          | The holiday mode is active                                                                                                                                                                                        |
| `basic#set-leaving-water-offset` | Number:Temperature   | RW         | Offset of the leaving water temperature (heat pumps only)                                                                                                                                                         |
| `basic#set-leaving-water-temp`   | Number:Temperature   | RW         | Setpoint of the leaving water temperature (heat pumps only)                                                                                                                                                       |

The setpoints refer to the current operation mode.
Setpoints are rounded to the step size of the unit, and setpoints out of its range are rejected.
Use Items with the unit °C for `basic#set-leaving-water-offset` and `basic#setpoint-temp-step`, because openHAB converts them like absolute temperatures.

### Channels of `domestic-hot-water-tank`

| Channel                        | Type               | Read/Write | Description                                                                                                              |
|--------------------------------|--------------------|------------|--------------------------------------------------------------------------------------------------------------------------|
| `basic#power`                  | Switch             | RW         | Switches the hot water tank on and off                                                                                   |
| `basic#error-code`             | String             | R          | Error code                                                                                                               |
| `basic#is-holiday-mode-active` | Switch             | R          | The holiday mode is active                                                                                               |
| `basic#is-in-error-state`      | Switch             | R          | The unit reports an error                                                                                                |
| `basic#is-in-warning-state`    | Switch             | R          | The unit reports a warning                                                                                               |
| `basic#is-in-installer-state`  | Switch             | R          | The unit is in the installer state                                                                                       |
| `basic#is-in-emergency-state`  | Switch             | R          | The unit is in the emergency state                                                                                       |
| `basic#powerful-mode`          | Switch             | RW         | Maximum power for a short time                                                                                           |
| `basic#heatup-mode`            | String             | R          | Heat-up mode: `REHEATONLY`, `SCHEDULEONLY`, `REHEATSCHEDULE`, `SCHEDULEDREHEAT`                                          |
| `basic#tank-temperature`       | Number:Temperature | R          | Water temperature                                                                                                        |
| `basic#operation-mode`         | String             | R          | Operation mode: `HEAT`, `STANDBY`                                                                                        |
| `basic#setpoint-mode`          | String             | R          | Setpoint mode: `FIXED`, `WEATHERDEPENDENT`, `WEATHERDEPENDENTHEATINGFIXEDCOOLING`, `WEATHERDEPENDENTCOOLINGFIXEDHEATING` |
| `basic#setpoint-temp`          | Number:Temperature | RW         | Setpoint of the water temperature                                                                                        |
| `basic#setpoint-temp-min`      | Number:Temperature | R          | Lowest possible setpoint                                                                                                 |
| `basic#setpoint-temp-max`      | Number:Temperature | R          | Highest possible setpoint                                                                                                |
| `basic#setpoint-temp-step`     | Number:Temperature | R          | Step size of the setpoint                                                                                                |

### Channels of `gateway`

| Channel                             | Type         | Read/Write | Description                             |
|-------------------------------------|--------------|------------|-----------------------------------------|
| `basic#daylight-savingtime-enabled` | Switch       | R          | Daylight saving time is enabled         |
| `basic#is-in-error-state`           | Switch       | R          | The gateway reports an error            |
| `basic#led-enabled`                 | Switch       | R          | The LED of the gateway is switched on   |
| `basic#wifi-connection-strength`    | Number:Power | R          | Signal strength of the Wi-Fi connection |

The model, serial number, firmware version, MAC address, IP address, SSIDs, region code and time zone of the gateway are available as properties of the Thing, as far as the gateway reports them.

### Energy Consumption

The Things `climate-control` and `domestic-hot-water-tank` provide the electrical energy consumption.
The Channels have the type `Number:Energy` and are read-only.
The hot water tank only has the Channels for heating.
For cooling, replace `heating` with `cooling` in the names of the group and of the Channel.

| Channel                                                     | Description                                                 |
|-------------------------------------------------------------|-------------------------------------------------------------|
| `consumption-data-heating#energy-heating-current-day`       | Total of today, `0` until Onecta reports the first interval |
| `consumption-data-heating#energy-heating-current-year`      | Total of the current year                                   |
| `consumption-data-heating#energy-heating-day-0` to `-11`    | Yesterday in intervals of two hours, starting at 00:00      |
| `consumption-data-heating#energy-heating-day-12` to `-23`   | Today in intervals of two hours, starting at 00:00          |
| `consumption-data-heating#energy-heating-week-0` to `-6`    | Last week, Monday to Sunday                                 |
| `consumption-data-heating#energy-heating-week-7` to `-13`   | Current week, Monday to Sunday                              |
| `consumption-data-heating#energy-heating-month-0` to `-11`  | Last year, January to December                              |
| `consumption-data-heating#energy-heating-month-12` to `-23` | Current year, January to December                           |

## Pairing the Account

### Prerequisites

1. Create an Onecta account in the Onecta app for [Android](https://play.google.com/store/apps/details?id=com.daikineurope.online.controller) or [iOS](https://apps.apple.com/app/onecta/id1474811586) and add your units there.
1. Create an `account` Bridge in openHAB, either in the UI or in a Things file.
1. Register in the [Daikin Developer Portal](https://developer.cloud.daikineurope.com/login) and create an application there.

Select `Onecta OIDC` as auth strategy.
The application needs the redirect URI `https://<your openHAB address>/onecta/result`.
It has to use `https`, and Onecta does not accept `localhost`.
The following addresses are possible, for example:

- `https://<your domain>/onecta/result`
- `https://<your local IP address>:8443/onecta/result`
- `https://openhabianpi:8443/onecta/result`
- `https://home.myopenhab.org/onecta/result`, only as redirect URI (see below)

The portal provides a client ID and a client secret for the application.
It shows the client secret only once, so store it safely.
By default, the portal allows only one application per developer account.

### Pairing

1. Open `https://<your openHAB address>/onecta` in your browser.
   The browser shows a warning if openHAB uses a self-signed certificate, which you can accept.
   A private window avoids problems with former logins.
   Use the local address of openHAB, because the form does not work through myopenHAB.
1. Click `Pair Account`.
1. Enter the client ID and the client secret, and select the `account` Bridge.
   The redirect URI has to be identical to the one in the Daikin Developer Portal.

   ![Form for pairing an account](doc/pairing-form.png)

1. Click `Pair Account` and log in with the account of the Onecta app within five minutes.

   ![Onecta login form](doc/onecta-login.jpg)

1. Allow openHAB to access your account.

   ![Onecta permissions](doc/onecta-permission.jpg)

Afterwards the Bridge connects right away and goes `ONLINE`.
An existing pairing stays valid until the new one is completed.

To use several Onecta accounts, create an `account` Bridge for each of them and pair them one after the other.
Each Bridge stores its own tokens.
They are deleted together with the Bridge, unless it is disabled or defined in a `.things` file.

The pages at `/onecta` do not require an openHAB login, so do not make them accessible from the internet without further protection.

## Full Example

### Thing Configuration

```java
Bridge onecta:account:home "Daikin Onecta" [ refreshInterval=600 ] {
    Thing climate-control livingRoom "Living Room Unit" [ unitID="80100dc5-a289-47c1-bbdb-a1b2c3d4e5f6", refreshDelay=15 ]
    Thing gateway livingRoom "Living Room Gateway" [ unitID="80100dc5-a289-47c1-bbdb-a1b2c3d4e5f6" ]
    Thing domestic-hot-water-tank heatPump "Hot Water Tank" [ unitID="c9cd8376-a32d-423b-acff-a1b2c3d4e5f6" ]
}
```

### Item Configuration

```java
Switch               LivingRoom_Power         "Power"                       { channel="onecta:climate-control:home:livingRoom:basic#power" }
String               LivingRoom_Mode          "Operation Mode"              { channel="onecta:climate-control:home:livingRoom:basic#operation-mode" }
Number:Temperature   LivingRoom_Setpoint      "Setpoint [%.1f %unit%]"      { channel="onecta:climate-control:home:livingRoom:basic#setpoint-temp" }
Number:Temperature   LivingRoom_Temperature   "Temperature [%.1f %unit%]"   { channel="onecta:climate-control:home:livingRoom:basic#indoor-temp" }
Number:Dimensionless LivingRoom_Humidity      "Humidity [%.0f %%]"          { channel="onecta:climate-control:home:livingRoom:basic#humidity" }
String               LivingRoom_FanSpeed      "Fan Speed"                   { channel="onecta:climate-control:home:livingRoom:basic#fan-speed" }
String               LivingRoom_FanSwing      "Fan Swing"                   { channel="onecta:climate-control:home:livingRoom:basic#fan-dir" }
Number:Energy        LivingRoom_EnergyToday   "Cooling Today [%.1f kWh]"    { channel="onecta:climate-control:home:livingRoom:consumption-data-cooling#energy-cooling-current-day" }

Number:Power         LivingRoom_WifiSignal    "Wi-Fi Signal [%.0f dBm]"     { unit="dBm", channel="onecta:gateway:home:livingRoom:basic#wifi-connection-strength" }

Switch               HotWater_Power           "Power"                       { channel="onecta:domestic-hot-water-tank:home:heatPump:basic#power" }
Number:Temperature   HotWater_Setpoint        "Setpoint [%.0f %unit%]"      { channel="onecta:domestic-hot-water-tank:home:heatPump:basic#setpoint-temp" }
Number:Temperature   HotWater_Temperature     "Temperature [%.0f %unit%]"   { channel="onecta:domestic-hot-water-tank:home:heatPump:basic#tank-temperature" }
```

### Sitemap Configuration

```perl
sitemap onecta label="Daikin Onecta" {
    Frame label="Living Room" {
        Switch item=LivingRoom_Power
        Selection item=LivingRoom_Mode mappings=[AUTO="Auto", COLD="Cooling", HEAT="Heating", DEHUMIDIFIER="Drying", FAN="Fan"]
        Setpoint item=LivingRoom_Setpoint minValue=18 maxValue=30 step=0.5
        Text item=LivingRoom_Temperature
        Text item=LivingRoom_Humidity
    }
    Frame label="Hot Water" {
        Switch item=HotWater_Power
        Setpoint item=HotWater_Setpoint minValue=30 maxValue=60 step=1
        Text item=HotWater_Temperature
    }
}
```
