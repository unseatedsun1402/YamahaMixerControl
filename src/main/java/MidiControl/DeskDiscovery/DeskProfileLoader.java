package MidiControl.DeskDiscovery;

import MidiControl.Controls.CanonicalControlDefinition;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DeskProfileLoader {
  private static final Gson GSON = new Gson();
  private static final Type STRING_LIST_TYPE = new TypeToken<List<String>>() {}.getType();
  private static final Pattern ADDRESS_PLACEHOLDER =
      Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]*)\\}");

  private DeskProfileLoader() {}

  public static DeskProfile loadFromResource(String resourceName) {
    try (InputStream input =
        DeskProfileLoader.class.getClassLoader().getResourceAsStream(resourceName)) {
      if (input == null) {
        throw new IllegalArgumentException("Desk profile resource not found: " + resourceName);
      }
      return validate(GSON.fromJson(new InputStreamReader(input), DeskProfile.class));
    } catch (Exception exception) {
      throw new IllegalArgumentException("Failed to load desk profile " + resourceName, exception);
    }
  }

  public static DeskProfile loadFromString(String json) {
    return validate(GSON.fromJson(json, DeskProfile.class));
  }

  private static DeskProfile validate(DeskProfile profile) {
    if (profile == null
        || profile.schemaVersion == null
        || profile.profileId == null
        || profile.profileId.isBlank()
        || profile.device == null
        || profile.protocol == null
        || profile.canonicalControls == null
        || profile.canonicalControls.isEmpty()) {
      throw new IllegalArgumentException("Desk profile is missing required identity or controls");
    }
    if (!"1.0.0".equals(profile.schemaVersion)) {
      throw new IllegalArgumentException(
          "Unsupported desk profile schema: " + profile.schemaVersion);
    }
    if (profile.protocol.port < 1 || profile.protocol.port > 65535) {
      throw new IllegalArgumentException("Desk profile protocol port is out of range");
    }

    Set<String> canonicalIds = new HashSet<>();
    for (CanonicalControlDefinition control : profile.canonicalControls) {
      validateControl(control);
      for (String subcontrol : control.expandSubcontrols()) {
        for (int instance = 0; instance < control.instanceCount; instance++) {
          String canonicalId = control.group + "." + subcontrol + "." + instance;
          if (!canonicalIds.add(canonicalId)) {
            throw new IllegalArgumentException("Duplicate canonical control: " + canonicalId);
          }
        }
      }
    }

    validateBindings(profile);
    return profile;
  }

  private static void validateControl(CanonicalControlDefinition control) {
    if (control == null
        || control.group == null
        || control.group.isBlank()
        || control.instanceCount < 1
        || control.minValue > control.maxValue
        || control.step < 1) {
      throw new IllegalArgumentException("Invalid canonical control definition");
    }

    boolean named = control.subcontrol != null && !control.subcontrol.isBlank();
    boolean patterned = control.subcontrolTemplate != null && !control.subcontrolTemplate.isBlank();
    if (named == patterned) {
      throw new IllegalArgumentException(
          "Canonical control must define exactly one of subcontrol or subcontrolTemplate: "
              + control.group);
    }
    if (patterned
        && (!control.subcontrolTemplate.contains("{index}")
            || control.subcontrolIndexStart == null
            || control.subcontrolIndexEnd == null
            || control.subcontrolIndexStart > control.subcontrolIndexEnd)) {
      throw new IllegalArgumentException(
          "Invalid subcontrol template: " + control.subcontrolTemplate);
    }
    if (control.defaultValue < control.minValue || control.defaultValue > control.maxValue) {
      throw new IllegalArgumentException("Canonical control default is outside its range");
    }
  }

  private static void validateBindings(DeskProfile profile) {
    if (profile.bindings == null) {
      throw new IllegalArgumentException("Desk profile bindings are required");
    }
    Set<String> bindingIds = new HashSet<>();
    Set<String> selectors = new HashSet<>();
    for (JsonObject binding : profile.bindings) {
      if (binding == null
          || !binding.has("id")
          || !binding.has("canonicalIdTemplate")
          || !binding.has("addressTemplate")
          || !binding.has("selector")
          || !binding.has("dimensions")
          || !binding.has("write")) {
        throw new IllegalArgumentException("OSC binding is missing required fields");
      }
      String id = binding.get("id").getAsString();
      String canonicalIdTemplate = binding.get("canonicalIdTemplate").getAsString();
      String address = binding.get("addressTemplate").getAsString();
      if (canonicalIdTemplate.isBlank()) {
        throw new IllegalArgumentException(
            "Canonical ID template is required in OSC binding " + id);
      }
      if (!bindingIds.add(id)) {
        throw new IllegalArgumentException("Duplicate OSC binding id: " + id);
      }
      if (!address.startsWith("/")) {
        throw new IllegalArgumentException("OSC address must start with '/': " + address);
      }
      JsonObject selector = binding.getAsJsonObject("selector");
      boolean hasLogicId = selector.has("logicId");
      boolean hasLogicIdTemplate = selector.has("logicIdTemplate");
      if (hasLogicId == hasLogicIdTemplate
          || !selector.has("viewTypes")
          || !selector.has("uiGroup")
          || !selector.has("controlRole")) {
        throw new IllegalArgumentException("Invalid selector in OSC binding " + id);
      }
      String selectorKey =
          selector.get("viewTypes")
              + "|"
              + selector.get("uiGroup")
              + "|"
              + (hasLogicId ? selector.get("logicId") : selector.get("logicIdTemplate"))
              + "|"
              + selector.get("controlRole");
      if (!selectors.add(selectorKey)) {
        throw new IllegalArgumentException("Ambiguous OSC selector in binding " + id);
      }

      List<String> dimensions = GSON.fromJson(binding.get("dimensions"), STRING_LIST_TYPE);
      Matcher matcher = ADDRESS_PLACEHOLDER.matcher(address);
      while (matcher.find()) {
        if (!dimensions.contains(matcher.group(1))
            || profile.dimensions == null
            || !profile.dimensions.containsKey(matcher.group(1))) {
          throw new IllegalArgumentException(
              "Unresolved OSC address placeholder in binding " + id + ": " + matcher.group(1));
        }
      }
      matcher = ADDRESS_PLACEHOLDER.matcher(canonicalIdTemplate);
      while (matcher.find()) {
        if (!dimensions.contains(matcher.group(1))
            || profile.dimensions == null
            || !profile.dimensions.containsKey(matcher.group(1))) {
          throw new IllegalArgumentException(
              "Unresolved canonical ID placeholder in binding " + id + ": " + matcher.group(1));
        }
      }

      JsonObject write = binding.getAsJsonObject("write");
      if (!write.has("typeTag") || !write.has("valueCodec")) {
        throw new IllegalArgumentException("Write mapping is incomplete in OSC binding " + id);
      }
      String codecName = write.get("valueCodec").getAsString();
      DeskProfile.ValueCodec codec =
          profile.valueCodecs == null ? null : profile.valueCodecs.get(codecName);
      if (codec == null || !write.get("typeTag").getAsString().equals(codec.oscTypeTag)) {
        throw new IllegalArgumentException(
            "Unknown or incompatible value codec in OSC binding " + id);
      }
    }

    if (profile.dimensions == null || profile.valueCodecs == null) {
      throw new IllegalArgumentException("Desk profile dimensions and valueCodecs are required");
    }
    profile.dimensions.forEach(
        (name, dimension) -> {
          if (dimension.sourceMinimum + dimension.offset != dimension.targetMinimum
              || dimension.sourceMaximum + dimension.offset != dimension.targetMaximum) {
            throw new IllegalArgumentException("Invalid range transform for dimension " + name);
          }
        });
  }
}
