package MidiControl.Telemetry;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import com.google.gson.JsonObject;

import MidiControl.MidiDeviceManager.MidiTelemetry;
import MidiControl.Routing.WebSocketEndpoint;
import MidiControl.Server.Rehydration.RehydrationTelemetry;
import MidiControl.Server.DiagnosticsHistory;

public final class SystemTelemetry {

    private static final Logger logger = Logger.getLogger(SystemTelemetry.class.getName());

    private volatile long periodSeconds = 5; //default refresh rate
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile MidiTelemetry midiTelemetry;
    private volatile RehydrationTelemetry rehydrationTelemetry;
    private volatile ScheduledExecutorService scheduler;

    public SystemTelemetry() {}

    public void registerMidiTelemetry(MidiTelemetry telemetry) {
        this.midiTelemetry = telemetry;
        logger.info("Registered Midi Telemetry Engine");
    }

    public void registerRehydrationTelemetry(RehydrationTelemetry telemetry) {
        this.rehydrationTelemetry = telemetry;
        logger.info("Registered Rehydration Telemetry Engine");
    }

    public void start() {
        if (!running.compareAndSet(false, true)) return;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "system-telemetry");
            t.setDaemon(true);
            return t;
        });

        scheduler.scheduleAtFixedRate(
            this::tick,
            periodSeconds,
            periodSeconds,
            TimeUnit.SECONDS
        );
    }

    public void stop() {
        if (!running.compareAndSet(true, false)) return;

        ScheduledExecutorService s = scheduler;
        scheduler = null;
        if (s != null) s.shutdownNow();
    }

    private void tick() {
        MidiTelemetry mt = midiTelemetry;
        if (mt == null) return;

        TelemetryData dto = mt.snapshotAndResetPeriod();

        RehydrationTelemetry rt = rehydrationTelemetry;
        if (rt != null) {
            dto.setInflightTransactions(rt.getOutstandingRequests());
            dto.setTimedOutTransactions(rt.getPeriodTimedOutRequests());

            long rtt = rt.getAvgRequestRttMs();
            if (rtt > 0) {
                dto.setAvgRehydrationRttMs(rtt);
            }
        }

        publish(dto.toJsonString());
    }

    public void publish(String json) {
        if (json == null) return;
        DiagnosticsHistory.addTelemetry(json);
        WebSocketEndpoint.broadcast(json);
    }

    public void publish(JsonObject json) {
        if (json == null) return;
        DiagnosticsHistory.addTelemetryEnvelope(json);
        WebSocketEndpoint.broadcast(json.toString());
    }
}