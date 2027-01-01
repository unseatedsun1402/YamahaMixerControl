# YamahaMixerControl
    "Free for hobbyists, students, churches, and personal use.
     Commercial use requires a commercial license."
## ====== PREREQUISITES =====
The application runs as a self-contained Spring Boot executable JAR with an
embedded Tomcat server; installing or configuring Tomcat separately is no
longer required. Install JDK 18 or newer and make sure `java` is on your PATH.

To build the executable:

```powershell
.\gradlew.bat clean bootJar
```

For a local mixer UI preview, run:

```bat
tools\start-mixer-preview.cmd
```

The script reuses a responding preview on port 18080 or starts the app headlessly
with Gradle and prints the local `main.html` URL. Keep the terminal open while
using the preview.

The console reuses a bank-sized pool of channel strips, refreshing their bindings
and values from the desk. A changed control layout or profile rebuilds the
affected strip. The desk status indicator retains its latest state while
switching banks or input/output modes.

Double-click a knob or horizontal slider, or double-tap it on a touchscreen,
to restore its default value. Touch drags are not treated as taps.

Compact landscape phones use expandable View and Bank navigation groups. In
the 844 × 390 browser viewport, the collapsed layout gives each strip 177 CSS
pixels, uses 44-pixel knobs and a 123-pixel vertical fader track; Long Faders
extends the track to 225 pixels. The standard track is about 2.8 knob
diameters long, while Long Faders gives it about 5.1 diameters. Expanded
navigation buttons are 44 pixels high. Portrait layout is unchanged. For
physical scale, Yamaha's
[01V96i specifications](https://usa.yamaha.com/business/audio/products/mixers/01v96i/specs.html)
list 17 motorized faders with 100 mm travel. Phone pixels are not a physical
millimeter conversion; the screen measurements are relative proportions, with
Long Faders using more of the available screen height.

Run the strip-pool and channel-detail browser tests with
`node src\test\webapp\run-strip-pool.mjs`. They use Microsoft Edge by default;
set `CHROME_BIN` to use another Chromium-based browser.

The web interface includes Modern Clean, 01V96i Green, 02R Classic, and M7CL
Full Colour themes. The appearance choice is saved in browser local storage.
The theme colour system and display-font credits are documented in
[CREDITS.md](CREDITS.md).

The channel detail page includes input patch selection, attenuation, send on and
pre/post controls, and mute-group assignments where supported. On the 01V96i,
bus assignments are separate from aux sends. On the M7CL, fixed mixes use the
send on control; level and pre/post controls are disabled while the mix is fixed.
Output patch selection is not yet available on this page.
The channel detail page also provides solo/cue on supported input channels.
Mute-group masters are available in the mixer bank rail; the 01V96i has
separate input and output groups and requires its mute-group master function
to be enabled on the desk. The settings Monitor tab exposes the available
monitor and cue controls for each model. M7CL monitor source choices are
shown as desk codes because the source-name table is not included in the
mapping. Use Sync Desk State to refresh control values after connecting.
The detail view groups bus assignments with sends and uses compact dynamics
response curves; these are not live gain-reduction meters. The layout is tested
at several desktop sizes, including 1920 × 1080, and remains scrollable on
smaller screens.

For a Windows desktop launcher (recommended for file-browser launches), run:

```powershell
.\gradlew.bat packageWindowsApp
```

Launch `.\build\desktop\YamahaMixerControl\YamahaMixerControl.exe`. Keep the
entire `YamahaMixerControl` folder together when moving or distributing the
application. The status window shows the network address and the
`YamahaMixerControl.local` address when local network discovery is available.
Use **Exit** (or close the window) to stop the server. On networks that block
multicast DNS, use the displayed IP address instead.
If the server port is already in use, the launcher shows a dialog identifying
the port and advising you to close the other app.

To run the executable JAR directly, use `java -jar
.\build\libs\YamahaMixerControl.jar`; Windows will identify that process as
Java rather than YamahaMixerControl. The server is available at
http://127.0.0.1:8080/MidiControl and can also be stopped with Ctrl+C.

## ===== Model Support =====

Currently this has been tested on both the Yamaha 01V96i and the Yamaha M7CL. These models are supported because they have a well-documented MIDI control layout and a consistent set of control change (CC) numbers. However, it's important to note that not all MIDI devices use the same parameter numbers, and many devices have non-registered parameter numbers that are not standardized.

### Non-Registered Parameter Numbers

In MIDI, there are two types of control change (CC) numbers: registered and non-registered. Registered CC numbers are standardized and are used by most MIDI devices. Non-registered CC numbers, on the other hand, are not standardized and can vary between manufacturers and models. These numbers are often used for custom controls or for controls that are not part of the standard MIDI specification.

Because of the lack of standardization for non-registered CC numbers, it is not feasible to support all possible MIDI devices with this application. Instead, we have chosen to focus on a few specific models that have a well-documented control layout and a consistent set of CC numbers. This allows us to provide a more reliable and consistent user experience.

### Supported Models

- Yamaha 01V96i
- Yamaha M7CL

These models are supported because they have a well-documented MIDI control layout and a consistent set of CC numbers. The application has been tested with these models and is known to work with them. Becuase Yamaha internally is mostly consistent with the NRPN numbers it is likely that most Yamaha Desks through the NRPN will have some
level of control through this system albeit unsupported and unknown behaviour.

### Why We Support Only a Few Models

The reason we only support a few models is because we have to manually and procedurally understand the control layout of each device. This involves identifying the local controls that are similar to the ones in the supported models and unifying them under a universal API. This process is time-consuming and requires a deep understanding of the MIDI protocol and the specific control layouts of each device.

## ===== M7CL SIL Simulator =====

For software-in-the-loop meter testing without a physical desk, select
**M7CL SIL Simulator** as both the MIDI input and output device in the settings
page, choose **YAMAHA_M7CL** as the console type, and apply the settings. The
simulator responds to M7CL meter SysEx requests and streams synthetic meter
values through the same MIDI input path used for hardware.

Meter clients can select the shared meter stream with a WebSocket request:
`requestMeters("INPUT", "IN_PRE_HPF", 0, 48)` for the M7CL. The arguments are
category, meter point/source, zero-based start channel, and channel count. M7CL
input meter points include `IN_PRE_HPF`, `IN_PRE_EQ`, `IN_POST_DYN2`,
`IN_DYN1_GR`, and `ALL_POINT`; 01V96i input sources include `CHANNEL`, `EQ_OUT`,
`COMP_OUT`, `COMP_GR`, `GATE_OUT`, `GATE_GR`, and `ALL`. The last client request
sets the active stream for all clients; keepalive refreshes reuse that
selection. Meter updates continue during state rehydration.
## ===== Usage ======

Load the index at http://\<ip-address-of-server\>:8080/MidiControl/settings.html
and use the selectors to assign the input and output interfaces of the server
to the Yamaha desk.

### Desk Setup
Go to the MIDI configuration page and set the output routing for MIDI to MIDI (DIN) or USB; remote (YAMAHA IP MIDI) is not supported at
this time.

Also configure the MIDI options to select NRPN:OMNI rather than Channel (CH) Table

For RX and TX settings enable TX and RX for Parameter Control row
Enable RX Only for the CC row.

When the output is set you should be able to move faders and if the desk is receiving correctly faders on the desk should respond.

When the input is set and the server is correctly receiving and interpretting the data then the gui should respond on the mix (main.html) page.

Try moving some faders and see if it works

### ===== Protected areas ======

I built this around serving multiple clients at once which is something that isn't possible with any of the first party older Yamaha Desks like the M7Cl or the LS9. There is no app from Yamaha for the 01V, or 01V96 V1/V2/V2i

A password can be set in the settings area only from the machine running the server using localhost. Remote clients then choose either a specific Aux/Mix role or the power-user role. Power users retain full control; an Aux/Mix role is limited to that bus fader and the matching input sends.

The local settings page can assign a plain-text PIN to each discovered Aux/Mix role. A role with no PIN is open when selected. PIN authentication is remembered in the browser tab for the current session and can be changed again by clearing the role PIN in settings.
The localhost interface / 127.0.0.1 will not be password challenged, if a user has access to the server they have full access to the desk, but I imagine given the length of midi cables they have access to the physical desk anyway.

## ====== SCREENSHOTS ======

<img width="2808" height="2324" alt="Screenshot 2026-11-09 231543" src="https://github.com/user-attachments/assets/6f7bef24-8642-4e87-b330-e6bc200da47a" />
<img width="2805" height="1503" alt="image" src="https://github.com/user-attachments/assets/1f27a2fb-ae9e-4635-b837-3b488591b683" />


above: default mix view

<img width="869" height="1058" alt="Screenshot 2026-11-09 153442" src="https://github.com/user-attachments/assets/0e8d18b0-6c9a-496f-bda2-68aa67f5aa8e" />
<img width="1674" height="1114" alt="Screenshot 2026-11-09 153006" src="https://github.com/user-attachments/assets/cfb9ddaf-96af-4e6b-a5dc-7ca172c09662" />


above: meter view (phone/desktop layouts use different meter mechanisms to fit the screen size and shape)

<img width="3829" height="1541" alt="Screenshot 2026-11-09 231632" src="https://github.com/user-attachments/assets/e76fa101-3084-478d-9c4f-4c6ae99ec711" />

above: settings page

<img width="3836" height="733" alt="Screenshot 2026-11-09 231647" src="https://github.com/user-attachments/assets/ccd853dd-fa1b-4bda-a8ea-c2d49e743952" />

above: navigation page

## Pipeline stress checks

Run the opt-in MIDI and WebSocket backpressure checks with:

```powershell
.\gradlew.bat stressTest
```

The MIDI matrix prints attempted, accepted, rejected, sent, pending, and peak
queue counts for SAFE_DIN and FAST_USB across short/SysEx-sized messages and
synthetic output delays. It also reports the producer rate actually achieved
by the test host; it does not connect to or certify a physical console.

## Multi-client routine load check

Run a simulated dozen-client mix/navigation load against the embedded server
with:

```powershell
.\scripts\run-multi-client-load.ps1
```

The script defaults to 12 clients, 5 rounds, and profile-change operations.
Override the size of the run:

```powershell
.\scripts\run-multi-client-load.ps1 -Users 24 -Rounds 10 -ProfileChanges $true
```

The stress test measures HTTP page latency, WebSocket bank/model/action latency,
complete routine latency, process CPU percentage, heap usage, and thread count.
It models short navigation routines and profile reloads; it is not a browser
render benchmark and does not measure frames or GPU paint time. Profile runs
exercise the real Sysex mapping loader and canonical-registry constructor directly;
browser navigation uses the embedded server's real HTTP and WebSocket paths.
Liveness probes remain active during rehydration and use a bounded priority
send lane, ahead of queued normal readback requests. A probe cannot interrupt a
MIDI message already being sent, and it still observes the configured transport
pacing.

The WebSocket check holds a fake client send open, floods meter updates, then
fills the reliable-message queue. This shows the effect of meter coalescing
separately from reliable event backlog.
