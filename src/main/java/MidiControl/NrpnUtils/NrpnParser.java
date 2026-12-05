package MidiControl.NrpnUtils;

import javax.sound.midi.ShortMessage;

public class NrpnParser {
  private volatile int midiChannel = -1;

  private int currentMsb = -1;
  private int currentLsb = -1;
  private int currentValueMsb = -1;
  private int currentValueLsb = -1;

  private boolean hasMsb = false;
  private boolean hasLsb = false;
  private boolean hasValueMsb = false;
  private boolean hasValueLsb = false;

  public void setMidiChannel(int channel) {
    midiChannel = channel < 0 ? -1 : Math.min(15, Math.max(0, channel));
  }

  /**
   * Parse a CC ShortMessage and return a complete NRPN event if available. Otherwise return null.
   */
  public NrpnMessage parse(ShortMessage msg) {
    if (midiChannel >= 0 && msg.getChannel() != midiChannel) {
      return null;
    }

    int cc = msg.getData1();
    int data = msg.getData2();

    switch (cc) {
      case 99: // NRPN MSB
        // If we already had a pending NRPN, emit it before starting a new one
        if (hasMsb && hasLsb && hasValueMsb) {
          NrpnMessage result = buildMessage();
          reset();
          // Start new NRPN
          currentMsb = data;
          hasMsb = true;
          return result;
        }
        currentMsb = data;
        hasMsb = true;
        break;

      case 98: // NRPN LSB
        currentLsb = data;
        hasLsb = true;
        break;

      case 6: // Data Entry MSB
        currentValueMsb = data;
        hasValueMsb = true;
        break;

      case 38: // Data Entry LSB
        currentValueLsb = data;
        hasValueLsb = true;

        // Full 14-bit NRPN complete
        if (!hasValueMsb) {
          reset();
          return null;
        }
        NrpnMessage result = buildMessage();
        reset();
        return result;

      default:
        if (hasMsb && hasLsb && hasValueMsb) {
          NrpnMessage fallback = buildMessage();
          reset();
          return fallback;
        }
        break;
    }

    return null;
  }

  private NrpnMessage buildMessage() {
    int value = (currentValueMsb << 7) | (hasValueLsb ? currentValueLsb : 0);
    return new NrpnMessage(currentMsb, currentLsb, value);
  }

  private void reset() {
    hasMsb = hasLsb = hasValueMsb = hasValueLsb = false;
    currentMsb = currentLsb = currentValueMsb = currentValueLsb = -1;
  }
}
