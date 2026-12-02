package MidiControl.MidiDeviceManager.Simulator;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

final class SimulatorTransport {
  static final long MIDI_DIN_BITS_PER_SECOND = 33_125L;
  static final int MIDI_DIN_BITS_PER_BYTE = 10;

  record Configuration(
      int incomingCapacity,
      int outgoingCapacity,
      long tickNanos,
      int incomingPerTick,
      int outgoingPerTick,
      long incomingBitsPerSecond,
      int incomingBitsPerByte) {}

  record Snapshot(
      long incomingAccepted,
      long incomingRejected,
      long incomingRateRejected,
      long outgoingAccepted,
      long outgoingRejected,
      int incomingQueued,
      int outgoingQueued,
      long incomingProcessed,
      long outgoingProcessed) {}

  private final Logger logger;
  private final String name;
  private final Consumer<byte[]> incomingProcessor;
  private final Consumer<byte[]> outgoingPublisher;
  private final LongAdder incomingAccepted = new LongAdder();
  private final LongAdder incomingRejected = new LongAdder();
  private final LongAdder incomingRateRejected = new LongAdder();
  private final LongAdder outgoingAccepted = new LongAdder();
  private final LongAdder outgoingRejected = new LongAdder();
  private final LongAdder incomingProcessed = new LongAdder();
  private final LongAdder outgoingProcessed = new LongAdder();
  private final ScheduledExecutorService scheduler;

  private volatile ArrayBlockingQueue<byte[]> incomingQueue;
  private volatile ArrayBlockingQueue<byte[]> outgoingQueue;
  private volatile Configuration configuration;
  private volatile long incomingBusyUntilNs;
  private ScheduledFuture<?> drainTask;

  SimulatorTransport(
      String name,
      Configuration configuration,
      Consumer<byte[]> incomingProcessor,
      Consumer<byte[]> outgoingPublisher) {
    this.logger = Logger.getLogger(name + "SimulatorTransport");
    this.name = name;
    this.incomingProcessor = incomingProcessor;
    this.outgoingPublisher = outgoingPublisher;
    this.scheduler =
        Executors.newSingleThreadScheduledExecutor(
            task -> {
              Thread thread = new Thread(task, name + "SimulatorTransport");
              thread.setDaemon(true);
              return thread;
            });
    configure(configuration);
  }

  synchronized void configure(Configuration next) {
    if (next.incomingCapacity() < 1
        || next.outgoingCapacity() < 1
        || next.tickNanos() < 1
        || next.incomingPerTick() < 1
        || next.outgoingPerTick() < 1
        || next.incomingBitsPerSecond() < 0
        || next.incomingBitsPerByte() < 1) {
      throw new IllegalArgumentException("Simulator transport configuration must be positive");
    }
    if (drainTask != null) {
      drainTask.cancel(false);
    }
    configuration = next;
    incomingQueue = new ArrayBlockingQueue<>(next.incomingCapacity());
    outgoingQueue = new ArrayBlockingQueue<>(next.outgoingCapacity());
    incomingBusyUntilNs = 0;
    resetCounters();
    drainTask =
        scheduler.scheduleAtFixedRate(
            this::drain, next.tickNanos(), next.tickNanos(), TimeUnit.NANOSECONDS);
  }

  boolean offerIncoming(byte[] message) {
    if (message == null) return false;
    long now = System.nanoTime();
    synchronized (this) {
      if (configuration.incomingBitsPerSecond() > 0 && now < incomingBusyUntilNs) {
        incomingRejected.increment();
        incomingRateRejected.increment();
        throw new IllegalStateException(
            name
                + " simulator incoming wire rate exceeded "
                + configuration.incomingBitsPerSecond()
                + " bps");
      }
      if (!incomingQueue.offer(message.clone())) {
        incomingRejected.increment();
        throw new IllegalStateException(name + " simulator TX buffer full");
      }
      if (configuration.incomingBitsPerSecond() > 0) {
        long wireNanos =
            (message.length * configuration.incomingBitsPerByte() * TimeUnit.SECONDS.toNanos(1))
                / configuration.incomingBitsPerSecond();
        incomingBusyUntilNs = now + Math.max(1L, wireNanos);
      }
    }
    incomingAccepted.increment();
    return true;
  }

  boolean offerOutgoing(byte[] message) {
    if (message == null) return false;
    if (!outgoingQueue.offer(message.clone())) {
      outgoingRejected.increment();
      return false;
    }
    outgoingAccepted.increment();
    return true;
  }

  Snapshot snapshot() {
    return new Snapshot(
        incomingAccepted.sum(),
        incomingRejected.sum(),
        incomingRateRejected.sum(),
        outgoingAccepted.sum(),
        outgoingRejected.sum(),
        incomingQueue.size(),
        outgoingQueue.size(),
        incomingProcessed.sum(),
        outgoingProcessed.sum());
  }

  synchronized void reset() {
    incomingQueue.clear();
    outgoingQueue.clear();
    incomingBusyUntilNs = 0;
    resetCounters();
  }

  private void drain() {
    try {
      Configuration current = configuration;
      drainIncoming(current.incomingPerTick());
      drainOutgoing(current.outgoingPerTick());
    } catch (RuntimeException exception) {
      logger.log(Level.WARNING, "Simulator transport drain failed", exception);
    }
  }

  private void drainIncoming(int limit) {
    for (int i = 0; i < limit; i++) {
      byte[] message = incomingQueue.poll();
      if (message == null) return;
      try {
        incomingProcessor.accept(message);
        incomingProcessed.increment();
      } catch (RuntimeException exception) {
        logger.log(Level.WARNING, "Simulator request processing failed", exception);
      }
    }
  }

  private void drainOutgoing(int limit) {
    for (int i = 0; i < limit; i++) {
      byte[] message = outgoingQueue.poll();
      if (message == null) return;
      try {
        outgoingPublisher.accept(message);
        outgoingProcessed.increment();
      } catch (RuntimeException exception) {
        logger.log(Level.WARNING, "Simulator response publishing failed", exception);
      }
    }
  }

  private void resetCounters() {
    incomingAccepted.reset();
    incomingRejected.reset();
    incomingRateRejected.reset();
    outgoingAccepted.reset();
    outgoingRejected.reset();
    incomingProcessed.reset();
    outgoingProcessed.reset();
  }
}
