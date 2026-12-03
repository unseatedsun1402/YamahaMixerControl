package MidiControl.Controls;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Logger;

import MidiControl.ControlServer.CanonicalInputEvent;
import MidiControl.NrpnUtils.NrpnMapping;
import MidiControl.NrpnUtils.NrpnMessage;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.UserInterface.ChannelName.ChannelNameAssembler;

public class ControlInstance {

    private final SubControl parent;
    private final int index;
    private static boolean debug = false;

    private final Map<Integer,ControlListener> listeners = new ConcurrentHashMap<>();

    private volatile int value;
    private final String canonicalId;
    private NrpnMapping nrpnMapping;
    private SysexMapping sysexMapping;
    private static Logger logger = Logger.getLogger(ControlInstance.class.getName());
    private int priority = 3;
    private int canonMax = 1;
    private int canonMin = 0;
    private byte[] lastSysex = {};
    private Consumer<String> activityRecorder = ignored -> {};
    private final AtomicInteger pendingProbeResponses = new AtomicInteger();

    public static void enableDebug(){
        debug = true;
    }

    public static void disableDebug(){
        debug = false;
    }

    public ControlInstance(SubControl parent,
                        int index,
                        SysexMapping sysex,
                        NrpnMapping nrpn) {
        this.parent = parent;
        this.index = index;
        this.sysexMapping = sysex;
        this.nrpnMapping = nrpn;
        this.canonicalId =
            parent.getParentGroup().getName() + "." +
            parent.getName() + "." +
            index;
        if(sysex != null){
            this.priority= sysex.priority;
            this.canonMax=this.getMax();
            this.canonMin=this.getMin();
        }
    }

    public ControlInstance(String canonicalID, int index,SysexMapping sysex,NrpnMapping nrpn) {
        this.parent = null;
        this.index = index;
        this.sysexMapping = sysex;
        this.nrpnMapping = nrpn;
        this.canonicalId = canonicalID;
        if (sysexMapping !=null){
            this.priority= sysex.priority;
            this.canonMax=this.getMax();
            this.canonMin=this.getMin();
        }
    }
    
    public byte getResolution() {
            int range = getMax() - getMin();

            if (range <= 127) return (byte)0x0F;        // 7-bit
            if (range <= 1023) return (byte) 0xF0;      // 10-bit
            return (byte)0xFF;                          // 14-bit
        }
    
    public int getPriority(){
        return this.priority;
    }

    public void setPriority(int priority){
        this.priority = priority;
    }

    public void addListener(ControlListener listener) {
        listeners.put(listener.hashCode(), listener);
        if(debug)logger.fine(String.format("Created a new listener @%d for %s @%d",
         listener.hashCode(), this.canonicalId,this.hashCode()));
    }

    public void removeListener(ControlListener listener) {
        listeners.remove(listener.hashCode());
    }

    public int extractValue(CanonicalInputEvent event) {
        return switch (event.getType()) {
            case SYSEX -> sysexMapping.extractValue(event.getSysexData());
            case NRPN  -> {
                NrpnMessage eventnrpn = event.getNrpn();
                yield toCanonicalValue(eventnrpn.value);
            }
            case CC    -> event.getCc().getData2();
        };
    }

    public int toCanonicalValue(int rawValue) {
        NrpnMapping mapping = this.getNrpn().get();
        int min = 0;
        int max = mapping.getMax();
        if (max == min) return canonMin;

        double normalized = (double)(rawValue - min) / (max - min);
        double result = canonMin + normalized * (canonMax - canonMin);

        if(debug)logger.fine(String.format("%s scaling NRPN -> canonical: raw=%d -> %.2f",
            canonicalId, rawValue, result
        ));

        return (int)Math.round(result);
    }

    public int toNrpnValue(int canonicalValue, int min, int max) {
        if (canonMax == canonMin) return min;

        double normalized = (double)(canonicalValue - canonMin) / (double)(canonMax - canonMin);
        double result = min + normalized * (max - min);

        if(debug)logger.fine(String.format("%s scaling canonical -> NRPN: canonical %d -> %.2f",
            canonicalId, canonicalValue, result
        ));

        return (int)Math.round(result);
    }

    public int getIndex() {
        return index;
    }

    public int getValue() {
        return this.value;
    }

    public int updateValue(int value) {
        boolean changed = this.value != value;
        boolean probeResponse = pendingProbeResponses.get() > 0;

        if (!changed && !probeResponse) {
            return this.value;
        }

        this.value = value;
        if (changed && !probeResponse) {
            activityRecorder.accept(this.canonicalId);
        }


        for (ControlListener l : listeners.values()) {
            l.onControlChanged(this, value);
            if(debug) logger.fine(String.format("UPDATE CONTROLINST %s @%d -> VAL %d listener @%d",this.canonicalId, this.hashCode(),value,l.hashCode()));
        }

        return this.value;
    }

    public void beginProbeResponse() {
        pendingProbeResponses.incrementAndGet();
    }

    public void endProbeResponse() {
        pendingProbeResponses.updateAndGet(value -> Math.max(0, value - 1));
    }

    public void setActivityRecorder(Consumer<String> activityRecorder) {
        this.activityRecorder =
            activityRecorder == null ? ignored -> {} : activityRecorder;
    }

    public SysexMapping getSysex() {
        return sysexMapping;
    }

    public Optional<NrpnMapping> getNrpn() {
        return Optional.ofNullable(nrpnMapping);
    }

    public void setNrpn(NrpnMapping nrpn) {
        this.nrpnMapping = nrpn;
    }

    public String getCanonicalId() {
        return this.canonicalId;
    }

    public SubControl getParent() {
        return parent;
    }

    public List<byte[]> buildMidiRequest() {
        byte[] msg = sysexMapping.buildRequestMessage(this.index);
        return List.of(msg);
    }

    public List<byte[]> buildSysexChange(int val) {
        byte[] msg = sysexMapping.buildChangeMessage(val, this.index);
        return List.of(msg);
    }

    public List<byte[]> buildNrpnChange(int val){
        if (getNrpn().isPresent()) {
            NrpnMapping mapping = getNrpn().get();
            return getNrpn().get().buildNrpnBytes(toNrpnValue(val, mapping.getMin(), mapping.getMax()));
        }
        return null;
    }

    public boolean hasChangeMapping() {
        if (this.sysexMapping.getParameter_change_format() != null) { return true; }
        return false;
    }

    public boolean hasRequestMapping() {
        if (this.sysexMapping.getParameter_request_format() != null) { return true; }
        return false;
    }

    public void setValue(int val) {
        this.value = val;
    }

    public String getGroup() {
        return parent.getParentGroup().getName();
    }

    public String getSubcontrol() {
        return parent.getName();
    }

    public int getInstanceIndex() {
        return this.index;
    }

    public int getMin() {
        return sysexMapping.getMin_value();
    }

    public int getMax() {
        return sysexMapping.getMax_value();
    }

    public void removeListener(ChannelNameAssembler channelNameAssembler) {
        if(listeners.remove(channelNameAssembler.hashCode()) != null) {
            if(debug)logger.info("Removed listener @"+channelNameAssembler.hashCode());
        }
       
    }

    public void setLastSysex(byte[] bytes){
        this.lastSysex = bytes;
    }

    public byte[] getLastSysex(){
        return lastSysex;
    }
}
