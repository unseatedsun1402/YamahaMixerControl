package MidiControl.Server;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.Controls.ControlListener;
import MidiControl.Routing.OutputRequestSender;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

public class LinkedControlCoordinator implements AutoCloseable {

  private static final Logger logger = Logger.getLogger(LinkedControlCoordinator.class.getName());
  private static final Duration DEFAULT_REQUEST_DELAY = Duration.ofMillis(20);
  private static final Duration RESPONSE_SUPPRESSION = Duration.ofMillis(250);

  private final OutputRequestSender output;
  private final ScheduledExecutorService scheduler;
  private final long requestDelayNanos;
  private final Map<String, Long> queuedRequestTimes = new ConcurrentHashMap<>();
  private final Map<String, Long> suppressPropagationUntil = new ConcurrentHashMap<>();
  private final ControlListener controlListener = this::onControlChanged;
  private final AtomicLong registryGeneration = new AtomicLong();

  private volatile CanonicalRegistry registry;

  public LinkedControlCoordinator(OutputRequestSender output, CanonicalRegistry registry) {
    this(output, registry, Executors.newSingleThreadScheduledExecutor(), DEFAULT_REQUEST_DELAY);
  }

  public LinkedControlCoordinator(
      OutputRequestSender output,
      CanonicalRegistry registry,
      ScheduledExecutorService scheduler,
      Duration requestDelay) {
    this.output = output;
    this.scheduler = scheduler;
    this.requestDelayNanos = requestDelay.toNanos();
    setRegistry(registry);
  }

  public synchronized void setRegistry(CanonicalRegistry newRegistry) {
    CanonicalRegistry previousRegistry = registry;
    registry = null;
    registryGeneration.incrementAndGet();
    detachListeners(previousRegistry);
    queuedRequestTimes.clear();
    suppressPropagationUntil.clear();
    registry = newRegistry;
    if (registry == null) {
      return;
    }
    for (ControlInstance instance : registry.getAllInstances()) {
      instance.addListener(controlListener);
    }
    registryGeneration.incrementAndGet();
    logger.info("Attached linked-control coordinator to registry " + registry.hashCode());
  }

  private synchronized void onControlChanged(ControlInstance instance, int value) {
    if (consumeSuppressedResponse(instance.getCanonicalId())) {
      return;
    }
    if (isRelationshipControl(instance)) {
      return;
    }

    CanonicalRegistry currentRegistry = registry;
    if (currentRegistry == null) {
      return;
    }
    ControlInstance liveInstance =
        currentRegistry.resolveCanonicalId(instance.getCanonicalId());
    if (liveInstance != instance) {
      return;
    }

    for (String peerId : findLinkedControls(currentRegistry, instance)) {
      if (!peerId.equals(instance.getCanonicalId())) {
        queueRequest(peerId);
      }
    }
  }

  private boolean consumeSuppressedResponse(String canonicalId) {
    long now = System.nanoTime();
    Long deadline = suppressPropagationUntil.get(canonicalId);
    if (deadline == null) {
      return false;
    }
    if (deadline < now) {
      suppressPropagationUntil.remove(canonicalId);
      return false;
    }
    suppressPropagationUntil.remove(canonicalId);
    return true;
  }

  private void queueRequest(String canonicalId) {
    long now = System.nanoTime();
    Long queuedAt = queuedRequestTimes.putIfAbsent(canonicalId, now);
    if (queuedAt != null) {
      return;
    }

    long generation = registryGeneration.get();
    scheduler.schedule(
        () -> {
          if (generation != registryGeneration.get()) {
            return;
          }
          queuedRequestTimes.remove(canonicalId);
          try {
            suppressPropagationUntil.put(
                canonicalId, System.nanoTime() + RESPONSE_SUPPRESSION.toNanos());
            output.applyRequest(canonicalId);
          } catch (RuntimeException ex) {
            suppressPropagationUntil.remove(canonicalId);
            logger.log(Level.WARNING, "Failed to request linked control " + canonicalId, ex);
          }
        },
        requestDelayNanos,
        TimeUnit.NANOSECONDS);
  }

  Set<String> findLinkedControls(CanonicalRegistry sourceRegistry, ControlInstance source) {
    Set<String> peers = new HashSet<>();
    addPairPeer(sourceRegistry, source, peers);

    if ("YAMAHA_M7CL".equals(sourceRegistry.getDeskType())) {
      addM7clLinkPeers(sourceRegistry, source, peers);
    } else if ("YAMAHA_01V96I".equals(sourceRegistry.getDeskType())) {
      add01v96LinkPeers(sourceRegistry, source, peers);
    }
    return peers;
  }

