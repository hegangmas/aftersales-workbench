package com.csg.workbench.callbridge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 兼容现有 CallBridge 手机上报：event / state / status / type，phone / number。
 */
public final class PhoneEventParser {
    private static final ObjectMapper JSON = new ObjectMapper();

    private PhoneEventParser() {
    }

    public static final class Parsed {
        public String event = "";
        public String phone = "";
        public Integer batteryLevel;
        public Boolean charging;
        public Integer pendingUploads;
        public boolean remoteCallControl;
        public String taskId;
        public boolean controlAccepted;
        public String stateText = "在线空闲";
    }

    public static Parsed parse(String raw) {
        Parsed parsed = new Parsed();
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            parsed.stateText = "在线空闲";
            return parsed;
        }
        try {
            JsonNode node = JSON.readTree(text);
            if (node != null && node.isObject()) {
                parsed.event = lower(firstText(node, "event", "state", "status", "type"));
                parsed.phone = CallBridgePhones.normalize(firstText(node, "phone", "number"));
                parsed.batteryLevel = intOrNull(node.get("batteryLevel"));
                if (node.has("isCharging") && !node.get("isCharging").isNull()) {
                    parsed.charging = Boolean.valueOf(node.get("isCharging").asBoolean());
                }
                parsed.remoteCallControl = node.path("remoteCallControl").asBoolean(false);
                parsed.taskId = firstText(node, "taskId");
                parsed.controlAccepted = node.path("accepted").asBoolean(false);
                parsed.pendingUploads = intOrNull(node.get("pendingUploads"));
                if ("incoming_call".equals(parsed.event)) {
                    parsed.event = "ringing";
                }
                if ("ping".equals(parsed.event)) {
                    parsed.event = "heartbeat";
                }
                parsed.stateText = stateFor(parsed.event);
                return parsed;
            }
        } catch (Exception ignore) {
            parsed.event = "";
        }
        parsed.stateText = text.length() > 40 ? text.substring(0, 40) : text;
        return parsed;
    }

    public static String stateFor(String event) {
        if (event == null || event.isEmpty() || "heartbeat".equals(event)) {
            return "在线空闲";
        }
        if ("ringing".equals(event)) {
            return "来电振铃";
        }
        if ("offhook".equals(event)) {
            return "通话中";
        }
        if ("dial_ack".equals(event)) {
            return "外呼";
        }
        if ("dial_failed".equals(event)) {
            return "拨号失败";
        }
        if ("idle".equals(event)) {
            return "在线空闲";
        }
        return event.length() > 40 ? event.substring(0, 40) : event;
    }

    private static String firstText(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && !value.isNull()) {
                String text = value.asText("").trim();
                if (!text.isEmpty() && !"null".equals(text)) {
                    return text;
                }
            }
        }
        return "";
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return Integer.valueOf(node.asInt());
        }
        try {
            return Integer.valueOf((int) Double.parseDouble(node.asText("").trim()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }
}
