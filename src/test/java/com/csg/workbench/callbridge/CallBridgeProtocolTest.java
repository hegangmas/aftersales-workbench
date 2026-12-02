package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

class CallBridgeProtocolTest {
    @Test
    void parsesCompatiblePhoneEvents() {
        PhoneEventParser.Parsed heartbeat = PhoneEventParser.parse(
            "{\"event\":\"heartbeat\",\"batteryLevel\":85,\"isCharging\":true,\"pendingUploads\":2}");
        assertEquals("heartbeat", heartbeat.event);
        assertEquals(Integer.valueOf(85), heartbeat.batteryLevel);
        assertEquals(Boolean.TRUE, heartbeat.charging);
        assertEquals(Integer.valueOf(2), heartbeat.pendingUploads);
        assertEquals("在线空闲", heartbeat.stateText);

        PhoneEventParser.Parsed ringing = PhoneEventParser.parse("{\"type\":\"incoming_call\",\"number\":\"138-0013-8000\"}");
        assertEquals("ringing", ringing.event);
        assertEquals("13800138000", ringing.phone);
        assertEquals("来电振铃", ringing.stateText);

        PhoneEventParser.Parsed ack = PhoneEventParser.parse("{\"state\":\"dial_ack\",\"phone\":\"13900001111\"}");
        assertEquals("dial_ack", ack.event);
        assertEquals("13900001111", ack.phone);

        PhoneEventParser.Parsed idle = PhoneEventParser.parse("{\"status\":\"IDLE\"}");
        assertEquals("idle", idle.event);
        assertEquals("", idle.phone);
    }

    @Test
    void androidPingIsAnApplicationHeartbeat() {
        PhoneEventParser.Parsed ping = PhoneEventParser.parse(
            "{\"event\":\"ping\",\"batteryLevel\":77,\"isCharging\":true,\"pendingUploads\":2}");
        assertEquals("heartbeat", ping.event);
        assertEquals(Integer.valueOf(77), ping.batteryLevel);
        assertEquals(Integer.valueOf(2), ping.pendingUploads);
        assertEquals("拨号失败", PhoneEventParser.parse("{\"event\":\"dial_failed\"}").stateText);
    }

    @Test
    void emptyApiKeyAllowsAndConfiguredKeyChecksHeaderOrQuery() {
        assertFalse(CallBridgeApiKeys.allows("", null, null));
        assertFalse(CallBridgeApiKeys.allows("  ", "nope", null));
        assertTrue(CallBridgeApiKeys.allows("", null, null, true));
        assertTrue(CallBridgeApiKeys.allows("  ", "nope", null, true));
        assertFalse(CallBridgeApiKeys.allows("secret", "", ""));
        assertFalse(CallBridgeApiKeys.allows("secret", "wrong", "also-wrong"));
        assertTrue(CallBridgeApiKeys.allows("secret", "secret", ""));
        assertTrue(CallBridgeApiKeys.allows("secret", "", "secret"));
        assertTrue(CallBridgeApiKeys.allows("secret", "secret", "", true));
        assertFalse(CallBridgeApiKeys.allows("secret", "wrong", "", true));
        assertEquals("secret", CallBridgeApiKeys.queryParam("deviceId=agent_01&apiKey=secret", "apiKey"));

        assertTrue(CallBridgePhones.isAllowedAudioFileName("call.mp3"));
        assertTrue(CallBridgePhones.isAllowedAudioFileName("voice.m4a"));
        assertTrue(CallBridgePhones.isAllowedAudioFileName("record.amr"));
        assertTrue(CallBridgePhones.isAllowedAudioFileName("recording.bin"));
        assertFalse(CallBridgePhones.isAllowedAudioFileName("index.html"));
        assertFalse(CallBridgePhones.isAllowedAudioFileName("payload.sh"));
        assertFalse(CallBridgePhones.isAllowedAudioFileName("malware.exe"));
        assertFalse(CallBridgePhones.isAllowedAudioFileName("noextension"));
    }

    @Test
    void draftPolicyNeverAutoCreatesOutboundAndAttachesOpenTickets() {
        assertEquals(CallBridgeDraftPolicy.PENDING, CallBridgeDraftPolicy.onHangup("incoming", "ringing"));
        assertEquals("missed", CallBridgeDraftPolicy.hangupCallType("ringing"));
        assertEquals(CallBridgeDraftPolicy.PENDING, CallBridgeDraftPolicy.onHangup("incoming", "offhook"));
        assertEquals("incoming", CallBridgeDraftPolicy.hangupCallType("offhook"));
        assertEquals(CallBridgeDraftPolicy.NONE, CallBridgeDraftPolicy.onHangup("outgoing", "offhook"));
        assertEquals(CallBridgeDraftPolicy.NONE, CallBridgeDraftPolicy.onHangup("", "idle"));
        assertEquals(CallBridgeDraftPolicy.NONE, CallBridgeDraftPolicy.onUpload("outgoing", true));
        assertEquals(CallBridgeDraftPolicy.ATTACH, CallBridgeDraftPolicy.onUpload("incoming", true));
        assertEquals(CallBridgeDraftPolicy.ATTACH, CallBridgeDraftPolicy.onUpload("missed", true));
        assertEquals(CallBridgeDraftPolicy.PENDING, CallBridgeDraftPolicy.onUpload("missed", false));
        assertEquals(CallBridgeDraftPolicy.PENDING, CallBridgeDraftPolicy.onUpload("incoming", false));
        assertEquals("callbridge:15", CallBridgeDraftPolicy.sourceForRecord(15));
    }

    @Test
    void audioRangeMatchesFullPartialAndInvalid() {
        AudioByteRanges.Slice full = AudioByteRanges.resolve(null, 10);
        assertEquals(200, full.status);
        assertEquals(10, full.length());
        AudioByteRanges.Slice partial = AudioByteRanges.resolve("bytes=0-3", 10);
        assertEquals(206, partial.status);
        assertEquals(0, partial.start);
        assertEquals(3, partial.end);
        assertEquals(4, partial.length());
        assertEquals(416, AudioByteRanges.resolve("bytes=0-3", 0).status);
        assertEquals(416, AudioByteRanges.resolve("items=0-1", 10).status);
        assertEquals(416, AudioByteRanges.resolve("bytes=8-3", 10).status);
    }

    @Test
    void recordingServiceDoesNotDependOnTicketCreation() {
        for (Field field : CallBridgeRecordingService.class.getDeclaredFields()) {
            assertFalse(field.getType().getName().contains("ProblemV11"));
        }
        assertNull(CallBridgeDraftPolicy.onUpload("outgoing", false).equals(CallBridgeDraftPolicy.ATTACH) ? "bad" : null);
    }
}
