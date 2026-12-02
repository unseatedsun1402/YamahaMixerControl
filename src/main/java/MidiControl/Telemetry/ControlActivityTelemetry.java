package MidiControl.Telemetry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class ControlActivityTelemetry {
  private static final int LIMIT = 10;
  private final ConcurrentHashMap<String, AtomicLong> counts =
      new ConcurrentHashMap<>();

  public ControlActivityTelemetry() {}

  public record Activity(String canonicalId, long updates) {}

  public void record(String canonicalId) {
    if (canonicalId == null || canonicalId.isBlank()) return;
    counts.computeIfAbsent(canonicalId, key -> new AtomicLong()).incrementAndGet();
  }

  public List<Activity> snapshotAndReset() {
    List<Activity> activity = new ArrayList<>();
    for (var entry : counts.entrySet()) {
      long updates = entry.getValue().getAndSet(0);
      if (updates > 0) {
        activity.add(new Activity(entry.getKey(), updates));
      }
    }
    activity.sort(
        Comparator.comparing(Activity::updates).reversed()
            .thenComparing(Activity::canonicalId));
    if (activity.size() > LIMIT) {
      return new ArrayList<>(activity.subList(0, LIMIT));
    }
    return activity;
  }

  public void clear() {
    counts.clear();
  }
}
