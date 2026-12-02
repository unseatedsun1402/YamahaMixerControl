package MidiControl.MidiDeviceManager.Simulator;

public record SimulatorTransportSnapshot(
    long incomingAccepted,
    long incomingRejected,
    long incomingRateRejected,
    long outgoingAccepted,
    long outgoingRejected,
    int incomingQueued,
    int outgoingQueued,
    long incomingProcessed,
    long outgoingProcessed) {}
