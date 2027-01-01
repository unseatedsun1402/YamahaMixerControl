package MidiControl.unit;

import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SimpleOscTest {
    
    @Test
    void testProfileCanBeLoadedFromJsonString() {
        // Create a minimal X32-like profile JSON
        String json = """
            {
              "schemaVersion": "1.0.0",
              "profileId": "behringer.x32.osc",
              "displayName": "Behringer X32",
              "device": {
                "manufacturer": "Behringer",
                "model": "X32",
                "compatibleFamilies": ["M32"],
                "minimumFirmware": "4.0"
              },
              "protocol": {
                "name": "OSC",
                "transport": "UDP",
                "port": 10023,
                "oscVersion": "1.0",
                "serverInfoAddress": "/info",
                "serverExtendedInfoAddress": "/xinfo",
                "remoteUpdates": {
                  "address": "/xremote",
                  "leaseSeconds": 10,
                  "maximumClients": 4
                }
              },
              "dimensions": {
                "channel": {
                  "sourceField": "channelIndex",
                  "sourceMinimum": 0,
                  "sourceMaximum": 31,
                  "offset": 1,
                  "targetMinimum": 1,
                  "targetMaximum": 32,
                  "format": "02d"
                }
              },
              "valueCodecs": {
                "controlPositionFloat": {
                  "oscTypeTag": "f",
                  "input": "(value - min) / (max - min)",
                  "clamp": [0.0, 1.0],
                  "targetQuantization": "The console rounds to the nearest supported value for the OSC parameter."
                },
                "booleanInt": {
                  "oscTypeTag": "i",
                  "input": "Boolean value or a source control with min=0 and max=1.",
                  "falseValue": 0,
                  "trueValue": 1
                }
              },
              "canonicalControls": [
                {
                  "group": "kInputOn",
                  "subcontrol": "kChannelOn",
                  "instanceCount": 32,
                  "minValue": 0,
                  "maxValue": 1,
                  "defaultValue": 1,
                  "step": 1
                }
              ],
              "bindings": [
                {
                  "id": "input.channel.on",
                  "canonicalIdTemplate": "kInputOn.kChannelOn.{channel}",
                  "selector": {
                    "viewTypes": ["channel-detail-view"],
                    "uiGroup": "input.control",
                    "logicId": "CHANNEL_ON",
                    "controlRole": "INPUT_CHANNEL_ON"
                  },
                  "addressTemplate": "/ch/{channel}/mix/on",
                  "dimensions": ["channel"],
                  "readResponseTypeTag": "i",
                  "write": {"typeTag": "i", "valueCodec": "booleanInt"}
                }
              ]
            }
            """;
        
        // Test that it can be parsed
        DeskProfile profile = DeskProfileLoader.loadFromString(json);
        
        assertNotNull(profile);
        assertEquals("behringer.x32.osc", profile.profileId);
        assertEquals("Behringer X32", profile.displayName);
        assertEquals("OSC", profile.protocol.name);
        assertEquals("UDP", profile.protocol.transport);
        assertEquals(10023, profile.protocol.port);
        assertEquals("/xinfo", profile.protocol.serverExtendedInfoAddress);
        assertEquals("/xremote", profile.protocol.remoteUpdates.address);
    }
    
    @Test
    void testOscTransportConnectionStatusEnum() {
        // Test that the ConnectionStatus enum works correctly
        MidiControl.Osc.OscTransport.ConnectionStatus[] statuses = 
            MidiControl.Osc.OscTransport.ConnectionStatus.values();
        
        assertEquals(5, statuses.length);
        assertEquals(MidiControl.Osc.OscTransport.ConnectionStatus.DISCONNECTED, statuses[0]);
        assertEquals(MidiControl.Osc.OscTransport.ConnectionStatus.CONNECTING, statuses[1]);
        assertEquals(MidiControl.Osc.OscTransport.ConnectionStatus.CONNECTED, statuses[2]);
        assertEquals(MidiControl.Osc.OscTransport.ConnectionStatus.VERIFIED, statuses[3]);
        assertEquals(MidiControl.Osc.OscTransport.ConnectionStatus.UNREACHABLE, statuses[4]);
    }
}