  private void addPairPeer(
      CanonicalRegistry sourceRegistry, ControlInstance source, Set<String> peers) {
    String pairGroup = pairGroupFor(source.getGroup());
    if (pairGroup == null) {
      return;
    }

    int partner = source.getIndex() % 2 == 0
        ? source.getIndex() + 1
        : source.getIndex() - 1;
    if (partner < 0) {
      return;
    }

    ControlInstance sourcePair = sourceRegistry.find(source.getIndex(), pairGroup, "kPair");
    ControlInstance partnerPair = sourceRegistry.find(partner, pairGroup, "kPair");
    if (sourcePair == null || partnerPair == null) {
      return;
    }
    if (sourcePair.getValue() == 0 && partnerPair.getValue() == 0) {
      return;
    }

    addEquivalentPeer(sourceRegistry, source, partner, peers);
  }

  private String pairGroupFor(String sourceGroup) {
    if (sourceGroup.startsWith("kInput")) {
      return "kInputPair";
    }
    if (sourceGroup.startsWith("kMix")) {
      return "kMixPair";
    }
    if (sourceGroup.startsWith("kMatrix")) {
      return "kMatrixPair";
    }
    if (sourceGroup.startsWith("kStereo")) {
      return "kStereoPair";
    }
    if (sourceGroup.startsWith("kBus")) {
      return "kBusPair";
    }
    if (sourceGroup.startsWith("kAUX")) {
      return "kAUXPair";
    }
    return null;
  }

  private void add01v96LinkPeers(
      CanonicalRegistry sourceRegistry, ControlInstance source, Set<String> peers) {
    String membershipGroup = outputMembershipGroup(source.getGroup());
    String membershipPrefix = membershipPrefix(source.getGroup());
    if (membershipGroup == null || membershipPrefix == null) {
      return;
    }

    if (source.getGroup().startsWith("kInput")) {
      membershipGroup = "kInputGroup";
    }

    addMembershipPeers(
        sourceRegistry,
        source,
        membershipGroup,
        membershipPrefix,
        peers);
  }

  private void addMembershipPeers(
      CanonicalRegistry sourceRegistry,
      ControlInstance source,
      String membershipGroup,
      String membershipPrefix,
      Set<String> peers) {
    Collection<String> activeGroups = activeMemberships(
        sourceRegistry, source.getIndex(), membershipGroup, membershipPrefix);
    if (activeGroups.isEmpty()) {
      return;
    }

    for (String membershipSubcontrol : activeGroups) {
      sourceRegistry.getInstancesForFilter(
              new MidiControl.ContextModel.ContextFilter(
                  membershipGroup, membershipSubcontrol, null))
          .stream()
          .filter(instance -> instance.hasRequestMapping())
          .filter(peerMembership -> peerMembership.getValue() != 0)
          .map(instance -> instance.getIndex())
          .forEach(
              peerIndex ->
                  addEquivalentPeer(sourceRegistry, source, peerIndex, peers));
    }
  }

  private Collection<String> activeMemberships(
      CanonicalRegistry sourceRegistry,
      int sourceIndex,
      String membershipGroup,
      String membershipPrefix) {
    Set<String> result = new HashSet<>();
    MidiControl.Controls.ControlGroup group = sourceRegistry.getGroup(membershipGroup);
    if (group == null) {
      return result;
    }
    for (Map.Entry<String, MidiControl.Controls.SubControl> entry
        : group.getSubcontrols().entrySet()) {
      if (!entry.getKey().startsWith(membershipPrefix)) {
        continue;
      }
      if (sourceIndex >= entry.getValue().getInstances().size()) {
        continue;
      }
      if (entry.getValue().getInstances().get(sourceIndex).getValue() != 0) {
        result.add(entry.getKey());
      }
    }
    return result;
  }

  private void addM7clLinkPeers(
      CanonicalRegistry sourceRegistry, ControlInstance source, Set<String> peers) {
    LinkAssignment assignment = m7clLinkAssignment(source.getGroup());
    if (assignment == null) {
      return;
    }

    ControlInstance sourceLink =
        sourceRegistry.find(source.getIndex(), assignment.linkGroup(), "kLink");
    if (sourceLink == null || sourceLink.getValue() <= 0) {
      return;
    }

    int linkNumber = sourceLink.getValue();
    if (!isM7clLinkEnabled(sourceRegistry, assignment, linkNumber)) {
      return;
    }

    for (ControlInstance linked :
        sourceRegistry.getInstancesForFilter(
            new MidiControl.ContextModel.ContextFilter(
                assignment.linkGroup(), "kLink", null))) {
      if (linked.getValue() == linkNumber) {
        addEquivalentPeer(sourceRegistry, source, linked.getIndex(), peers);
      }
    }
  }

