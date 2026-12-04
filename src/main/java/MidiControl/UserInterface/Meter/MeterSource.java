package MidiControl.UserInterface.Meter;

public enum MeterSource {
  CHANNEL(0),
  EQ_OUT(1),
  COMP_OUT(2),
  COMP_GR(3),
  GATE_OUT(4),
  GATE_GR(5),
  ALL(127),
  IN_PRE_HPF(0),
  IN_PRE_EQ(2),
  IN_POST_DYN2(4),
  IN_DYN1_GR(7),
  ALL_POINT(127),
  UNKNOWN(-1);

  private final int code;

  MeterSource(int code) {
    this.code = code;
  }

  public int getCode() {
    return code;
  }

  public static MeterSource fromInt(int i) {
    for (MeterSource s : values()) if (s.code == i) return s;
    return UNKNOWN;
  }

  public static MeterSource fromInt(int i, int responseModelByte) {
    if ((responseModelByte & 0xFF) == 0x0F) {
      switch (i) {
        case 0:
          return IN_PRE_HPF;
        case 2:
          return IN_PRE_EQ;
        case 4:
          return IN_POST_DYN2;
        case 7:
          return IN_DYN1_GR;
        case 127:
          return ALL_POINT;
        default:
          return UNKNOWN;
      }
    }
    return fromInt(i);
  }

  public static boolean isSupportedForRequest(int modelByte, int category, int source) {
    if ((modelByte & 0xFF) == 0x11) {
      return category == 0
          ? source == 0 || source == 2 || source == 4 || source == 7 || source == 127
          : category == 0x10 && (source == 0 || source == 127);
    }
    if ((modelByte & 0xFF) != 0x1A) {
      return false;
    }
    switch (category) {
      case 0:
        return source >= 0 && source <= 5 || source == 127;
      case 1:
      case 2:
      case 4:
        return source >= 0 && source <= 3 || source == 127;
      case 5:
        return source == 0;
      case 6:
        return source >= 0 && source <= 12 || source == 127;
      default:
        return false;
    }
  }

  public static MeterSource fromName(String name) {
    for (MeterSource source : values()) {
      if (source.name().equalsIgnoreCase(name)) return source;
    }
    return UNKNOWN;
  }
}
