# Graph Report - YamahaMixerControl  (2026-12-01)

## Corpus Check
- cluster-only mode — file stats not available

## Summary
- 3739 nodes · 11872 edges · 169 communities (85 shown, 84 thin omitted)
- Extraction: 87% EXTRACTED · 13% INFERRED · 0% AMBIGUOUS · INFERRED: 1506 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `fe2cd02f`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- ReceiverWrapper
- ServerSettings
- NrpnLearnMain
- ControlGroup
- MidiIOManager
- json
- assertequals
- PerByteCodec
- MockHttpServletRequest
- SysexParser
- list
- Authenticate
- ControlInstance.java
- javax.sound.midi.Receiver
- ControlInstance
- .getGroup
- com.google.gson.JsonObject
- ContextDiscoveryEngine
- MidiServer
- OutputContextDiscoverer
- SysexMapping
- FakeSession
- MockServletContext
- WebSocketEndpoint.java
- ControlType
- java.util.logging.Logger
- org.junit.jupiter.api.Test
- .resolve
- MockHttpServletResponse
- BankFilter
- RehydrationManager
- settings.js
- with
- Override
- .getSubcontrols
- MockCanonicalRegistry
- WebSocketEndpoint
- Context
- TelemetryData
- RehydrationManagerTest
- .getSysex
- CanonicalRegistry
- DeskDiscovery
- meter_tools.cpp
- .getId
- M7CLSimulatorMidiDevice
- org.junit.jupiter.api.Tag
- ControlSchema
- MidiSendEngine
- MidiDeviceService
- control-renderer.js
- WebSocketClient
- channel-detail-visualizations.js
- LocalServiceDiscoveryTest.java
- MidiControlApplication.java
- O1V96iSimulatorMidiDevice
- NrpnMapping
- UiBankFactory
- ServerRouterTest
- .send
- MeterTools
- .buildInputChannelDetail
- ViewControl
- SysexRegistry
- .FunctionalDiscoveryTest
- channel-detail-renderer.js
- MidiTelemetry
- HardwareOutputRouter
- MidiInput
- jakarta.servlet.http.HttpServletResponse
- SubscriptionManager
- steps
- Override
- InputChannelSendsOnFaderViewBuilder
- SystemControlsViewBuilder
- MidiDeviceUtils
- SystemTelemetry
- StateRehydrationService
- M7clNameSysexLearnRawMain
- PasswordManager
- BusContextDiscoverer
- UiModelDTO
- MockMidiDevice
- ServerRouter.java
- SendSysexToWebSocketTest.java
- steps
- .closedOrReplacedInputDoesNotKeepDeskAlive
- MeterSource
- .runScenario
- RehydrationListener
- eq.js
- ServerShutdown
- MockMidiOut
- MeterCategory
- MeterSimpleParser
- NrpnRegistry
- MockMidiIOManager
- RemoteEndpoint.Basic
- DeviceLivenessMonitor
- ChannelSource
- pr.yml
- jakarta.servlet.ServletContext
- EmbeddedPatchEndpointsTest
- CoalesceEngine
- installAuthentication
- .load
- StartupFailureMessage
- MidiServerListener
- .discover
- ModelNumbers
- MeterDTO
- renderKnob
- SocketMessages
- run-strip-pool.mjs
- patch-matrix.js
- WebSocketPeerAddressRegistry
- SetSystemPasswordServletTest.java
- InputChannelStripViewBuilder
- decode-m7xl-text.py
- strip-renderer.js
- SysexRegistryTest
- NameContextDiscoverer
- .running
- MidiOutput
- .set
- ConfigDirectoryTest.java
- MappingFiles
- NRPNDispatchTarget
- MeterBatchSerializerTest.java
- MockReceiver
- .dumpBuiltMessagesForValue
- ColoredMessageConverter.java
- FakeSendEngine
- MidiIngressListener
- Info
- OutputRequestSender
- DeskStatusWidget
- Override
- .loadDestinations
- MeterStream
- Classification
- ServerRequestHandler
- TelemetryListener.java
- TestFileUtils
- ChannelNameCodec
- jakarta.websocket.SendHandler
- mido
- fail-fast.sh script
- MeterUtils/build-x64_x86-windows.sh
- build-amd64-linux.sh
- SysexUtils/build-x64_x86-windows.sh
- .onMeterUpdates
- fail-fast-fix.sh script
- ChannelPatchDefault.java
- CanonicalUpdateTest.java
- GuiInputHandlerTest.java
- UiBankFactoryTest.java

