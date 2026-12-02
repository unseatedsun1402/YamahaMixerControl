package MidiControl.MidiDeviceManager;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

import MidiControl.SysexUtils.SysexParser;

public class MidiSendEngine implements MidiIngressListener {

    public enum ThroughputProfile {
        SAFE_DIN (3125, 2L, 98, 4),
        FAST_USB (40000, 2L, 512, 1),
        FAST_RTP (80000, 1L, 1024, 0);

        final int bytesPerSecond;
        final long pollDelay;
        final int burstBytes;
        final int interMessageSilence;

        ThroughputProfile(int bps, long pollDelay, int burstcap, int interMessageSilence) {
            this.bytesPerSecond = bps;
            this.pollDelay = pollDelay;
            this.burstBytes = burstcap;
            this.interMessageSilence = interMessageSilence;
        }
    }

    private static final Logger logger = Logger.getLogger(MidiSendEngine.class.getName());
    private static volatile boolean debug = false;
    private static final int PRIORITY_QUEUE_CAPACITY = 64;

    private final MidiOutput midiOut;

    private final ArrayBlockingQueue<byte[]> priorityLane;
    private final ArrayBlockingQueue<byte[]> normalLane;
    private final ArrayBlockingQueue<byte[]> realtimeLane;

    private final Object sysexLock = new Object();
    private final LinkedHashMap<Long, byte[]> pendingSysex;
    private final int pendingSysexCapacity;

    private final CoalesceEngine coalesceEngine;

    private final ExecutorService worker;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile ThroughputProfile profile = ThroughputProfile.SAFE_DIN;
    private volatile long lastNonRealtimeSendNs = 0L;

    private final Object tokenLock = new Object();
    private double tokens;
    private long lastRefillNs;

    private final MidiTelemetry telemetry;

    private long ingressWindowStartNs;
    private long ingressBytesInWindow;
    private double ingressBpsEwma;
    private boolean ingressEstimateInitialized;

    private static final long INGRESS_WINDOW_NS = 500_000_000L;
    private static final double INGRESS_EWMA_ALPHA = 0.25;

