# Flow 1: Startup and Wiring

## Entry point

`src/main/java/MidiControl/MidiControlApplication.java` is the servlet context
listener (Jakarta). On context startup it constructs the single `MidiServer`
(`src/main/java/MidiControl/Server/MidiServer.java`), which acts as the
composition root for the whole backend.

## Boot sequence inside `MidiServer`

1. **Load protocol mappings.**
   `SysexMappingLoader.loadMappingsFromResource("MidiControl/01v96i_sysex_mappings.json")`
   (the M7CL resource is the alternate desk profile; see `MappingFiles` /
   `ModelNumbers` in `MidiControl/SysexUtils`). Each `SysexMapping` knows how to
   build and parse SysEx parameter messages for one parameter family.

2. **Build the canonical registry.**
   `new CanonicalRegistry(sysexMappings, new SysexParser(sysexMappings))`.
   The constructor calls `ControlFactory.fromSysexMappings(...)` to build
   `ControlGroup → SubControl → ControlInstance`, then:
   - `indexControlsByCanonicalId()` — every instance is keyed by
     `group.sub.index` (e.g. `channel.fader.4`);
   - `buildContextIndex()` — instances are also indexed by desk context, used later
     by rehydration and discovery;
   - a reload listener is registered so a desk-profile change can rebuild the
     registry in place (`RegistryReloadListener`, `onRegistryReloaded`).

3. **Attach NRPN mappings.**
   `NrpnMappingLoader` reads the NRPN CSV/JSON maps
   (`nrpn_mappings.json`, `m7cl_nrpn*.csv`) and
   `CanonicalRegistry.attachNrpnMappings(...)` splits each mapping's canonical ID
   into group/sub/instance, calls `ci.setNrpn(nrpn)` and fills the
   `msb:lsb → ControlInstance` lookup. From this point a parameter is reachable by
   canonical ID, NRPN key, or SysEx template.

4. **Build the UI machinery.**
   - `ControlSchema(canonicalRegistry)` — navigation/section schema;
   - `ViewRegistry` with the per-context view builders
     (`InputChannelStripViewBuilder`, `ChannelDetailViewBuilder`,
     `InputChannelSendsOnFaderViewBuilder`, `MixAuxBusViewBuilder`,
     `SystemControlsViewBuilder`);
   - `UiModelFactory`, `UiContextIndex`, `UiBankFactory`, `BankCatalog`;
   - `ContextDiscoveryEngine` (see Flow 2).

5. **Build the I/O and server plumbing.**
   - `MidiIOManager(this)` — owns the MIDI in/out devices, transport mode
     (NRPN vs SYSEX), send engine and device services
     (`MidiDeviceService`, `SystemMidiDeviceProvider`, simulator devices).
   - `SubscriptionManager` + `GuiBroadcastListener` — client fan-out.
   - `ServerRouter` — the WebSocket message router; it wires
     `GuiInputHandler` around a `HardwareOutputRouter`.
   - `WebSocketEndpoint` (Jakarta WebSocket) feeds inbound JSON to `ServerRouter`
     and carries `ServerEvent`s/`NotifyClients` broadcasts out.

6. **Runtime services.**
   `RehydrationManager`, `DeskDiscovery`, and `DeviceLivenessMonitor`
   (see Flow 5), plus `SystemTelemetry`, channel-name assemblers
   (`ChannelNameAssembler`/`ChannelNameCodec`), and the `MidiProcessingLoop`
   that drains the `inputBuffer` queue of raw `MidiMessage`s.

## What "wired together" looks like

```
MappingFiles (JSON/CSV)
      │ SysexMappingLoader / NrpnMappingLoader
      ▼
CanonicalRegistry ◄── SysexParser
      │
      ├──► ContextDiscoveryEngine ──► Contexts ──► UiModelFactory ──► UiModelDTO
      │                                                        ▲
MidiIOManager ◄── HardwareOutputRouter ◄── GuiInputHandler ◄── ServerRouter ◄── WebSocketEndpoint
      │
   MIDI in/out (real desk, or 01V96i/M7CL simulator devices)
```

The key invariant: everything downstream of the registry resolves parameters by
canonical ID; nothing else in the system needs to know whether a given fader is
NRPN or SysEx on the current desk.