## God Nodes (most connected - your core abstractions)
1. `CanonicalRegistry` - 241 edges
2. `ControlInstance` - 198 edges
3. `SysexMapping` - 126 edges
4. `SysexParser` - 113 edges
5. `Context` - 105 edges
6. `MidiServer` - 95 edges
7. `ViewControl` - 87 edges
8. `RehydrationManager` - 82 edges
9. `FakeSession` - 80 edges
10. `MockHttpServletRequest` - 75 edges

## Surprising Connections (you probably didn't know these)
- `MidiServer` --references--> `UiModelFactory`  [EXTRACTED]
  src/main/java/MidiControl/Server/MidiServer.java → src/main/java/MidiControl/UserInterface/UiModelFactory.java
- `UiModelFactory` --references--> `ViewBuilder`  [EXTRACTED]
  src/main/java/MidiControl/UserInterface/UiModelFactory.java → src/main/java/MidiControl/ContextModel/ViewBuilder.java
- `UiModelFactory` --references--> `CanonicalRegistry`  [EXTRACTED]
  src/main/java/MidiControl/UserInterface/UiModelFactory.java → src/main/java/MidiControl/Controls/CanonicalRegistry.java
- `UiModelFactory` --references--> `DTOMapper`  [EXTRACTED]
  src/main/java/MidiControl/UserInterface/UiModelFactory.java → src/main/java/MidiControl/UserInterface/DTO/DTOMapper.java
- `MockUiModelFactory` --inherits--> `UiModelFactory`  [EXTRACTED]
  src/test/java/MidiControl/Mocks/MockUiModelFactory.java → src/main/java/MidiControl/UserInterface/UiModelFactory.java

## Import Cycles
- None detected.

## Communities (169 total, 84 thin omitted)

### Community 0 - "ReceiverWrapper"
Cohesion: 0.05
Nodes (10): InputWrapper, ReceiverWrapper, Receiver, ReceiverWrapperTest, MockMidiDevice, MockReceiver, TransmitterWrapperTest, MockMidiDevice (+2 more)

### Community 1 - "ServerSettings"
Cohesion: 0.06
Nodes (7): ServerSettings, Settings, GetServerIP, GetServerIPTest, CapturingResponse, SettingsTest, MappingFilesTest

### Community 2 - "NrpnLearnMain"
Cohesion: 0.06
Nodes (15): M7clNrpnHardwareLearnTestMain, CaptureReceiver, Cc, Learned, NrpnLearnMain, CaptureReceiver, Cc, ChannelState (+7 more)

### Community 3 - "ControlGroup"
Cohesion: 0.07
Nodes (17): ContextType, BANK, BUS, CHANNEL, DCA, MATRIX, MIX, MONITOR (+9 more)

### Community 4 - "MidiIOManager"
Cohesion: 0.06
Nodes (13): MidiInputReceiver, MidiIOManager, MidiOutput, TransportMode, CC, NRPN, SYSEX, Format (+5 more)

### Community 5 - "json"
Cohesion: 0.05
Nodes (29): generate_block(), main(), mappings_from_report(), proposed_addresses(), reference_names(), sysex_controls(), build_mapping(), generate_block() (+21 more)

### Community 6 - "assertequals"
Cohesion: 0.05
Nodes (4): MappingFiles, YAMAHA_01V96I, YAMAHA_M7CL, ConfigDirectoryProvider

### Community 7 - "PerByteCodec"
Cohesion: 0.05
Nodes (10): ChannelNameBroadcaster, ChannelNameListener, ChannelNameCodec, M7clNameCodec, EncodedName, Packed32Codec, PerByteCodec, Packed32CodecTest (+2 more)

