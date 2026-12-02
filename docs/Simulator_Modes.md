# Simulator Testing Modes

Both the M7CL and 01V96i MIDI device simulators now support multiple simulation modes for comprehensive testing.

## Simulation Modes

### 1. METERS_ONLY (Default)
- Only meter stream responses are simulated
- Normal behavior: responds to meter requests with realistic-looking meter values
- Use for: basic integration testing, UI rendering verification

```java
M7CLSimulatorMidiDevice.setSimulationMode(SimulationMode.METERS_ONLY);
```

### 2. OPERATOR_ACTIONS
- Simulates realistic operator behavior: randomly moving faders, adjusting sends, toggling mutes
- Generates NRPN control change messages (~800ms intervals)
- Actions simulated:
  - Input channel faders (0-55 channels on M7CL, 0-40 on 01V96i)
  - Mix/output bus faders
  - Send levels
  - Mute toggles
- Use for: testing that UI updates properly reflect incoming control changes, verifying flow of operator actions through system

```java
M7CLSimulatorMidiDevice.setSimulationMode(SimulationMode.OPERATOR_ACTIONS);
```

**Example flow being tested:**
```
Operator moves fader on hardware
  ↓
Simulator sends NRPN message
  ↓
HardwareOutputRouter receives and routes update
  ↓
CanonicalRegistry updates control state
  ↓
UI Model generates delta
  ↓
WebSocket sends update to client
  ↓
Client UI reflects change alongside meter updates
```

### 3. REHYDRATION_PERFORMANCE_TEST
- Stress-tests the rehydration system by blasting meter requests (~200ms intervals)
- Simulates what happens when multiple streams or rapid reconnections occur
- Requests random meter categories and sources to exercise different code paths
- Use for: performance testing, ensuring rehydration handles high concurrency, measuring latency under load

```java
M7CLSimulatorMidiDevice.setSimulationMode(SimulationMode.REHYDRATION_PERFORMANCE_TEST);
```

**Example flow being tested:**
```
Server receives flood of rehydration requests
  ↓
MeterStream scheduler handles concurrent requests
  ↓
Simulator responds with meter data rapidly
  ↓
WebSocket sends rapid updates to client
  ↓
Measure: latency, CPU usage, memory footprint, dropped packets
```

## Usage in Tests

### Unit Tests
```java
@BeforeEach
void setup() {
    M7CLSimulatorMidiDevice.setSimulationMode(SimulationMode.OPERATOR_ACTIONS);
}

@Test
void testUIUpdatesFromOperatorActions() {
    // Simulator will now generate random NRPN control changes
    // Verify that your UI/server responds correctly
}
```

### Integration Tests
```java
public void testRehydrationUnderLoad() {
    M7CLSimulatorMidiDevice.setSimulationMode(SimulationMode.REHYDRATION_PERFORMANCE_TEST);
    
    long startTime = System.currentTimeMillis();
    // Run your test logic
    long elapsed = System.currentTimeMillis() - startTime;
    
    assertTrue(elapsed < 5000, "Rehydration should complete within 5 seconds");
}
```

### Manual Testing via SimulatorControlPanel
```java
// In a test runner or development harness
SimulatorControlPanel.setM7clMode(M7CLSimulatorMidiDevice.SimulationMode.OPERATOR_ACTIONS);
SimulatorControlPanel.setO1v96iMode(O1V96iSimulatorMidiDevice.SimulationMode.REHYDRATION_PERFORMANCE_TEST);
```

## M7CL Specifics

- **Channels**: 56 input channels (0-55)
- **Mix buses**: 16 (Mix 1-16)
- **Send buses**: 16
- **Categories**: 7 different meter categories
- **Fader range**: 0-127 (MIDI standard)

## 01V96i Specifics

- **Input channels**: 40 (varies by category: some 32, some 40)
- **Outputs**: 16 total (varies by category)
- **Aux sends**: 8
- **Categories**: 7 different meter categories
- **Meter values**: 14-bit (0-4367, encoded as 7-bit pairs)

## Performance Testing Checklist

When using REHYDRATION_PERFORMANCE_TEST mode, verify:

- [ ] No CPU spikes above 80%
- [ ] Memory stays under 500MB
- [ ] WebSocket connection remains stable
- [ ] No MIDI message drops
- [ ] Latency stays under 500ms for meter updates
- [ ] UI responsiveness acceptable
- [ ] CanonicalRegistry state remains consistent
- [ ] No race conditions in concurrent updates

## Troubleshooting

**Simulators not responding:**
- Ensure simulator device is opened: `device.open()`
- Check that receivers/transmitters are connected
- Verify mode was set before connecting

**Too many/few actions:**
- OPERATOR_ACTIONS: adjust scheduling interval in source (currently 800ms)
- REHYDRATION_PERFORMANCE_TEST: adjust interval or category randomness in source (currently 200ms)

**Memory growing unbounded:**
- Check that old MeterStreams are properly stopped
- Verify operatorSimulationTask is cancelled when switching modes
