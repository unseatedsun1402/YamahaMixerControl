package MidiControl.Access;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextDiscoveryEngine;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.SystemTools.ConfigDirectoryProvider;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AccessPolicy {
  public static final String POWER_ROLE = "power";

  private static final String CONFIG_DIRECTORY = "MidiControl";
  private static final String CONFIG_FILE = "access-pins.json";
  private static final Pattern ROLE_PATTERN = Pattern.compile("^(aux|mix)\\.(\\d{1,3})$");
  private static final Pattern SEND_PATTERN =
      Pattern.compile("^k(Mix|AUX)(\\d+)Level$", Pattern.CASE_INSENSITIVE);
  private static final Object CONFIG_LOCK = new Object();
  private static Path configPath =
      ConfigDirectoryProvider.getConfigDirectory(CONFIG_DIRECTORY).toPath().resolve(CONFIG_FILE);

  public record AccessRole(String id, String label, boolean pinRequired) {}

  private AccessPolicy() {}

  public static List<AccessRole> availableRoles(CanonicalRegistry registry) throws IOException {
    Objects.requireNonNull(registry, "registry");
    Map<String, String> pins = loadPins();
    return new ContextDiscoveryEngine(registry)
        .discoverContexts().stream()
            .filter(context -> isMixRole(context.getId()))
            .sorted((left, right) -> compareRoleIds(left.getId(), right.getId()))
            .map(
                context ->
                    new AccessRole(
                        context.getId(), roleLabel(context), pins.containsKey(context.getId())))
            .toList();
  }

  public static Map<String, String> pinsFor(Set<String> roleIds) throws IOException {
    Map<String, String> pins = loadPins();
    Map<String, String> result = new LinkedHashMap<>();
    for (String roleId : roleIds) {
      if (pins.containsKey(roleId)) {
        result.put(roleId, pins.get(roleId));
      }
    }
    return result;
  }

  public static boolean verifyPin(String roleId, String pin) throws IOException {
    if (!isMixRole(roleId)) {
      return false;
    }
    String storedPin = loadPins().get(roleId);
    if (storedPin == null) {
      return true;
    }
    if (pin == null || pin.length() > 1024) {
      return false;
    }
    return MessageDigest.isEqual(
        storedPin.getBytes(StandardCharsets.UTF_8), pin.getBytes(StandardCharsets.UTF_8));
  }

  public static void savePins(Map<String, String> newPins, Set<String> allowedRoles)
      throws IOException {
    Objects.requireNonNull(newPins, "newPins");
    Objects.requireNonNull(allowedRoles, "allowedRoles");

    Map<String, String> pins = new LinkedHashMap<>();
    for (Map.Entry<String, String> entry : newPins.entrySet()) {
      String roleId = entry.getKey();
      String pin = entry.getValue();
      if (!allowedRoles.contains(roleId) || !isMixRole(roleId)) {
        throw new IOException("Unknown mix access role: " + roleId);
      }

      if (pin == null || pin.length() > 1024) {
        throw new IOException("Invalid PIN for " + roleId);
      }
      if (!pin.isEmpty()) {
        pins.put(roleId, pin);
      }
    }

    JsonObject pinsJson = new JsonObject();
    pins.forEach(pinsJson::addProperty);
    JsonObject root = new JsonObject();
    root.add("pins", pinsJson);
    writeAtomically(new Gson().toJson(root));
  }

  public static boolean canChange(String roleId, ControlInstance control) {
    Objects.requireNonNull(control, "control");
    if (POWER_ROLE.equals(roleId)) {
      return true;
    }

    Matcher role = ROLE_PATTERN.matcher(roleId == null ? "" : roleId);
    if (!role.matches()) {
      return false;
    }

    String family = role.group(1);
    int zeroBasedIndex = Integer.parseInt(role.group(2));
    return isBusFader(family, zeroBasedIndex, control)
        || isInputSend(family, zeroBasedIndex, control);
  }

  public static boolean isMixRole(String roleId) {
    return roleId != null && ROLE_PATTERN.matcher(roleId).matches();
  }

  public static void setConfigPathForTests(Path path) {
    synchronized (CONFIG_LOCK) {
      configPath = Objects.requireNonNull(path, "path").toAbsolutePath();
    }
  }

  private static Path currentConfigPath() {
    synchronized (CONFIG_LOCK) {
      return configPath;
    }
  }

  public static void restoreConfigPath() {
    synchronized (CONFIG_LOCK) {
      configPath =
          ConfigDirectoryProvider.getConfigDirectory(CONFIG_DIRECTORY)
              .toPath()
              .resolve(CONFIG_FILE);
    }
  }

  private static Map<String, String> loadPins() throws IOException {
    Path path = currentConfigPath();
    if (!Files.isRegularFile(path)) {
      return Map.of();
    }

    String json = Files.readString(path, StandardCharsets.UTF_8);
    if (json.isBlank()) {
      return Map.of();
    }

    JsonElement rootElement;
    try {
      rootElement = JsonParser.parseString(json);
    } catch (JsonSyntaxException exception) {
      throw new IOException("Access PIN configuration contains invalid JSON", exception);
    }
    if (!rootElement.isJsonObject()) {
      throw new IOException("Access PIN configuration must contain a JSON object");
    }
    JsonObject root = rootElement.getAsJsonObject();
    if (!root.has("pins") || !root.get("pins").isJsonObject()) {
      throw new IOException("Access PIN configuration is missing the 'pins' object");
    }

    Map<String, String> result = new LinkedHashMap<>();
    JsonObject pins = root.getAsJsonObject("pins");
    for (Map.Entry<String, JsonElement> entry : pins.entrySet()) {
      if (!entry.getValue().isJsonPrimitive()
          || !entry.getValue().getAsJsonPrimitive().isString()) {
        throw new IOException("Access PIN for " + entry.getKey() + " must be a string");
      }
      result.put(entry.getKey(), entry.getValue().getAsString());
    }
    return result;
  }

  private static void writeAtomically(String json) throws IOException {
    synchronized (CONFIG_LOCK) {
      Path destination = configPath.toAbsolutePath();
      Path parent = destination.getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Path temporary = Files.createTempFile(parent, "access-pins-", ".tmp");
      try {
        Files.writeString(temporary, json, StandardCharsets.UTF_8);
        try {
          Files.move(
              temporary,
              destination,
              StandardCopyOption.REPLACE_EXISTING,
              StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
          Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
      } finally {
        Files.deleteIfExists(temporary);
      }
    }
  }

  private static boolean isBusFader(String family, int zeroBasedIndex, ControlInstance control) {
    String groupPrefix = "aux".equals(family) ? "kAUX" : "kMix";
    return control.getInstanceIndex() == zeroBasedIndex
        && control.getGroup().regionMatches(true, 0, groupPrefix, 0, groupPrefix.length())
        && control.getSubcontrol().toLowerCase(Locale.ROOT).contains("fader");
  }

  private static boolean isInputSend(String family, int zeroBasedIndex, ControlInstance control) {
    String expectedGroup = "aux".equals(family) ? "kInputAUX" : "kInputToMix";
    Matcher send = SEND_PATTERN.matcher(control.getSubcontrol());
    return expectedGroup.equalsIgnoreCase(control.getGroup())
        && send.matches()
        && send.group(1).equalsIgnoreCase(family)
        && Integer.parseInt(send.group(2)) == zeroBasedIndex + 1;
  }

  private static String roleLabel(Context context) {
    String label = context.getLabel();
    return label == null || label.isBlank() ? context.getId() : label;
  }

  private static int compareRoleIds(String left, String right) {
    String[] leftParts = left.split("\\.");
    String[] rightParts = right.split("\\.");
    int family = leftParts[0].compareTo(rightParts[0]);
    if (family != 0) {
      return family;
    }
    return Integer.compare(Integer.parseInt(leftParts[1]), Integer.parseInt(rightParts[1]));
  }
}
