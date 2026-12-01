# Flow 3: Hardware → UI (desk-initiated updates)

Path of a fader move on the physical desk up to the browser.

## 1. MIDI ingress

`MidiIOManager` (`MidiControl/MidiDeviceManager/`) wraps the
`javax.sound.midi` transmitter/receiver pair (real desk, or the
`O1V96iSimulatorMidiDevice` / `M7CLSimulatorMidiDevice` simulators used for
testing and demos). Incoming `MidiMessage`s land in `MidiServer`'s
`inputBuffer` (`ConcurrentLinkedQueue`), which `MidiProcessingLoop` drains.

## 2. Decode

- **NRPN streams** — `HardwareInputHandler` feeds bytes through `NrpnParser`
  and resolves the `msb:lsb` key via `NrpnRegistry` to a `ControlInstance`.
- **SysEx** — `SysexParser` (assisted by the native resolver
  `SysexUtils/NativeSysex`, `resolve.cpp`, and `SysexRegistry`) parses the
  parameter block into a canonical ID + value.
- **Channel names** — `ChannelNameAssembler` / `ChannelNameCodec`
  (Packed32/PerByte codecs) rebuild desk channel names from name SysEx.
- **Meters** — `MeterSimpleParser` + the native `MeterTools`
  (`MeterUtils/meter_tools.cpp`) convert Yamaha 7-bit meter blocks into UI
  values; `MeterStream`/`MeterBroadcaster` push them to subscribers.

## 3. Canonical update

The decode step ends with a `ControlInstance.setValue(...)`, which fires the
instance's `ControlListener`s. Control listeners are the event bus of the
system — `CanonicalRegistry.attachBroadcastListeners()` set them up at build
time, and `RehydrationManager` also listens to complete pending
request/response transactions.

## 4. Broadcast to clients

`GuiBroadcastListener` (implemented by `WebSocketGuiBroadcaster`) turns the
update into a `ControlUpdateDTO`, `SubscriptionManager` decides which
connected sessions have subscribed to the owning context, and
`WebSocketEndpoint` writes the JSON frame to each live
`jakarta.websocket.Session`. Server-level events (errors, desk status) go out
the same way as `ServerEvent`/`NotifyClients` via `ServerEventPublisher`.

## 5. Client apply

The browser's `applyControlUpdate()` in `control-renderer.js` (and
`updateStrip()` / EQ / matrix equivalents) maps the canonical ID to the
rendered widget and updates its value — no full model rebuild.

```
Desk/Simulator ──MIDI──► MidiIOManager ──► inputBuffer ──► MidiProcessingLoop
   ──► NrpnParser/NrpnRegistry  ─┐
   ──► SysexParser/NativeSysex ──┼─► ControlInstance.setValue ──► ControlListeners
   ──► ChannelNameAssembler ─────┘            │
        └─ MeterTools/MeterSimpleParser ─► MeterBroadcaster
                                              ▼
                        WebSocketGuiBroadcaster ──► SubscriptionManager
                                              ──► WebSocketEndpoint ──► browser
```
