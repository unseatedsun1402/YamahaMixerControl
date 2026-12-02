package MidiControl.Server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayDeque;
import java.util.Deque;

public final class DiagnosticsHistory {
    private static final int TELEMETRY_LIMIT = 50;
    private static final int EVENT_LIMIT = 100;

    private static final Deque<JsonObject> telemetry = new ArrayDeque<>();
    private static final Deque<JsonObject> events = new ArrayDeque<>();

    private DiagnosticsHistory() {}

    public static synchronized void addTelemetry(String envelopeJson) {
        if (envelopeJson == null) return;
        try {
            JsonObject envelope = JsonParser.parseString(envelopeJson).getAsJsonObject();
            JsonObject payload = envelope.has("payload") && envelope.get("payload").isJsonObject()
                    ? envelope.getAsJsonObject("payload")
                    : new JsonObject();
            telemetry.addLast(payload.deepCopy());
            while (telemetry.size() > TELEMETRY_LIMIT) {
                telemetry.removeFirst();
            }
        } catch (RuntimeException ignored) {
        }
    }

    public static synchronized void addTelemetryEnvelope(JsonObject envelope) {
        if (envelope != null) addTelemetry(envelope.toString());
    }

    public static synchronized void addEvent(JsonObject envelope) {
        if (envelope == null) return;
        events.addLast(envelope.deepCopy());
        while (events.size() > EVENT_LIMIT) {
            events.removeFirst();
        }
    }

    public static synchronized JsonObject snapshot() {
        JsonObject payload = new JsonObject();

        JsonArray telemetryArray = new JsonArray();
        for (JsonObject item : telemetry) telemetryArray.add(item.deepCopy());
        payload.add("telemetry", telemetryArray);

        JsonArray eventArray = new JsonArray();
        for (JsonObject item : events) eventArray.add(item.deepCopy());
        payload.add("events", eventArray);

        return payload;
    }

    public static synchronized void clear() {
        telemetry.clear();
        events.clear();
    }
}
