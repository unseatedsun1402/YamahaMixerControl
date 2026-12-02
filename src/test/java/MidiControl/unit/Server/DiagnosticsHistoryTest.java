package MidiControl.unit.Server;

import MidiControl.Server.DiagnosticsHistory;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class DiagnosticsHistoryTest {
    @BeforeEach
    void clearHistory() {
        DiagnosticsHistory.clear();
    }

    @Test
    void storesTelemetrySnapshotsAndServerEvents() {
        DiagnosticsHistory.addTelemetry(
                "{\"type\":\"telemetry\",\"payload\":{\"averagein\":12}}");

        JsonObject event = new JsonObject();
        event.addProperty("type", "server-event");
        JsonObject payload = new JsonObject();
        payload.addProperty("category", "ACCESS");
        payload.addProperty("message", "Connected");
        event.add("payload", payload);
        DiagnosticsHistory.addEvent(event);

        JsonObject snapshot = DiagnosticsHistory.snapshot();

        assertEquals(1, snapshot.getAsJsonArray("telemetry").size());
        assertEquals(12, snapshot.getAsJsonArray("telemetry")
                .get(0).getAsJsonObject().get("averagein").getAsInt());
        assertEquals(1, snapshot.getAsJsonArray("events").size());
        assertEquals("ACCESS", snapshot.getAsJsonArray("events")
                .get(0).getAsJsonObject()
                .getAsJsonObject("payload").get("category").getAsString());
    }

    @Test
    void telemetryHistoryIsBounded() {
        for (int i = 0; i < 60; i++) {
            DiagnosticsHistory.addTelemetry(
                    "{\"type\":\"telemetry\",\"payload\":{\"timestamp\":" + i + "}}");
        }

        var telemetry = DiagnosticsHistory.snapshot().getAsJsonArray("telemetry");
        assertEquals(50, telemetry.size());
        assertEquals(10, telemetry.get(0).getAsJsonObject().get("timestamp").getAsInt());
        assertEquals(59, telemetry.get(49).getAsJsonObject().get("timestamp").getAsInt());
    }
}
