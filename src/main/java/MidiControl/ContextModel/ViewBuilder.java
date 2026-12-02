package MidiControl.ContextModel;

import MidiControl.Controls.CanonicalRegistry;
import java.util.List;

public interface ViewBuilder {
  List<ViewControl> build(Context context, CanonicalRegistry registry, String suffix);
}
