package MidiControl.unit.Telemetry;

import static org.junit.jupiter.api.Assertions.*;

import MidiControl.MidiDeviceManager.MidiTelemetry;
import MidiControl.Telemetry.TelemetryData;
import org.junit.jupiter.api.Test;

public class MidiTelemetryTest {

  @Test
  public void activitySnapshotIsRankedAndReset() {
    MidiTelemetry telemetry = new MidiTelemetry(new FakeSendEngine(100));
    telemetry.recordControlActivity("kInputFader.kFader.0");
    telemetry.recordControlActivity("kInputFader.kFader.1");
    telemetry.recordControlActivity("kInputFader.kFader.0");

    var snapshot = telemetry.snapshotAndResetPeriod().getActiveControls();

    assertEquals(2, snapshot.size());
    assertEquals("kInputFader.kFader.0", snapshot.get(0).canonicalId());
    assertEquals(2, snapshot.get(0).updates());
    assertTrue(telemetry.snapshotAndResetPeriod().getActiveControls().isEmpty());
  }

  @Test
  public void activityStateIsScopedToTelemetryInstance() {
    MidiTelemetry first = new MidiTelemetry(new FakeSendEngine(100));
    MidiTelemetry second = new MidiTelemetry(new FakeSendEngine(100));

    first.recordControlActivity("kInputFader.kFader.0");

    assertEquals(1, first.snapshotAndResetPeriod().getActiveControls().size());
    assertTrue(second.snapshotAndResetPeriod().getActiveControls().isEmpty());
  }

  @Test
  public void sentAndReceivedUpdateSessionPeakInflight() {
    MidiTelemetry t = new MidiTelemetry(new FakeSendEngine(75));

    t.enqueued(10);
    t.enqueued(5);
    t.sent(8);

    assertEquals(15, t.getPeakInflightSession());
  }

  @Test
  public void droppedUpdatesSessionPeak() {
    MidiTelemetry t = new MidiTelemetry(new FakeSendEngine(60));

    t.dropped(2);
    t.dropped(1);
    t.dropped(5);

    assertEquals(5, t.getPeakDroppedSession());
  }

  @Test
  public void snapshotUsesPeriodPeaksAndResetsPeriodOnly() {
    FakeSendEngine engine = new FakeSendEngine(42);
    MidiTelemetry t = new MidiTelemetry(engine);

    t.enqueued(100);
    t.sent(40);
    t.dropped(12);

    TelemetryData s1 = t.snapshotAndResetPeriod();

    assertEquals(100, s1.getInFlightBytes());
    assertEquals(12, s1.getMessagesDropped());
    assertEquals(42, s1.getRemainingCapacity());

    t.enqueued(5);
    t.dropped(2);

    TelemetryData s2 = t.snapshotAndResetPeriod();

    assertEquals(65, s2.getInFlightBytes());
    assertEquals(2, s2.getMessagesDropped());

    assertEquals(100, t.getPeakInflightSession());
    assertEquals(12, t.getPeakDroppedSession());
  }

  @Test
  public void snapshotAveragesAreNonNegativeAndCombinedIsAtLeastComponents() {
    MidiTelemetry t = new MidiTelemetry(new FakeSendEngine(100));

    t.enqueued(20);
    t.sent(20);
    t.received(10);

    TelemetryData s = t.snapshotAndResetPeriod();

    assertTrue(s.getAvgOut() >= 0);
    assertTrue(s.getAvgIn() >= 0);
    assertTrue(s.getAvgCombined() >= 0);
    assertTrue(s.getAvgCombined() >= s.getAvgOut());
    assertTrue(s.getAvgCombined() >= s.getAvgIn());
  }

  @Test
  public void snapshotReadsSysexRemainingPercentEachTime() {
    FakeSendEngine engine = new FakeSendEngine(33);
    MidiTelemetry t = new MidiTelemetry(engine);

    TelemetryData s1 = t.snapshotAndResetPeriod();
    assertEquals(33, s1.getRemainingCapacity());

    engine.setRemainingPercent(80);

    TelemetryData s2 = t.snapshotAndResetPeriod();
    assertEquals(80, s2.getRemainingCapacity());
  }

  @Test
  public void incomingTrafficDoesNotFulfillOutboundMessages() {
    MidiTelemetry t = new MidiTelemetry(new FakeSendEngine(100));

    t.enqueued(58);
    t.received(58);

    TelemetryData snapshot = t.snapshotAndResetPeriod();

    assertEquals(58, snapshot.getInFlightBytes());
    assertEquals(58, t.getPeakInflightSession());
  }

  @Test
  public void snapshotReportsBacklogUntilItIsTransmitted() {
    MidiTelemetry t = new MidiTelemetry(new FakeSendEngine(100));

    t.enqueued(58);

    assertEquals(58, t.snapshotAndResetPeriod().getInFlightBytes());
    assertEquals(58, t.snapshotAndResetPeriod().getInFlightBytes());

    t.sent(58);

    assertEquals(0, t.snapshotAndResetPeriod().getInFlightBytes());
  }
}