### Community 9 - "SysexParser"
Cohesion: 0.13
Nodes (10): TypeToken<List<SysexMapping>>, SysexParser, ChannelNameAssembler, DcaContextDiscovererTest, NameDiscoveryTest, SendSysexChangeTest, NameAssemblerFunctional01V96iTest, NameAssemblerFunctionalm7clTest (+2 more)

### Community 10 - "list"
Cohesion: 0.11
Nodes (3): NrpnMappingLoader, SysexMappingLoader, FakeSysexMapping

### Community 11 - "Authenticate"
Cohesion: 0.08
Nodes (10): Authenticate, AuthenticationResult, Role, ADMIN, GUEST, OPERATOR, CredentialStore, Credential (+2 more)

### Community 12 - "ControlInstance.java"
Cohesion: 0.09
Nodes (11): CanonicalInputEvent, Type, CC, NRPN, SYSEX, NrpnMessage, NrpnParser, MidiTestUtils (+3 more)

### Community 13 - "javax.sound.midi.Receiver"
Cohesion: 0.09
Nodes (5): MidiDeviceDTO, MeterUpdateListener, MockTransmitter, O1V96iSimulatorMidiDeviceTest, Simulator

### Community 14 - "ControlInstance"
Cohesion: 0.06
Nodes (7): ControlInstance, ControlListener, SourceAllInstances, ProbeCallback, ControlUpdateDTO, ControlInstanceTest, ControlListener

### Community 15 - ".getGroup"
Cohesion: 0.08
Nodes (8): ChannelContextDiscoverer, ContextDiscoverer, MonitorContextDiscoverer, MuteContextDiscoverer, probeSysex, CanonicalMappingTest, CanonicalRegistryTest, GuiBroadcastListenerTest

### Community 16 - "com.google.gson.JsonObject"
Cohesion: 0.13
Nodes (5): ServerEvents, ServerResponses, ServerRouter, ServerRouterEnvelopeTest, CapturingOutputRouter

### Community 17 - "ContextDiscoveryEngine"
Cohesion: 0.10
Nodes (7): ContextDiscoveryEngine, ViewRegistry, UiContextIndex, UiModelFactory, SystemControlsViewBuilderTest, DynamicUiInputModelTest, DynamicUiModelTestForAuxMix

### Community 18 - "MidiServer"
Cohesion: 0.11
Nodes (5): MidiServer, MidiServerSysexTest, MidiServerTest, MidiDebugMain, MidiServerTest

### Community 19 - "OutputContextDiscoverer"
Cohesion: 0.07
Nodes (20): OutputContextDiscoverer, OutputFamily, YAMAHA_01V96I, AUXINSERT, BUSINSERT, DIGITAL2TR, DIRECT, GEQ (+12 more)

### Community 23 - "WebSocketEndpoint.java"
Cohesion: 0.11
Nodes (11): EventObject, NotifyClients, ServerEvent, ServerEventLevel, ERROR, INFO, WARN, ServerEventPublisher (+3 more)

### Community 24 - "ControlType"
Cohesion: 0.09
Nodes (18): ControlType, BUTTON, DATA, FADER, KNOB, LABEL, METER, MOMENTARY (+10 more)

### Community 25 - "java.util.logging.Logger"
Cohesion: 0.09
Nodes (8): ChannelMapLoader, HardwareInputHandler, MidiProcessingLoop, NativeLoader, CanonicalContextResolver, GuiBroadcaster, GuiBroadcastListener, MeterBroadcaster

### Community 26 - "org.junit.jupiter.api.Test"
Cohesion: 0.09
Nodes (7): TypeToken<List<SysexMapping>>, MidiDeviceUtilsTest, NrpnMappingLoaderTest, ServerRequestTest, SysexMappingLoaderTest, SysexParserInitTest, SysexParserNoMappingsTest

### Community 27 - ".resolve"
Cohesion: 0.10
Nodes (3): ServerToHardwareTest, TestContext, ControlInstanceTest

### Community 29 - "BankFilter"
Cohesion: 0.18
Nodes (5): BankCatalog, BankContext, BankFilter, BankContextTest, ContextDiscoveryTest