  private LinkAssignment m7clLinkAssignment(String controlGroup) {
    if (controlGroup.startsWith("kInputDynamics1") || "kInputGate".equals(controlGroup)) {
      return new LinkAssignment("kInputDyna1Link", "kSceneInputLink", "kLinkEnableDyna");
    }
    if (controlGroup.startsWith("kInputDynamics2") || "kInputComp".equals(controlGroup)) {
      return new LinkAssignment("kInputDyna2Link", "kSceneInputLink", "kLinkEnableDyna");
    }
    if (controlGroup.equals("kInputEQ")) {
      return new LinkAssignment("kInputEQLink", "kSceneInputLink", "kLinkEnableEQ");
    }
    if (controlGroup.startsWith("kMixDynamics")) {
      return new LinkAssignment("kMixDynaLink", "kSceneOutputLink", "kLinkEnableDyna");
    }
    if (controlGroup.equals("kMixEQ")) {
      return new LinkAssignment("kMixEQLink", "kSceneOutputLink", "kLinkEnableEQ");
    }
    if (controlGroup.startsWith("kMatrixDynamics")) {
      return new LinkAssignment("kMatrixDynaLink", "kSceneOutputLink", "kLinkEnableDyna");
    }
    if (controlGroup.equals("kMatrixEQ")) {
      return new LinkAssignment("kMatrixEQLink", "kSceneOutputLink", "kLinkEnableEQ");
    }
    if (controlGroup.startsWith("kStereoDynamics")) {
      return new LinkAssignment("kStereoDynaLink", "kSceneOutputLink", "kLinkEnableDyna");
    }
    if (controlGroup.equals("kStereoEQ")) {
      return new LinkAssignment("kStereoEQLink", "kSceneOutputLink", "kLinkEnableEQ");
    }
    return null;
  }

  private boolean isM7clLinkEnabled(
      CanonicalRegistry sourceRegistry, LinkAssignment assignment, int linkNumber) {
    ControlInstance enable =
        sourceRegistry.find(0, assignment.enableGroup(), assignment.enableSubcontrol());
    if (enable == null || linkNumber < 1 || linkNumber > 8) {
      return false;
    }
    return (enable.getValue() & (1 << (linkNumber - 1))) != 0;
  }

  private String outputMembershipGroup(String controlGroup) {
    if (controlGroup.startsWith("kInput")) {
      return "kInputGroup";
    }
    if (controlGroup.startsWith("kBus")) {
      return "kBusOutGroup";
    }
    if (controlGroup.startsWith("kAUX")) {
      return "kAUXOutGroup";
    }
    if (controlGroup.startsWith("kStereo")) {
      return "kStereoOutGroup";
    }
    return null;
  }

  private String membershipPrefix(String controlGroup) {
    String domain;
    String prefix;
    if (controlGroup.endsWith("Fader")
        || controlGroup.equals("kInputChannelFader")) {
      domain = "Fader";
    } else if (controlGroup.contains("Dynamics")
        || controlGroup.contains("Gate")
        || controlGroup.contains("Comp")) {
      domain = "Dynamics";
    } else if (controlGroup.contains("EQ")) {
      domain = "EQ";
    } else {
      return null;
    }

    prefix = controlGroup.startsWith("kInput") ? "kInGroup" : "kBusGroup";
    return prefix + domain;
  }

  private void addEquivalentPeer(
      CanonicalRegistry sourceRegistry,
      ControlInstance source,
      int peerIndex,
      Set<String> peers) {
    ControlInstance peer =
        sourceRegistry.find(peerIndex, source.getGroup(), source.getSubcontrol());
    if (peer != null && peer.hasRequestMapping()) {
      peers.add(peer.getCanonicalId());
    }
  }

  private boolean isRelationshipControl(ControlInstance instance) {
    String group = instance.getGroup();
    String subcontrol = instance.getSubcontrol();
    return group.endsWith("Pair")
        || group.contains("DynaLink")
        || group.contains("Dyna1Link")
        || group.contains("Dyna2Link")
        || group.endsWith("EQLink")
        || group.endsWith("Group")
        || group.endsWith("OutGroup")
        || group.equals("kSceneInputLink")
        || group.equals("kSceneOutputLink")
        || subcontrol.endsWith("GroupID");
  }

  private void detachListeners(CanonicalRegistry registryToDetach) {
    if (registryToDetach == null) {
      return;
    }
    for (ControlInstance instance : registryToDetach.getAllInstances()) {
      instance.removeListener(controlListener);
    }
  }

  @Override
  public synchronized void close() {
    CanonicalRegistry previousRegistry = registry;
    registry = null;
    registryGeneration.incrementAndGet();
    detachListeners(previousRegistry);
    scheduler.shutdownNow();
    queuedRequestTimes.clear();
    suppressPropagationUntil.clear();
  }

  private record LinkAssignment(
      String linkGroup, String enableGroup, String enableSubcontrol) {}
}
