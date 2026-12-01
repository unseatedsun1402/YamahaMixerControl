# System Flows Overview

This document set explains the key runtime flows of YamahaMixerControl: a web-based
remote control for Yamaha digital mixers (01V96i, M7CL) that talks to the desk over
MIDI (NRPN and SysEx) and serves a browser UI over WebSocket/HTTP.

The flows were derived from the code-dependency graph (`graphify-out/GRAPH_REPORT.md`).
The graph's "god nodes" match the real architectural hubs:

| Hub (by edge count) | Role |
|---|---|
| `CanonicalRegistry` (241 edges) | Central model of every controllable parameter |
| `ControlInstance` (198) | One addressable parameter (value, NRPN, SysEx, listeners) |
| `SysexMapping` / `SysexParser` (126/113) | Desk protocol: mapping JSON in, SysEx bytes decoded |
| `Context` (105) | A navigable UI surface (channel, bus, DCA, bank...) |
| `MidiServer` (95) | Composition root and MIDI processing loop |
| `ViewControl` / `RehydrationManager` | UI view model / state sync engine |

## The five flows documented here

1. **Startup and wiring** (`01_Startup_and_Wiring.md`) — how `MidiControlApplication`
   boots `MidiServer`, loads mapping files, and builds the canonical registry.
2. **Context discovery and UI model** (`02_Context_Discovery_and_UI_Model.md`) —
   how the registry is turned into contexts, banks, and the `UiModelDTO` the browser renders.
3. **Hardware to UI** (`03_Hardware_to_UI.md`) — MIDI bytes arriving from the desk
   up to a browser control update.
4. **UI to hardware** (`04_UI_to_Hardware.md`) — a user moving a fader down to
   NRPN/SysEx bytes out the MIDI port.
5. **Rehydration, discovery, and liveness** (`05_Rehydration_Liveness.md`) — how the
   server discovers which desk is connected, learns its full state, and detects it going away.

## One-paragraph mental model

Mapping JSON files (`01v96i_sysex_mappings.json`, `m7cl_sysex_mappings.json`, plus the
NRPN CSV/JSON maps) describe every parameter on each desk model. At startup,
`CanonicalRegistry` compiles those mappings into `ControlGroup → SubControl → ControlInstance`
and indexes them by canonical ID (`group.sub.index`) and NRPN key. A team of
`ContextDiscoverer`s walks the registry to produce UI `Context`s (input channel 1, Mix 3,
DCA 2...). On request, `UiModelFactory` + a `ViewBuilder` render a context into a
`UiModelDTO` and push it to the browser over WebSocket. User edits come back through
`ServerRouter → GuiInputHandler → HardwareOutputRouter`, which resolves the canonical ID
and emits NRPN or SysEx via `MidiIOManager`. Desk-initiated changes travel the reverse
path through `SysexParser`/`NrpnParser` into `ControlInstance` value updates and are
broadcast to subscribed clients. `RehydrationManager` periodically asks the desk for
values so the UI stays true, and `DeskDiscovery`/`DeviceLivenessMonitor` handle desk
model detection and disconnection.