### Community 30 - "RehydrationManager"
Cohesion: 0.09
Nodes (3): RehydrationManager, MeterSelection, RehydrationTelemetry

### Community 31 - "settings.js"
Cohesion: 0.07
Nodes (28): appendTelemetryLog(), applyServerInterfaceSelection(), deskStatusWidget, handleRegistryChanged(), handleServerEvent(), loadServerInterfaceOptions(), monitorControls, normalizedHostname (+20 more)

### Community 32 - "with"
Cohesion: 0.07
Nodes (33): concurrency, cancel-in-progress, group, name, needs, runs-on, steps, jobs (+25 more)

### Community 34 - ".getSubcontrols"
Cohesion: 0.13
Nodes (6): DcaContextDiscoverer, MixAuxBusViewBuilder, ChannelContextDiscovererTest, DcaContextDiscovererTest, InputChannelStripViewBuilderTest, MixAuxBusViewBuilderTest

### Community 35 - "MockCanonicalRegistry"
Cohesion: 0.14
Nodes (4): ControlFactory, MockCanonicalRegistry, ChannelNameAssemblerTriggerTest, NameAssemblerTest

### Community 36 - "WebSocketEndpoint"
Cohesion: 0.11
Nodes (4): WebSocketEndpoint, ConnectionState, OutboundDeliveryState, TestSocket

### Community 37 - "Context"
Cohesion: 0.18
Nodes (5): Context, ContextFilter, ContextResolver, LayoutPresets, ContextTest

### Community 39 - "RehydrationManagerTest"
Cohesion: 0.15
Nodes (7): RehydrationManagerTest, CappedImmediateScheduler, FakeListener, FakeOutputRouter, NoOpScheduler, MockCanonicalRegistry, MockCanonicalRegistry

### Community 41 - "CanonicalRegistry"
Cohesion: 0.11
Nodes (3): CanonicalRegistry, RegistryReloadListener, ContextFactoryTest

### Community 42 - "DeskDiscovery"
Cohesion: 0.16
Nodes (4): DeskDiscovery, DeskDiscoveryResult, MockRehydrationManager, DeskDiscoveryTest

### Community 43 - "meter_tools.cpp"
Cohesion: 0.10
Nodes (7): db7_to_centi(), Java_MidiControl_UserInterface_Meter_MeterTools_convertBlock(), Java_MidiControl_UserInterface_Meter_MeterTools_convertSingle(), normalise14(), raw14_from_two7(), Java_MidiControl_SysexUtils_NativeSysex_resolve(), Java_MidiControl_SysexUtils_NativeSysex_updateMappings()

### Community 45 - "M7CLSimulatorMidiDevice"
Cohesion: 0.14
Nodes (4): M7CLSimulatorMidiDevice, DeviceReceiver, DeviceTransmitter, MeterRequest

### Community 47 - "ControlSchema"
Cohesion: 0.13
Nodes (7): ControlSchema, NavigationCategory, NavigationContextFactory, NavigationItem, NavigationModel, ControlSchemaTest, DynamicNavigationModelTest

### Community 49 - "MidiDeviceService"
Cohesion: 0.13
Nodes (6): MidiDeviceProvider, MidiDeviceService, DeviceInfoDTO, SystemMidiDeviceProvider, MidiDeviceServiceTest, MockMidiDeviceProvider

### Community 50 - "control-renderer.js"
Cohesion: 0.20
Nodes (18): renderControl(), applyControlUpdate(), updateControlValue(), canonicalIdFor(), classifyControl(), renderButton(), updateButton(), isPhoneLandscape() (+10 more)

### Community 52 - "channel-detail-visualizations.js"
Cohesion: 0.18
Nodes (27): addDynamicsGraphs(), addEqResponseGraph(), addText(), attachChannelDetailVisualizations(), biquadGainDb(), circle(), COMPRESSOR_RATIOS, controlValue() (+19 more)

### Community 54 - "MidiControlApplication.java"
Cohesion: 0.14
Nodes (3): SourceMapServlet, ErrorResponse, MidiControlApplication

