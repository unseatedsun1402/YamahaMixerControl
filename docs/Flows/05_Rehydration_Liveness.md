# Flow 5: Rehydration, Desk Discovery, and Liveness

The system must learn which desk model is connected, populate the full
parameter state from the desk (not just changed values), and detect when the
desk disappears. These three concerns live in closely related subsystems.

## Desk discovery

`DeskDiscovery` (`MidiControl/DeskDiscovery/`) sends a probe SysEx sequence to
the connected MIDI device and waits for a `DeskDiscoveryResult`. The result
contains the model number (`ModelNumbers`: YAMAHA_01V96I or YAMAHA_M7CL) which
drives the mapping-file selection (`MappingFiles` / `CoalesceEngine`).

`CoalesceEngine` (`MidiControl/MidiDeviceManager/`) listens on
`ConfigChangeListener` and, when the desk model changes, triggers a registry
reload: `SysexMappingLoader` and `NrpnMappingLoader` load the matching mapping
files, `CanonicalRegistry` is rebuilt, and all downstream services that hold a
reference (`ServerRouter`, `HardwareOutputRouter`, `RehydrationManager`) receive
the new registry through their reload-listener callbacks.

`MockMidiIOManager` and the simulator devices (`O1V96iSimulatorMidiDevice`,
`M7CLSimulatorMidiDevice`) satisfy the `ProbeCallback` contract in tests and
integration scenarios without a physical desk.

## Rehydration

`RehydrationManager` (`MidiControl/Server/Rehydration/`) ensures the UI reflects
real desk state rather than assumed defaults.

**How it works:**

1. After desk discovery and registry build, `RehydrationManager` iterates every
   `ControlInstance` in the registry and calls
   `outputRouter.applyRequest(canonicalId)` to send a SysEx parameter request to
   the desk.
2. Each outgoing request is recorded in a `pending` map keyed by canonical ID
   with a timestamp.
3. When the desk replies (Flow 3), `ControlInstance`'s listeners fire; the
   manager's listener calls `pending.remove(canonicalId)` and updates telemetry.
4. A `ScheduledExecutorService` control loop (every `CONTROL_PERIOD_MS = 200 ms`)
   re-queues requests that have exceeded `TIMEOUT_MS = 200 ms` without a reply,
   up to `MAX_TIMEOUT_COUNT`. It also monitors average RTT via `totalRttMs` and
   backs off the per-request `effectiveDelayMs` when RTT approaches thresholds
   (`WARNING_RTT_MS = 60 ms`, `CRITICAL_RTT_MS = 100 ms`).
5. The weighted burst pattern `WEIGHTED_PATTERN` biases toward rapid initial
   hydration: 4 requests at gap 1, 3 at gap 2, etc.

Telemetry is exposed via `RehydrationTelemetry` and fed to
`MidiTelemetry`/`SystemTelemetry` for display in the settings/status page
(`settings.js`, `DeskStatusWidget`).

Meters are a special case: `MeterSelection`/`MeterRequest` manages which meter
block the desk streams, keyed to the current `MeterCategory`
(INPUT, AUX, BUS, EQ_OUT, COMP_GR, etc.) and `MeterSource`.
`MeterBatchSerializerTest` validates the serialization of meter batches to the
browser.

## Liveness monitoring

`DeviceLivenessMonitor` (`MidiControl/LivenessMonitor/`) runs a periodic
`LivenessCheckTask`. If the desk stops responding to MIDI probes for the
configured timeout, the monitor fires `DeskProvider` listeners, which causes
`MidiServer` to close the current input/output connections, discard the
`CanonicalRegistry`, and re-enter the discovery loop.

`DeviceLivenessMonitor` is exercised by `DeviceLivenessMonitorTest` with
`FakeDiscovery`, `FakeInput`, and `FakeIo` — the test with the highest community
cohesion score (0.26) in the graph, indicating it is very self-contained.

## Interaction diagram

```
MidiIOManager (MIDI connected)
    │
    ▼
DeskDiscovery.probe()  ──► DeskDiscoveryResult (model number)
    │
    ▼
CoalesceEngine ──► MappingFiles.load(model) ──► SysexMappingLoader / NrpnMappingLoader
    │
    ▼
CanonicalRegistry rebuilt ──► reload listeners notify ServerRouter, HardwareOutputRouter ...
    │
    ▼
RehydrationManager.start()
    │  applyRequest(canonicalId) × N  ──► HardwareOutputRouter ──► MidiIOManager ──► desk
    │
    ◄──  SysexParser reply ──► ControlInstance.setValue ──► pending.remove + broadcast
    │
    ▼  (all responses received or timed out)
"Rehydrated"  ──►  UI shows current state

DeviceLivenessMonitor (parallel)
    │  periodic ping
    ◄── no MIDI reply within threshold
    │
    ▼
MidiIOManager closed ──► re-enter discovery
```
