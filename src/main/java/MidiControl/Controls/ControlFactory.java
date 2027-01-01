package MidiControl.Controls;

import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.SysexUtils.SysexMapping;
import java.util.*;

public class ControlFactory {

  public static Map<String, ControlGroup> fromSysexMappings(List<SysexMapping> mappings) {

    Map<String, ControlGroup> groups = new HashMap<>();

    for (SysexMapping mapping : mappings) {

      String groupName = mapping.getControlGroup(); // e.g. "kMixFader"
      String subName = mapping.getSubControl(); // e.g. "kFader"

      // 1. Get or create ControlGroup
      ControlGroup group = groups.computeIfAbsent(groupName, ControlGroup::new);

      // 2. Get or create Subcontrol
      SubControl sub = group.getSubcontrol(subName);
      if (sub == null) {
        sub = new SubControl(group, subName);
        group.addSubcontrol(sub);
      }

      for (int instance = 0; instance < mapping.getMax_Channels(); instance++) {
        ControlInstance control =
            new ControlInstance(
                sub,
                instance,
                mapping, // store the entire SysexMapping object
                null // NRPN mapping added later
                );
        // 4. Add instance to subcontrol
        sub.addInstance(control);
      }
    }
    return groups;
  }

  public static Map<String, ControlGroup> fromDeskProfile(DeskProfile profile) {
    Map<String, ControlGroup> groups = new HashMap<>();

    for (CanonicalControlDefinition definition : profile.canonicalControls) {
      ControlGroup group = groups.computeIfAbsent(definition.group, ControlGroup::new);
      for (String subcontrolName : definition.expandSubcontrols()) {
        if (group.getSubcontrol(subcontrolName) != null) {
          throw new IllegalArgumentException(
              "Duplicate canonical subcontrol: " + definition.group + "." + subcontrolName);
        }
        SubControl subcontrol = new SubControl(group, subcontrolName);
        group.addSubcontrol(subcontrol);
        for (int instanceIndex = 0; instanceIndex < definition.instanceCount; instanceIndex++) {
          subcontrol.addInstance(new ControlInstance(subcontrol, instanceIndex, definition));
        }
      }
    }

    return groups;
  }
}
