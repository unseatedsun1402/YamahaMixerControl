# Flow 4: UI → Hardware (user-initiated changes)

Path of a user dragging a fader in the browser down to bytes on the MIDI cable.

## 1. WebSocket in

`WebSocketEndpoint` (`MidiControl/Routing/`) receives a text frame and hands it
to `ServerRouter` (`MidiControl/Server/`). `ServerRequestParser` (Gson) decodes
the `ServerRequest` envelope; `ServerEvents`/`ServerResponses` define the
reply/event shapes. Authentication applies before routing
(`Access/Authenticate`, `CredentialStore`, `PasswordManager`, roles
ADMIN/OPERATOR/GUEST; see also `SetSystemPasswordServlet`).

## 2. GuiInputHandler

`ServerRouter` forwards control-change requests to `GuiInputHandler`
(`MidiControl/ControlServer/`), which owns the input semantics (coalescing of
rapid UI updates, value clamping per control type) and delegates each
canonical change to `HardwareOutputRouter`.

## 3. HardwareOutputRouter

`MidiControl/Routing/HardwareOutputRouter.applyChange(canonicalId, newValue)`:

1. `registry.resolveCanonicalId(canonicalId)` — look up the `ControlInstance`
   in `CanonicalRegistry`'s ID index.
2. Read the transport mode from `MidiIOManager` (`TransportMode.NRPN` / `SYSEX`):
   - if the instance has an attached `NrpnMapping`, `sendNrpn()` builds the
     NRPN change sequence via `ci.buildNrpnChange(newValue)`;
   - otherwise `sendSysex()` builds the desk-specific parameter message with
     `ci.getSysex().buildChangeMessage(newValue, ci.getIndex())`
     (template comes from the `SysexMapping`).
3. `ioManager.sendAsync(msg)` — `MidiSendEngine`/`CoalesceEngine` pace and
   deduplicate the outgoing stream (`SystemTelemetry` profiles FAST_USB,
   FAST_RTP, SAFE_DIN) toward the desk.

`applyRequest(canonicalId)` is the reverse query: it always sends a SysEx
parameter request (`buildRequestMessage`) — this is what `RehydrationManager`
uses to poll the desk (Flow 5).

## 4. Feedback loop

The applied change also updates the local `ControlInstance`, so a desk echo of
the same change is recognized, and other subscribed clients receive the
`ControlUpdateDTO` broadcast immediately (same path as Flow 3, step 4) without
waiting for a desk round-trip.

```
browser ──JSON──► WebSocketEndpoint ──► ServerRouter (ServerRequestParser, auth)
   ──► GuiInputHandler ──► HardwareOutputRouter.applyChange
        ├─ ci.buildNrpnChange(v)  ─► NRPN bytes ┐
        └─ ci.getSysex().buildChangeMessage(v) ─► SysEx bytes ┴─► MidiIOManager.sendAsync ──► desk
```

## Key invariant

The UI never addresses NRPN numbers or SysEx templates directly. The canonical
ID (`group.sub.index`) is the only contract between frontend and backend; the
registry decides per instance which wire format to use. That is why
`CanonicalRegistry` and `ControlInstance` are the two most connected nodes in
the dependency graph.