### Community 55 - "O1V96iSimulatorMidiDevice"
Cohesion: 0.14
Nodes (3): O1V96iSimulatorMidiDevice, Receiver, Transmitter

### Community 57 - "UiBankFactory"
Cohesion: 0.19
Nodes (5): UiBankFactory, WebSocketEndpointTest, CapturingServerRouter, MinimalUiModelService, WsTestServer

### Community 58 - "ServerRouterTest"
Cohesion: 0.18
Nodes (5): MockSubscriptionManager, ServerRouterTest, Env, MockUiModelService, TrackingRehydrationManager

### Community 62 - "ViewControl"
Cohesion: 0.22
Nodes (4): ViewControl, EQ, Layout, UiModel

### Community 63 - "SysexRegistry"
Cohesion: 0.16
Nodes (4): NativeSysex, SysexRegistry, ResolveSysexTest, SysexParserTest

### Community 64 - ".FunctionalDiscoveryTest"
Cohesion: 0.12
Nodes (4): DiscoveryTest, OutputRequestSender, SimulatedDeskReceiver, TestMidiDeviceInfo

### Community 65 - "channel-detail-renderer.js"
Cohesion: 0.15
Nodes (16): COLUMN_GROUPS, enhanceCompositeWidgets(), renderChannelDetail(), renderSends(), SECTION_ORDER, SECTION_TITLES, enhanceCompositeWidgets(), getRenderedStrip() (+8 more)

### Community 66 - "MidiTelemetry"
Cohesion: 0.19
Nodes (3): MidiTelemetry, TelemetryListener, MidiTelemetryTest

### Community 67 - "HardwareOutputRouter"
Cohesion: 0.14
Nodes (3): GuiInputHandler, HardwareOutputRouter, GuiToHardwareChangeTest

### Community 69 - "jakarta.servlet.http.HttpServletResponse"
Cohesion: 0.16
Nodes (4): DestinationMapServlet, ErrorResponse, WebSocketPeerAddressFilter, SetSystemPasswordServlet

### Community 70 - "SubscriptionManager"
Cohesion: 0.18
Nodes (3): SubscriptionManager, WebSocketGuiBroadcaster, SubscriptionManagerBasicTest

### Community 71 - "steps"
Cohesion: 0.10
Nodes (19): runs-on, steps, GITHUB_TOKEN, jobs, create-tag, name, on, push (+11 more)

### Community 73 - "Override"
Cohesion: 0.12
Nodes (3): NrpnMapping, SysexMapping, MockIOManager

### Community 76 - "MidiDeviceUtils"
Cohesion: 0.16
Nodes (3): MidiDeviceUtils, DeviceInfo, M7CLSimulatorMidiDeviceTest

### Community 77 - "SystemTelemetry"
Cohesion: 0.14
Nodes (5): ThroughputProfile, FAST_RTP, FAST_USB, SAFE_DIN, SystemTelemetry

### Community 80 - "PasswordManager"
Cohesion: 0.22
Nodes (6): PasswordManager, PasswordCheckResult, FAILURE, FILE_DOES_NOT_EXIST, SUCCESS, PasswordManagerTest

### Community 81 - "BusContextDiscoverer"
Cohesion: 0.18
Nodes (8): BusContextDiscoverer, BusFamily, AUX, BUS, MATRIX, MIX, STEREO, BusContextDiscovererTest

### Community 82 - "UiModelDTO"
Cohesion: 0.15
Nodes (4): UiModelDTO, UiModelService, MockUiModelFactory, MinimalUiModelService

### Community 84 - "ServerRouter.java"
Cohesion: 0.20
Nodes (4): ServerRequest, ServerRequestParser, Incoming, ServerRequestParserTest

### Community 86 - "steps"
Cohesion: 0.11
Nodes (17): runs-on, steps, jobs, create-tag, name, on, push, permissions (+9 more)

### Community 87 - ".closedOrReplacedInputDoesNotKeepDeskAlive"
Cohesion: 0.26
Nodes (4): DeviceLivenessMonitorTest, FakeDiscovery, FakeInput, FakeIo

