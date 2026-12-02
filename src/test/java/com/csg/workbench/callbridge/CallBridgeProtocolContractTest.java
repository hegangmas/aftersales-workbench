package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

class CallBridgeProtocolContractTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode loadContract() throws IOException {
        Path current = Paths.get("").toAbsolutePath().normalize();
        for (int depth = 0; depth <= 4 && current != null; depth++) {
            Path candidate = current.resolve("contracts").resolve("callbridge-protocol.json");
            if (Files.isRegularFile(candidate)) {
                return MAPPER.readTree(candidate.toFile());
            }
            current = current.getParent();
        }
        throw new IOException("Cannot locate contracts/callbridge-protocol.json");
    }

    @Test
    void authPathsAndFailClosedKeyBehaviorMatchContract() throws IOException {
        JsonNode contract = loadContract();
        JsonNode auth = contract.path("auth");

        JsonNode protectedPaths = auth.path("protectedPaths");
        assertTrue(protectedPaths.isArray() && protectedPaths.size() > 0);
        for (JsonNode pathNode : protectedPaths) {
            String path = pathNode.asText();
            assertTrue(CallBridgeApiKeyValve.protectedPath(path), "Expected protectedPath=true for " + path);
        }

        JsonNode unauthenticatedPaths = auth.path("unauthenticatedPaths");
        assertTrue(unauthenticatedPaths.isArray() && unauthenticatedPaths.size() > 0);
        for (JsonNode pathNode : unauthenticatedPaths) {
            String path = pathNode.asText();
            assertFalse(CallBridgeApiKeyValve.protectedPath(path), "Expected protectedPath=false for " + path);
        }

        assertTrue(auth.path("requireKeyByDefault").asBoolean());
        assertFalse(CallBridgeApiKeys.allows("", null, null));

        String configuredKey = "contract-secret-key";
        String queryFallback = auth.path("queryFallback").asText();
        assertFalse(queryFallback.isEmpty());
        assertFalse(CallBridgeApiKeys.allows(configuredKey, null, null));
        assertTrue(CallBridgeApiKeys.allows(configuredKey, configuredKey, null));
        assertTrue(CallBridgeApiKeys.allows(configuredKey, null, configuredKey));
        assertEquals(configuredKey, CallBridgeApiKeys.queryParam(queryFallback + "=" + configuredKey, queryFallback));
    }

    @Test
    void uploadExtensionsAndCallTypesMatchContract() throws IOException {
        JsonNode contract = loadContract();
        JsonNode upload = contract.path("upload");

        JsonNode allowedExtensions = upload.path("allowedExtensions");
        assertTrue(allowedExtensions.isArray() && allowedExtensions.size() > 0);
        for (JsonNode extNode : allowedExtensions) {
            String ext = extNode.asText();
            String fileName = "sample" + ext;
            assertTrue(CallBridgePhones.isAllowedAudioFileName(fileName), "Expected allowed audio file: " + fileName);
        }
        assertFalse(CallBridgePhones.isAllowedAudioFileName("payload.sh"));
        assertFalse(CallBridgePhones.isAllowedAudioFileName("evil.html"));

        JsonNode callTypes = upload.path("callTypes");
        assertTrue(callTypes.isArray() && callTypes.size() > 0);
        for (JsonNode typeNode : callTypes) {
            String type = typeNode.asText();
            assertEquals(type, CallBridgePhones.callType(type));
        }
    }

    @Test
    void phoneToServerEventsParseAndNormalizePingToHeartbeat() throws IOException {
        JsonNode contract = loadContract();
        JsonNode phoneToServer = contract.path("events").path("phoneToServer");
        assertTrue(phoneToServer.isArray() && phoneToServer.size() > 0);

        for (JsonNode eventNode : phoneToServer) {
            String event = eventNode.asText();
            PhoneEventParser.Parsed parsed = PhoneEventParser.parse("{\"event\":\"" + event + "\"}");
            assertNotNull(parsed);
            assertFalse(parsed.event.isEmpty(), "Expected parsed.event not empty for " + event);
            if ("ping".equals(event)) {
                assertEquals("heartbeat", parsed.event);
            } else {
                assertEquals(event, parsed.event);
            }
        }
    }
}
