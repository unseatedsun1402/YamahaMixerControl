package MidiControl.Controls;

import java.util.ArrayList;
import java.util.List;

public class CanonicalControlDefinition {
  public String group;
  public String subcontrol;
  public String subcontrolTemplate;
  public Integer subcontrolIndexStart;
  public Integer subcontrolIndexEnd;
  public int instanceCount;
  public int minValue;
  public int maxValue;
  public int defaultValue;
  public int step = 1;
  public String unit;
  public Double unitMin;
  public Double unitMax;
  public String valueScale;

  public List<String> expandSubcontrols() {
    if (subcontrol != null && !subcontrol.isBlank()) {
      return List.of(subcontrol);
    }

    List<String> names = new ArrayList<>();
    for (int index = subcontrolIndexStart; index <= subcontrolIndexEnd; index++) {
      names.add(subcontrolTemplate.replace("{index}", Integer.toString(index)));
    }
    return names;
  }
}