### Community 88 - "MeterSource"
Cohesion: 0.12
Nodes (14): MeterSource, ALL, ALL_POINT, CHANNEL, COMP_GR, COMP_OUT, EQ_OUT, GATE_GR (+6 more)

### Community 89 - ".runScenario"
Cohesion: 0.18
Nodes (3): MidiSendEngineStressTest, CountingMidiOutput, MidiDevice.Info

### Community 91 - "eq.js"
Cohesion: 0.22
Nodes (14): doubleTapReset(), applyPreset(), BAND_LABELS, createEQWidget(), EQ_PRESETS, frequencyToControlValue(), normalizedToControlValue(), readRangeValue() (+6 more)

### Community 92 - "ServerShutdown"
Cohesion: 0.21
Nodes (4): ServerShutdown, ServerStatusWindow, WindowAdapter, ServerShutdownTest

### Community 93 - "MockMidiOut"
Cohesion: 0.40
Nodes (3): OutputRouterTest, MockMidiOut, MockRegistry

### Community 94 - "MeterCategory"
Cohesion: 0.14
Nodes (10): MeterCategory, AUX, BUS, DISABLE, EFFECT, INPUT, MONITOR, SIGMA_CLIP (+2 more)

### Community 95 - "MeterSimpleParser"
Cohesion: 0.25
Nodes (3): MeterSimpleParser, MeterRange, MeterSimpleParserTest

### Community 100 - "DeviceLivenessMonitor"
Cohesion: 0.23
Nodes (3): DeskProvider, DeviceLivenessMonitor, LivenessCheckTask

### Community 101 - "ChannelSource"
Cohesion: 0.16
Nodes (5): TypeToken<List<ChannelSource>>, ChannelSource, OutputSourceMapLoader, DTOMapper, ViewControlDTO

### Community 103 - "pr.yml"
Cohesion: 0.15
Nodes (12): jobs, validate-source, name, on, pull_request, permissions, contents, branches (+4 more)

### Community 106 - "CoalesceEngine"
Cohesion: 0.17
Nodes (6): CoalesceEngine, DeskProfile, UNKNOWN, YAMAHA_01V96I, YAMAHA_M7CL, ConfigChangeListener

### Community 107 - "installAuthentication"
Cohesion: 0.27
Nodes (9): createElement(), installAuthentication(), sendProof(), buildBearerToken(), hashPassword(), INITIAL_HASH, rotateRight(), ROUND_CONSTANTS (+1 more)

### Community 111 - ".discover"
Cohesion: 0.29
Nodes (3): MatrixContextDiscoverer, BusInfo, MixMapping

### Community 112 - "ModelNumbers"
Cohesion: 0.21
Nodes (4): ModelNumbers, YAMAHA_01V96I, YAMAHA_M7CL, ModelNumbersTest

### Community 114 - "renderKnob"
Cohesion: 0.35
Nodes (10): clamp(), valueToAngle(), renderKnob(), endDrag(), fromUiValue(), onDrag(), toUiValue(), updateKnobVisual() (+2 more)

### Community 117 - "run-strip-pool.mjs"
Cohesion: 0.18
Nodes (3): mimeTypes, root, server

### Community 118 - "patch-matrix.js"
Cohesion: 0.35
Nodes (9): attachCanvasEvents(), attachUpdateListeners(), createMacroButton(), drawMatrix(), loadPatchMatrixCss(), renderHiddenPatchControls(), renderPatchMatrixOverlay(), snapshotPatchState() (+1 more)

### Community 119 - "WebSocketPeerAddressRegistry"
Cohesion: 0.29
Nodes (3): WebSocketPeerAddressRegistry, PeerAddress, WebSocketPeerAddressRegistryTest

### Community 123 - "decode-m7xl-text.py"
Cohesion: 0.47
Nodes (9): bytes_to_hex(), decode_m7cl_chunk(), decode_m7cl_name(), decode_sysex_pair(), encode_m7cl_chunk(), hex_to_bytes(), main(), tail5_from_sysex_hex() (+1 more)

