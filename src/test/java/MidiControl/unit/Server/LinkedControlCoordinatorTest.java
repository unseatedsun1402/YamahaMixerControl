package MidiControl.unit.Server;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.Routing.OutputRequestSender;
import MidiControl.Server.LinkedControlCoordinator;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.SysexUtils.SysexParser;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class LinkedControlCoordinatorTest {

  @Test
  void pairsRequestTheAdjacentChannelForEveryCanonicalParameter() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kInputPair.kPair.0").updateValue(1);
      find(registry, "kInputEQ.kEQLowG.0").updateValue(100);

      assertEquals(
          "kInputEQ.kEQLowG.1", output.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void faderMembershipUnionsOverlapping01v96iGroups() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kInputGroup.kInGroupFader1.0").updateValue(1);
      find(registry, "kInputGroup.kInGroupFader1.2").updateValue(1);
      find(registry, "kInputGroup.kInGroupFader2.0").updateValue(1);
      find(registry, "kInputGroup.kInGroupFader2.3").updateValue(1);

      find(registry, "kInputFader.kFader.0").updateValue(600);

      await().atMost(Duration.ofSeconds(1)).until(() -> output.requests.size() == 2);
      assertEquals(
          List.of("kInputFader.kFader.2", "kInputFader.kFader.3"),
          output.requests.stream().sorted().toList());
    } finally {
      coordinator.close();
    }
  }

  @Test
  void m7clStereoFadersDoNotRequestAdjacentStereoPeers() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/m7cl_sysex_mappings.json", "YAMAHA_M7CL");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kStereoPair.kPair.1").updateValue(1);
      find(registry, "kStereoFader.kFader.1").updateValue(600);

      assertNull(output.requests.poll(100, TimeUnit.MILLISECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void m7clEqLinksHonorNumberedAssignmentAndGlobalEnableMask() throws Exception {
    CanonicalRegistry registry = registry("MidiControl/m7cl_sysex_mappings.json", "YAMAHA_M7CL");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kInputEQLink.kLink.0").updateValue(2);
      find(registry, "kInputEQLink.kLink.3").updateValue(2);
      find(registry, "kSceneInputLink.kLinkEnableEQ.0").updateValue(2);

      find(registry, "kInputEQ.kEQ1G.0").updateValue(12);

      assertEquals(
          "kInputEQ.kEQ1G.3", output.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void disabledM7clLinkMaskDoesNotGenerateRequests() throws Exception {
    CanonicalRegistry registry = registry("MidiControl/m7cl_sysex_mappings.json", "YAMAHA_M7CL");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kInputEQLink.kLink.0").updateValue(1);
      find(registry, "kInputEQLink.kLink.2").updateValue(1);
      find(registry, "kInputEQ.kEQ1G.0").updateValue(12);

      assertNull(output.requests.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void outputGroupMembershipUsesTheMatchingBusDomain() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kBusOutGroup.kBusGroupFader1.0").updateValue(1);
      find(registry, "kBusOutGroup.kBusGroupFader1.4").updateValue(1);
      find(registry, "kBusFader.kFader.0").updateValue(700);

      assertEquals(
          "kBusFader.kFader.4", output.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void linkedResponseDoesNotReciprocateAndRequestsAreCoalesced() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      find(registry, "kInputPair.kPair.0").updateValue(1);
      ControlInstance source = find(registry, "kInputFader.kFader.0");
      ControlInstance peer = find(registry, "kInputFader.kFader.1");

      source.updateValue(500);
      source.updateValue(501);

      assertEquals(
          "kInputFader.kFader.1", output.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS));
      peer.updateValue(501);
      assertNull(output.requests.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS));
    } finally {
      coordinator.close();
    }
  }

  @Test
  void registryReplacementCancelsQueuedRequestsAndOldListeners() throws Exception {
    CanonicalRegistry oldRegistry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    CanonicalRegistry newRegistry = registry("MidiControl/m7cl_sysex_mappings.json", "YAMAHA_M7CL");
    RecordingOutput output = new RecordingOutput();
    ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    LinkedControlCoordinator coordinator =
        new LinkedControlCoordinator(output, oldRegistry, scheduler, Duration.ofMillis(200));

    try {
      find(oldRegistry, "kInputPair.kPair.0").updateValue(1);
      find(oldRegistry, "kInputFader.kFader.0").updateValue(500);

      coordinator.setRegistry(newRegistry);
      find(oldRegistry, "kInputFader.kFader.0").updateValue(501);

      assertNull(output.requests.poll(350, TimeUnit.MILLISECONDS));
    } finally {
      coordinator.close();
      scheduler.shutdownNow();
    }
  }

  @Test
  void sameRegistryReloadDetachesOldInstancesAndAttachesFreshInstances() throws Exception {
    CanonicalRegistry registry =
        registry("MidiControl/01v96i_sysex_mappings.json", "YAMAHA_01V96I");
    RecordingOutput output = new RecordingOutput();
    LinkedControlCoordinator coordinator = new LinkedControlCoordinator(output, registry);

    try {
      List<SysexMapping> mappings =
          SysexMappingLoader.loadMappingsFromResource("MidiControl/01v96i_sysex_mappings.json");
      registry.reloadMappings(mappings, new SysexParser(mappings), "YAMAHA_01V96I");
      coordinator.setRegistry(registry);

      find(registry, "kInputPair.kPair.0").updateValue(1);
      find(registry, "kInputEQ.kEQLowG.0").updateValue(100);

      assertEquals("kInputEQ.kEQLowG.1", output.requests.poll(1, TimeUnit.SECONDS));
    } finally {
      coordinator.close();
    }
  }

  private static CanonicalRegistry registry(String resource, String deskType) {
    List<SysexMapping> mappings = SysexMappingLoader.loadMappingsFromResource(resource);
    CanonicalRegistry registry = new CanonicalRegistry(mappings, new SysexParser(mappings));
    registry.setDeskType(deskType);
    return registry;
  }

  private static ControlInstance find(CanonicalRegistry registry, String canonicalId) {
    ControlInstance instance = registry.resolveCanonicalId(canonicalId);
    if (instance == null) {
      throw new IllegalArgumentException("Missing test control: " + canonicalId);
    }
    return instance;
  }

  private static final class RecordingOutput implements OutputRequestSender {
    private final BlockingQueue<String> requests = new LinkedBlockingQueue<>();

    @Override
    public void applyRequest(String canonicalId) {
      requests.add(canonicalId);
    }

    @Override
    public void send(byte[] message) {}
  }
}
