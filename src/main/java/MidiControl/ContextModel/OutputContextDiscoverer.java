package MidiControl.ContextModel;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlGroup;
import MidiControl.Controls.SubControl;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public class OutputContextDiscoverer implements ContextDiscoverer {

  private static final Logger logger = Logger.getLogger(OutputContextDiscoverer.class.getName());
  private static volatile boolean debug = false;

  interface OutputFamily {
    String getGroupName();

    String getSubPrefix();

    String getContextPrefix();

    String getLabelBase();

    String name(); // expose enum constant name
  }

  public static void enableDebug() {
    debug = true;
  }

  public static void disableDebug() {
    debug = false;
  }

  private enum YAMAHA_M7CL implements OutputFamily {
    OMNI("kPatchOutOmniOutSrc", "kOmniOut", "omniout", "Omni Out"),
    SLOT("kPatchOutSlotOutSrc", "kSlotOut", "slotout", "Slot Out"),
    DIGITAL2TR("kPatchOutD2trSrc", "kD2trOut", "digital2tr", "2TR Digital"),
    GEQ("kGEQInsertion", "kGEQInsert", "geqinsert", "GEQ Insert"),
    BUSINSERT("kBusInsertInput", "kBusInsertIn", "businsert", "Bus Insert Tap"),
    AUXINSERT("kAUXInsertInput", "kAUXInsertIn", "auxinsert", "Aux Insert Tap"),
    STEREOINSERT("kStereoInsertInput", "kStereoInsertIn", "stereoinsert", "Stereo Insert Tap");

    final String groupName;
    final String subPrefix;
    final String contextPrefix;
    final String labelBase;

    YAMAHA_M7CL(String groupName, String subPrefix, String contextPrefix, String labelBase) {
      this.groupName = groupName;
      this.subPrefix = subPrefix;
      this.contextPrefix = contextPrefix;
      this.labelBase = labelBase;
    }

    @Override
    public String getGroupName() {
      return groupName;
    }

    @Override
    public String getSubPrefix() {
      return subPrefix;
    }

    @Override
    public String getContextPrefix() {
      return contextPrefix;
    }

    @Override
    public String getLabelBase() {
      return labelBase;
    }
  }

  private enum YAMAHA_01V96I implements OutputFamily {
    OMNI("kOmniOutput", "kOmniOut", "omniout", "Omni Out"),
    SLOT("kSlotOutput", "kSlotOut", "slotout", "Slot Out"),
    DIGITAL2TR("kDigital2trOut", "kDigital2trOutIndex", "digital2tr", "2TR Digital"),
    GEQ("kGEQInsertion", "kGEQInsert", "geqinsert", "GEQ Insert"),
    BUSINSERT("kBusInsertInput", "kBusInsertIn", "businsert", "Bus Insert Tap"),
    AUXINSERT("kAUXInsertInput", "kAUXInsertIn", "auxinsert", "Aux Insert Tap"),
    STEREOINSERT("kStereoInsertInput", "kStereoInsertIn", "stereoinsert", "Stereo Insert Tap");

    final String groupName;
    final String subPrefix;
    final String contextPrefix;
    final String labelBase;

    YAMAHA_01V96I(String groupName, String subPrefix, String contextPrefix, String labelBase) {
      this.groupName = groupName;
      this.subPrefix = subPrefix;
      this.contextPrefix = contextPrefix;
      this.labelBase = labelBase;
    }

    @Override
    public String getGroupName() {
      return groupName;
    }

    @Override
    public String getSubPrefix() {
      return subPrefix;
    }

    @Override
    public String getContextPrefix() {
      return contextPrefix;
    }

    @Override
    public String getLabelBase() {
      return labelBase;
    }
  }

  @Override
  public void discover(List<Context> out, CanonicalRegistry registry) {

    logger.info("--- Discovering Output Contexts (family-based) ---");

    OutputFamily[] families =
        "YAMAHA_01V96I".equals(registry.getDeskType())
            ? YAMAHA_01V96I.values()
            : YAMAHA_M7CL.values();

    for (OutputFamily family : families) {
      discoverFamily(out, registry, family);
    }
  }

  private void discoverFamily(List<Context> out, CanonicalRegistry registry, OutputFamily family) {

    ControlGroup group = registry.getGroup(family.getGroupName());
    if (group == null) {
      logger.info("No group found for " + family.getGroupName());
      return;
    }

    List<SubControl> subs = partialMatch(group, family.getSubPrefix());

    logger.info("---- " + family.getGroupName() + " ----");
    logger.info("Matched " + subs.size() + " subcontrols");

    if (debug) {
      for (SubControl sc : subs) {
        logger.fine(String.format("  %s (instances=%d)", sc.getName(), sc.getInstances().size()));
      }
    }

    if (subs.isEmpty()) {
      for (SubControl sub : group.getSubcontrols().values()) {
        logger.info(String.format("has sc %s", sub.getName()));
      }

      logger.info(
          String.format(
              "No subcontrols starting with %s in %s" + family.getSubPrefix(),
              family.getGroupName()));

      return;
    }

    if ("SLOT".equals(family.name()) && "YAMAHA_M7CL".equals(registry.getDeskType())) {
      discoverM7clSlots(out, registry, family, subs);
      return;
    }

    Map<Integer, List<SubControl>> grouped = groupByMiddleNumber(subs, family.getSubPrefix());

    int globalIdx = 0;

    for (Map.Entry<Integer, List<SubControl>> entry :
        grouped.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .collect(Collectors.toList())) {

      List<SubControl> slotSubs = entry.getValue();

      slotSubs.sort(
          Comparator.comparing(
              sc ->
                  extractMiddleNumber(sc.getName()) == null
                      ? 0
                      : extractMiddleNumber(sc.getName())));

      for (SubControl sc : slotSubs) {
        addContextsForSubControl(sc, out, registry, family, globalIdx);

        if (isFixedOutputFamily(family)) {
          globalIdx += getContextCount(registry, family, sc);
        } else {
          globalIdx += sc.getInstances().size();
        }
      }
    }
  }

  private void discoverM7clSlots(
      List<Context> out, CanonicalRegistry registry, OutputFamily family, List<SubControl> subs) {
    subs.sort(
        Comparator.comparing(
            sc ->
                extractMiddleNumber(sc.getName()) == null ? 0 : extractMiddleNumber(sc.getName())));

    int contextIndex = 0;
    for (int slotIndex = 0; slotIndex < 3; slotIndex++) {
      for (SubControl sc : subs) {
        Integer outputNumber = extractMiddleNumber(sc.getName());
        int outputIndex = outputNumber == null ? 0 : outputNumber - 1;

        String contextId = family.getContextPrefix() + "." + contextIndex;
        String label = "Slot " + (slotIndex + 1) + " Out " + (outputIndex + 1);
        List<ContextFilter> filters =
            List.of(new ContextFilter(family.getGroupName(), sc.getName(), slotIndex));

        out.add(
            new Context(contextId, label, ContextType.OUTPUT, List.of("FOH", "Monitor"), filters));
        contextIndex++;
      }
    }
  }

  private void addContextsForSubControl(
      SubControl sc,
      List<Context> out,
      CanonicalRegistry registry,
      OutputFamily family,
      int startIndex) {

    String subname = sc.getName();

    int count = getContextCount(registry, family, sc);
    if (count == 0) {
      logger.info("No instances for " + family.getGroupName() + "." + subname);
      return;
    }

    logger.info("Discovered " + count + " outputs for family " + subname);

    for (int idx = 0; idx < count; idx++) {

      int contextIndex = startIndex + idx;

      String contextId = family.getContextPrefix() + "." + contextIndex;
      String label = buildLabel(family, contextIndex);

      int instanceIndex = idx;
      if ("SLOT".equals(family.name())) {
        instanceIndex = 0;
      }

      List<ContextFilter> filters =
          List.of(new ContextFilter(family.getGroupName(), subname, instanceIndex));

      Context ctx =
          new Context(contextId, label, ContextType.OUTPUT, List.of("FOH", "Monitor"), filters);

      out.add(ctx);
      logger.fine("Added " + contextId + " for " + family.getGroupName());
    }
  }

  private boolean isFixedOutputFamily(OutputFamily family) {
    switch (family.name()) {
      case "OMNI":
      case "SLOT":
      case "DIRECT":
      case "DIGITAL2TR":
        return true;
      default:
        return false;
    }
  }

  private int getContextCount(CanonicalRegistry registry, OutputFamily family, SubControl sc) {

    switch (family.name()) {
      case "SLOT":
        return 1;
      case "OMNI":
        return "YAMAHA_01V96I".equals(registry.getDeskType()) ? 4 : 16;
      case "DIRECT":
        return "YAMAHA_01V96I".equals(registry.getDeskType()) ? 32 : 0;
      case "DIGITAL2TR":
        return 2;
      default:
        return sc.getInstances().size();
    }
  }

  private List<SubControl> partialMatch(ControlGroup group, String match) {

    List<SubControl> result =
        group.getSubcontrols().values().stream()
            .filter(sub -> sub.getName().startsWith(match))
            .collect(Collectors.toList());

    logger.info(String.format("partialMatch(%s) returned %d subcontrols", match, result.size()));

    return result;
  }

  private Integer extractMiddleNumber(String name) {

    String result = name.replaceAll("^k.*?(\\d+).*$", "$1");

    if (result.equals(name)) {
      logger.fine(String.format("No number found in subcontrol: %s", name));
      return null;
    }

    return Integer.parseInt(result);
  }

  private Map<Integer, List<SubControl>> groupByMiddleNumber(List<SubControl> subs, String prefix) {

    return subs.stream()
        .collect(
            Collectors.groupingBy(
                sc -> {
                  Integer num = extractMiddleNumber(sc.getName());

                  if (num == null) {
                    logger.info(
                        String.format("No numeric suffix for %s assigning group 0", sc.getName()));

                    return 0;
                  }

                  return num;
                },
                TreeMap::new,
                Collectors.toList()));
  }

  private String buildLabel(OutputFamily family, int idx) {

    String base = family.getLabelBase();
    String constName = family.name();

    if ("DIGITAL2TR".equals(constName)) {
      return (idx == 0 ? "2TR Digital L" : "2TR Digital R");
    }

    if ("STEREOINSERT".equals(constName)) {
      return (idx == 0 ? "Stereo Insert L" : "Stereo Insert R");
    }

    return base + " " + (idx + 1);
  }
}
