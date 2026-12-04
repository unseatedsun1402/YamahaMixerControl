package MidiControl.ContextModel;

import MidiControl.Controls.ControlInstance;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class InputPatchResolver {
  private static final Pattern AD_SOURCE = Pattern.compile("^AD(\\d+)$", Pattern.CASE_INSENSITIVE);
  private static final Pattern ST_INPUT_SOURCE =
      Pattern.compile("^ST(?:\\s*IN|\\s+INPUT).*", Pattern.CASE_INSENSITIVE);

  private InputPatchResolver() {}

  public static Integer resolveHeadAmpIndex(
      String deskModel, ControlInstance inputPatch) {
    if (inputPatch == null) {
      return null;
    }

    String sourceName =
        ParameterTableResolver.resolveSourceName(
            deskModel, inputPatch, inputPatch.getValue());
    if (sourceName == null) {
      return null;
    }

    String normalizedName = sourceName.trim();
    Matcher adMatcher = AD_SOURCE.matcher(normalizedName);
    if (adMatcher.matches()) {
      try {
        int adNumber = Integer.parseInt(adMatcher.group(1));
        if (adNumber > 0) {
          return adNumber - 1;
        }
      } catch (NumberFormatException error) {
        return null;
      }
    }

    if (ST_INPUT_SOURCE.matcher(normalizedName).matches()
        && inputPatch.getValue() > 0) {
      return inputPatch.getValue() - 1;
    }

    return null;
  }
}
