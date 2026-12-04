package MidiControl.ContextModel;

import MidiControl.Controls.ControlInstance;
import com.google.gson.Gson;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class ParameterTableResolver {
  private static final Pattern TABLE_COMMENT =
      Pattern.compile("PRM TABLE #(\\d+(?:-\\d+)?)", Pattern.CASE_INSENSITIVE);
  private static final Pattern EXCLUDED_RANGE = Pattern.compile("(\\d+)(?:-(\\d+))?");
  private static final Pattern DB_RANGE =
      Pattern.compile(
          "([+-]?\\d+(?:\\.\\d+)?)dB\\s*[-–]\\s*([+-]?\\d+(?:\\.\\d+)?)dB",
          Pattern.CASE_INSENSITIVE);
  private static final Pattern MSEC_RANGE =
      Pattern.compile("(\\d+)\\s*[-–]\\s*(\\d+)\\s*m(?:illi)?s(?:ec)?",
          Pattern.CASE_INSENSITIVE);
  private static final Map<String, List<ParameterTable>> TABLES = new ConcurrentHashMap<>();

  private ParameterTableResolver() {}

  public static void decorate(String deskModel, ControlInstance instance, ViewControl control) {
    if (instance == null || instance.getSysex() == null) {
      return;
    }
    if (deskModel == null || deskModel.isBlank()) {
      return;
    }

    String comment = instance.getSysex().getComment();
    String tableNumber = tableNumber(comment);
    if (tableNumber == null) {
      decorateCommentRange(instance, control, comment);
      return;
    }

    ParameterTable table =
        load(deskModel).stream()
            .filter(candidate -> tableNumber.equals(candidate.number))
            .findFirst()
            .orElse(null);
    if (table == null) {
      decorateCommentRange(instance, control, comment);
      return;
    }

    Set<Long> excluded = excludedValues(comment);
    List<ChannelSource> options =
        table.entries.stream()
            .filter(entry -> entry.value >= instance.getMin())
            .filter(entry -> entry.value <= instance.getMax())
            .filter(entry -> !excluded.contains(entry.value))
            .filter(entry -> entry.name != null)
            .filter(entry -> !entry.name.equalsIgnoreCase("na"))
            .sorted((left, right) -> Long.compare(left.value, right.value))
            .map(
                entry -> {
                  ChannelSource option = new ChannelSource();
                  option.source = (int) entry.value;
                  option.name = entry.name;
                  return option;
                })
            .collect(Collectors.toList());

    control.parameterTable = table.number;
    control.parameterTableName = table.name;
    control.options = options;
  }

  public static String resolveSourceName(
      String deskModel, ControlInstance instance, int sourceValue) {
    if (instance == null
        || instance.getSysex() == null
        || deskModel == null
        || deskModel.isBlank()) {
      return null;
    }

    String tableNumber = tableNumber(instance.getSysex().getComment());
    if (tableNumber == null) {
      return null;
    }

    ParameterTable table =
        load(deskModel).stream()
            .filter(candidate -> tableNumber.equals(candidate.number))
            .findFirst()
            .orElse(null);
    if (table == null) {
      return null;
    }

    return table.entries.stream()
        .filter(entry -> entry.value == sourceValue)
        .map(entry -> entry.name)
        .filter(name -> name != null)
        .findFirst()
        .orElse(null);
  }

  private static void decorateCommentRange(
      ControlInstance instance, ViewControl control, String comment) {
    if (comment == null) {
      return;
    }

    Matcher dbMatcher = DB_RANGE.matcher(comment);
    if (dbMatcher.find()) {
      double minimumDb = Double.parseDouble(dbMatcher.group(1));
      double maximumDb = Double.parseDouble(dbMatcher.group(2));
      int minimumRaw = instance.getMin();
      int maximumRaw = instance.getMax();

      control.unit = "dB";
      control.unitMin = minimumDb;
      control.unitMax = maximumDb;
      control.options =
          linearOptions(
              minimumRaw,
              maximumRaw,
              minimumDb,
              maximumDb,
              comment.toLowerCase(Locale.ROOT).contains("-inf"));
      return;
    }

    Matcher msecMatcher = MSEC_RANGE.matcher(comment);
    if (msecMatcher.find()) {
      int minimumMs = Integer.parseInt(msecMatcher.group(1));
      int maximumMs = Integer.parseInt(msecMatcher.group(2));
      int minimumRaw = instance.getMin();
      int maximumRaw = instance.getMax();
      control.unit = "ms";
      control.unitMin = (double) minimumMs;
      control.unitMax = (double) maximumMs;

      List<ChannelSource> options = new java.util.ArrayList<>();
      if (maximumRaw == minimumRaw) {
        ChannelSource option = new ChannelSource();
        option.source = minimumRaw;
        option.name = formatMs((double) minimumMs);
        options.add(option);
        control.options = options;
        return;
      }
      for (int raw = minimumRaw; raw <= maximumRaw; raw++) {
        double ms =
            minimumMs
                + ((double) (raw - minimumRaw) / (maximumRaw - minimumRaw))
                    * (maximumMs - minimumMs);
        ChannelSource option = new ChannelSource();
        option.source = raw;
        option.name = formatMs(ms);
        options.add(option);
      }
      control.options = options;
    }
  }

  private static List<ChannelSource> linearOptions(
      int minimumRaw,
      int maximumRaw,
      double minimumValue,
      double maximumValue,
      boolean negativeInfinity) {
    List<ChannelSource> options = new java.util.ArrayList<>();
    if (maximumRaw == minimumRaw) {
      ChannelSource option = new ChannelSource();
      option.source = minimumRaw;
      option.name = negativeInfinity ? "-InfdB" : formatDb(minimumValue);
      options.add(option);
      return options;
    }
    for (int raw = minimumRaw; raw <= maximumRaw; raw++) {
      ChannelSource option = new ChannelSource();
      option.source = raw;
      if (negativeInfinity && raw == minimumRaw) {
        option.name = "-InfdB";
      } else {
        double value =
            minimumValue
                + ((double) (raw - minimumRaw) / (maximumRaw - minimumRaw))
                    * (maximumValue - minimumValue);
        option.name = formatDb(value);
      }
      options.add(option);
    }
    return options;
  }

  private static String formatDb(double value) {
    if (Math.abs(value) < 0.05) {
      return "0.00dB";
    }
    return String.format(Locale.ROOT, "%+.2fdB", value).replace("+", "");
  }

  private static String formatMs(double value) {
    if (value == 0.0) {
      return "0 ms";
    }
    if (value < 1.0) {
      return String.format(Locale.ROOT, "%.2f ms", value);
    }
    if (value < 10.0) {
      return String.format(Locale.ROOT, "%.1f ms", value);
    }
    return String.format(Locale.ROOT, "%.0f ms", value);
  }

  public static String tableNumber(String comment) {
    if (comment == null) {
      return null;
    }
    Matcher matcher = TABLE_COMMENT.matcher(comment);
    return matcher.find() ? matcher.group(1) : null;
  }

  private static List<ParameterTable> load(String deskModel) {
    String desk = normalizeDesk(deskModel);
    return TABLES.computeIfAbsent(desk, ParameterTableResolver::loadResource);
  }

  private static String normalizeDesk(String deskModel) {
    String desk = deskModel.toLowerCase(Locale.ROOT);
    switch (desk) {
      case "01v96i":
        return "yamaha_01v96i";
      case "m7cl":
        return "yamaha_m7cl";
      default:
        return desk;
    }
  }

  private static List<ParameterTable> loadResource(String deskModel) {
    String resourceName = "MidiControl/desks/" + deskModel + "/prm_tables.json";
    try (InputStream input =
        ParameterTableResolver.class.getClassLoader().getResourceAsStream(resourceName)) {
      if (input == null) {
        throw new IllegalStateException("Parameter table resource not found: " + resourceName);
      }
      ParameterTableDocument document =
          new Gson()
              .fromJson(
                  new InputStreamReader(input, StandardCharsets.UTF_8),
                  ParameterTableDocument.class);
      return document == null || document.tables == null ? List.of() : document.tables;
    } catch (Exception error) {
      throw new IllegalStateException("Failed to load parameter tables: " + resourceName, error);
    }
  }

  private static Set<Long> excludedValues(String comment) {
    Set<Long> excluded = new HashSet<>();
    if (comment == null) {
      return excluded;
    }

    int marker = comment.toLowerCase(Locale.ROOT).indexOf("exclude");
    if (marker < 0) {
      return excluded;
    }

    String constraints = comment.substring(marker);
    int description = constraints.indexOf('(');
    if (description >= 0) {
      constraints = constraints.substring(0, description);
    }

    Matcher matcher = EXCLUDED_RANGE.matcher(constraints);
    while (matcher.find()) {
      long first = Long.parseLong(matcher.group(1));
      long last = matcher.group(2) == null ? first : Long.parseLong(matcher.group(2));
      for (long value = first; value <= last; value++) {
        excluded.add(value);
      }
    }
    return excluded;
  }
}
