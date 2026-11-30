package com.csg.workbench.callbridge;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Map;

final class CallBridgeViews {
    static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private CallBridgeViews() {
    }

    static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static String time(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(ISO);
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(ISO);
        }
        if (value instanceof Date) {
            return LocalDateTime.ofInstant(((Date) value).toInstant(), ZONE).format(ISO);
        }
        String raw = String.valueOf(value).trim();
        if (raw.length() >= 19 && raw.charAt(10) == ' ') {
            return raw.substring(0, 10) + "T" + raw.substring(11, 19);
        }
        return raw.length() > 19 ? raw.substring(0, 19) : raw;
    }

    static boolean flag(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return "1".equals(String.valueOf(value)) || "true".equalsIgnoreCase(String.valueOf(value));
    }

    static Integer integer(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        try {
            return Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return Long.valueOf(((Number) value).longValue());
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static long epochMillis(Object value) {
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).atZone(ZONE).toInstant().toEpochMilli();
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).getTime();
        }
        if (value instanceof Date) {
            return ((Date) value).getTime();
        }
        return System.currentTimeMillis();
    }

    static Map<String, Object> device(Map<String, Object> row, String boundUsername) {
        java.util.LinkedHashMap<String, Object> device = new java.util.LinkedHashMap<String, Object>();
        if (row == null) {
            device.put("online", Boolean.FALSE);
            device.put("state", "离线");
            device.put("batteryLevel", null);
            device.put("isCharging", Boolean.FALSE);
            device.put("pendingUploads", Integer.valueOf(0));
            device.put("lastHeartbeat", null);
            device.put("boundUsername", boundUsername);
            return device;
        }
        device.put("deviceId", text(row.get("deviceId")));
        device.put("device_id", text(row.get("deviceId")));
        boolean online = flag(row.get("online"));
        device.put("online", Boolean.valueOf(online));
        device.put("state", text(row.get("state")).isEmpty() ? (online ? "在线空闲" : "离线") : text(row.get("state")));
        device.put("batteryLevel", integer(row.get("batteryLevel")));
        device.put("battery_level", integer(row.get("batteryLevel")));
        device.put("isCharging", Boolean.valueOf(flag(row.get("isCharging"))));
        device.put("is_charging", Boolean.valueOf(flag(row.get("isCharging"))));
        Integer pending = integer(row.get("pendingUploads"));
        device.put("pendingUploads", pending == null ? Integer.valueOf(0) : pending);
        device.put("pending_uploads", pending == null ? Integer.valueOf(0) : pending);
        device.put("lastHeartbeat", time(row.get("lastHeartbeat")));
        device.put("last_heartbeat", time(row.get("lastHeartbeat")));
        device.put("ip", text(row.get("ip")));
        device.put("connectedAt", time(row.get("connectedAt")));
        device.put("boundUsername", boundUsername);
        return device;
    }
}