### Community 124 - "strip-renderer.js"
Cohesion: 0.36
Nodes (8): setStripContexts(), createStripElement(), updateStrip(), createFifteenSegmentMeter(), createLedMeter(), createSevenSegmentMeter(), normaliseRawValue(), throttle()

### Community 131 - "MappingFiles"
Cohesion: 0.29
Nodes (3): MappingFiles, YAMAHA_01V96I, YAMAHA_M7CL

### Community 148 - "Classification"
Cohesion: 0.50
Nodes (4): Classification, ERROR, EVENT, RESPONSE

## Knowledge Gaps
- **101 isolated node(s):** `UNKNOWN`, `YAMAHA_01V96I`, `YAMAHA_M7CL`, `ADMIN`, `GUEST` (+96 more)
  These have ≤1 connection - possible missing edges. (Counts symbols only; 518 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **84 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `CanonicalRegistry` connect `CanonicalRegistry` to `NrpnLearnMain`, `ControlGroup`, `MidiIOManager`, `PerByteCodec`, `SysexParser`, `list`, `ControlInstance.java`, `ControlInstance`, `.getGroup`, `com.google.gson.JsonObject`, `ContextDiscoveryEngine`, `MidiServer`, `OutputContextDiscoverer`, `SysexMapping`, `ControlType`, `java.util.logging.Logger`, `org.junit.jupiter.api.Test`, `.resolve`, `BankFilter`, `RehydrationManager`, `.getSubcontrols`, `MockCanonicalRegistry`, `Context`, `.getSysex`, `DeskDiscovery`, `.getId`, `ControlSchema`, `UiBankFactory`, `ServerRouterTest`, `.buildInputChannelDetail`, `HardwareOutputRouter`, `InputChannelSendsOnFaderViewBuilder`, `SystemControlsViewBuilder`, `BusContextDiscoverer`, `UiModelDTO`, `ServerRouter.java`, `SendSysexToWebSocketTest.java`, `MockMidiOut`, `DeviceLivenessMonitor`, `.load`, `.discover`, `InputChannelStripViewBuilder`, `NameContextDiscoverer`?**
  _High betweenness centrality (0.084) - this node is a cross-community bridge._
- **What connects `UNKNOWN`, `YAMAHA_01V96I`, `YAMAHA_M7CL` to the rest of the system?**
  _101 weakly-connected nodes found - possible missing edges._
- **Should `ReceiverWrapper` be split into smaller, more focused modules?**
  _Cohesion score 0.053554040895813046 - nodes in this community are weakly interconnected._
- **Why does `ControlInstance` connect `ControlInstance` to `NrpnLearnMain`, `ControlGroup`, `MidiIOManager`, `assertequals`, `.dumpBuiltMessagesForValue`, `SysexParser`, `list`, `ControlInstance.java`, `javax.sound.midi.Receiver`, `.getGroup`, `SysexMapping`, `ControlType`, `java.util.logging.Logger`, `.resolve`, `.getSubcontrols`, `MockCanonicalRegistry`, `Context`, `RehydrationManagerTest`, `.getSysex`, `CanonicalRegistry`, `DeskDiscovery`, `NrpnMapping`, `.buildInputChannelDetail`, `ViewControl`, `.FunctionalDiscoveryTest`, `HardwareOutputRouter`, `Override`, `SystemControlsViewBuilder`, `ServerRouter.java`, `RehydrationListener`, `MockMidiOut`, `ChannelSource`, `.load`, `InputChannelStripViewBuilder`?**
  _High betweenness centrality (0.066) - this node is a cross-community bridge._
- **Should `ServerSettings` be split into smaller, more focused modules?**
  _Cohesion score 0.061458718992965566 - nodes in this community are weakly interconnected._
- **Why does `MockHttpServletRequest` connect `MockHttpServletRequest` to `MockHttpServletRequest.java`, `GetServerIPTest.java`, `jakarta.servlet.http.HttpServletResponse`, `MockServletContext`?**
  _High betweenness centrality (0.043) - this node is a cross-community bridge._
- **Should `NrpnLearnMain` be split into smaller, more focused modules?**
  _Cohesion score 0.0635814889336016 - nodes in this community are weakly interconnected._