    public MidiSendEngine(MidiOutput out, int queueCapacity, int sysexCapacity) {
        this.midiOut = out;
        this.priorityLane = new ArrayBlockingQueue<>(PRIORITY_QUEUE_CAPACITY);
        this.normalLane = new ArrayBlockingQueue<>(queueCapacity);
        this.realtimeLane = new ArrayBlockingQueue<>(64);
        this.telemetry = new MidiTelemetry(this);

        this.pendingSysexCapacity = Math.max(1, sysexCapacity);
        this.pendingSysex = new LinkedHashMap<>(this.pendingSysexCapacity, 0.75f, false);
        this.coalesceEngine = new CoalesceEngine();

        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "midi-send-worker");
            t.setDaemon(true);
            return t;
        });

        long now = System.nanoTime();
        synchronized (tokenLock) {
            this.tokens = 0.0;
            this.lastRefillNs = now;
            this.ingressWindowStartNs = now;
            this.ingressBytesInWindow = 0;
            this.ingressBpsEwma = 0.0;
            this.ingressEstimateInitialized = false;
        }
    }

    public static void enableDebug() { debug = true; }

    public void setThroughputProfile(ThroughputProfile p) {
        this.profile = p;
        logger.info("Throughput profile set to " + p);
    }

    public ThroughputProfile getThroughputProfile() {
        return profile;
    }

    public MidiTelemetry getTelemetry() {
        return telemetry;
    }

    public boolean offer(byte[] msg) {
        if (isRealtime(msg)) {
            logger.info("Realtime message - skipping sysex buffer: " + SysexParser.bytesToHex(msg));
            return offerTracked(realtimeLane, msg);
        }
        return offerTracked(normalLane, msg);
    }

    public boolean offerPriority(byte[] msg) {
        if (isRealtime(msg)) {
            return offerTracked(realtimeLane, msg);
        }
        return offerTracked(priorityLane, msg);
    }

    private boolean offerTracked(BlockingQueue<byte[]> lane, byte[] msg) {
        boolean accepted = lane.offer(msg);
        if (accepted) {
            telemetry.enqueued(msg.length);
        } else {
            telemetry.dropped(msg.length);
        }
        return accepted;
    }

    public void start() {
        if (!running.compareAndSet(false, true)) return;
        worker.execute(this::runLoop);
    }

    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        worker.shutdownNow();
        lastNonRealtimeSendNs = 0L;
        realtimeLane.clear();
        priorityLane.clear();
        normalLane.clear();
        synchronized (sysexLock) {
            pendingSysex.clear();
        }
    }

    private void runLoop() {
        while (running.get()) {
            try {
                byte[] msg = pollNext();
                if (msg == null) continue;

                sendWithPacing(msg);
                } 
            catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                logger.warning("Failed to send MIDI: " + e.getMessage());
            }
        }
    }

    private byte[] pollNext() throws InterruptedException {
        byte[] rt = realtimeLane.poll();
        if (rt != null) return rt;
        byte[] priority = priorityLane.poll();
        if (priority != null) return priority;
        byte[] sx = pollCoalescedSysex();
        if (sx != null) return sx;
        byte[] normal = normalLane.poll(250, TimeUnit.MICROSECONDS);
        if (normal != null) return normal;
        rt = realtimeLane.poll();
        if (rt != null) return rt;
        return priorityLane.poll();
    }

    private byte[] pollCoalescedSysex() {
        synchronized (sysexLock) {
            Iterator<Map.Entry<Long, byte[]>> it = pendingSysex.entrySet().iterator();
            if (!it.hasNext()) return null;
            Map.Entry<Long, byte[]> e = it.next();
            byte[] msg = e.getValue();
            it.remove();
            return msg;
        }
    }

    private boolean tryCoalesceSysex(byte[] msg) {
        if (!isSysexFramed(msg)) return false;

        long key = coalesceEngine.getKey(msg);
        if (key == -1L) return false;

        synchronized (sysexLock) {
            if (!pendingSysex.containsKey(key) && pendingSysex.size() >= pendingSysexCapacity) {
                Iterator<Map.Entry<Long, byte[]>> it = pendingSysex.entrySet().iterator();
                if (it.hasNext()) {
                    Map.Entry<Long, byte[]> evicted = it.next();
                    byte[] dropped = evicted.getValue();
                    it.remove();
                    if (dropped != null) telemetry.dropped(dropped.length);
                }
            }
            if (debug) {
                if (pendingSysex.containsKey(key)) logger.info("Coalescing key:" + key);
            }
            pendingSysex.put(key, msg);
        }
        return true;
    }

    private void sendWithPacing(byte[] msg) throws Exception {
        int cost = msg.length;
        boolean transmitted = false;

        try {
            waitForTokens(cost);
            enforceInterMessageSilence(msg);

            midiOut.sendMessage(msg);
            transmitted = true;

            if (!isRealtime(msg)) {
                lastNonRealtimeSendNs = System.nanoTime();
            }

            consumeTokens(cost);
            telemetry.sent(cost);
        } finally {
            if (!transmitted) {
                telemetry.failed(cost);
            }
        }
    }

    private void enforceInterMessageSilence(byte[] msg) throws InterruptedException {
        // Don't delay MIDI realtime messages (0xF8..0xFF); they are allowed to interleave.
        if (isRealtime(msg)) return;

        int gapMs = profile.interMessageSilence;
        if (gapMs <= 0) return;

        long gapNs = gapMs * 1_000_000L;

        long now = System.nanoTime();
        long since = now - lastNonRealtimeSendNs;

        if (lastNonRealtimeSendNs != 0L && since < gapNs) {
            long remaining = gapNs - since;

            LockSupport.parkNanos(remaining);
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Interrupted during inter-message silence");
            }
        }
    }

    private void waitForTokens(int bytesNeeded) {
        for (;;) {
            refillTokens();
            int effectiveOutBps = getEffectiveOutBps();
            synchronized (tokenLock) {
                if (tokens >= bytesNeeded) return;

                if (effectiveOutBps <= 0) {
                    LockSupport.parkNanos(2_000_000L);
                    continue;
                }

                double deficit = bytesNeeded - tokens;
                long nanos = (long) ((deficit / effectiveOutBps) * 1_000_000_000L);
                LockSupport.parkNanos(Math.max(100_000L, nanos));
            }
        }
    }

    private void consumeTokens(int bytes) {
        synchronized (tokenLock) {
            tokens -= bytes;
            if (tokens < 0) tokens = 0;
        }
    }

    private void refillTokens() {
        long now = System.nanoTime();
        int effectiveOutBps = getEffectiveOutBps();

        synchronized (tokenLock) {
            long delta = now - lastRefillNs;
            if (delta <= 0) return;

            if (effectiveOutBps > 0) {
                double add = (delta / 1_000_000_000.0) * effectiveOutBps;
                tokens = Math.min(profile.burstBytes, tokens + add);
            } else {
                tokens = Math.min(profile.burstBytes, tokens);
            }

            lastRefillNs = now;
        }
    }

    private int getEffectiveOutBps() {
        ThroughputProfile p = profile;
        if (p == ThroughputProfile.SAFE_DIN) {
            return p.bytesPerSecond;
        }

        long now = System.nanoTime();
        synchronized (tokenLock) {
            updateIngressEstimateLocked(now);
            double in = ingressBpsEwma;
            int eff = (int) Math.floor(p.bytesPerSecond - in);
            return Math.max(0, eff);
        }
    }

    private void updateIngressRate(int byteCount) {
        long now = System.nanoTime();
        synchronized (tokenLock) {
            ingressBytesInWindow += byteCount;
            updateIngressEstimateLocked(now);
        }
    }

    private void updateIngressEstimateLocked(long now) {
        long elapsed = now - ingressWindowStartNs;
        if (elapsed < INGRESS_WINDOW_NS) return;

        double seconds = elapsed / 1_000_000_000.0;
        double bps = ingressBytesInWindow / seconds;
        if (!ingressEstimateInitialized && bps > 0) {
            ingressBpsEwma = bps;
            ingressEstimateInitialized = true;
        } else if (ingressEstimateInitialized) {
            long windows = Math.max(1, elapsed / INGRESS_WINDOW_NS);
            if (ingressBytesInWindow == 0) {
                ingressBpsEwma *= Math.pow(1.0 - INGRESS_EWMA_ALPHA, windows);
            } else {
                ingressBpsEwma = (ingressBpsEwma * (1.0 - INGRESS_EWMA_ALPHA))
                        + (bps * INGRESS_EWMA_ALPHA);
            }
        }
        ingressBytesInWindow = 0;
        ingressWindowStartNs = now;
    }

    public int getSysexQueueRemainingPercent() {
        synchronized (sysexLock) {
            int remaining = priorityLane.remainingCapacity()
                    + normalLane.remainingCapacity()
                    + realtimeLane.remainingCapacity()
                    + pendingSysexCapacity - pendingSysex.size();
            int capacity = priorityLane.size() + priorityLane.remainingCapacity()
                    + normalLane.size() + normalLane.remainingCapacity()
                    + realtimeLane.size() + realtimeLane.remainingCapacity()
                    + pendingSysexCapacity;
            if (capacity <= 0) return 0;
            return (int) ((remaining * 100L) / capacity);
        }
    }

    private static boolean isRealtime(byte[] msg) {
        if (msg.length == 0) return false;
        int b = msg[0] & 0xFF;
        return b >= 0xF8 && b <= 0xFF;
    }

    private static boolean isSysexFramed(byte[] msg) {
        return msg.length >= 2
                && (msg[0] & 0xFF) == 0xF0
                && (msg[msg.length - 1] & 0xFF) == 0xF7;
    }

    public void onBytesReceived(int byteCount) {
        telemetry.received(byteCount);
        updateIngressRate(byteCount);
    }

    public CoalesceEngine getCoalesceEngine() {
        return this.coalesceEngine;
    }

    public int getQueuedMessageCount() {
        int queued = priorityLane.size() + normalLane.size() + realtimeLane.size();
        synchronized (sysexLock) {
            return queued + pendingSysex.size();
        }
    }
}