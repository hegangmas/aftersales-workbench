package com.csg.workbench.callbridge;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CallBridgeSignalService {
    private static final Logger log = LoggerFactory.getLogger(CallBridgeSignalService.class);

    private final CallBridgeMapper mapper;
    private final CallBridgeRecordingService recordings;
    private final CallBridgeEventHub events;
    private final PhoneSocketRegistry sockets;
    private final java.util.Set<String> controllable = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.Map<String, Map<String, Object>> controlResults = new java.util.concurrent.ConcurrentHashMap<>();

    public CallBridgeSignalService(CallBridgeMapper mapper, CallBridgeRecordingService recordings,
                                   CallBridgeEventHub events, PhoneSocketRegistry sockets) {
        this.mapper = mapper;
        this.recordings = recordings;
        this.events = events;
        this.sockets = sockets;
    }

    @Transactional
    public void markAllOffline() {
        mapper.markAllOffline();
        mapper.clearLiveCalls();
    }

    @Transactional
    public void onConnected(String deviceId, String ip) {
        controllable.remove(deviceId);
        controlResults.remove(deviceId);
        Map<String, Object> current = mapper.findDevice(deviceId);
        Map<String, Object> row = merged(deviceId, current, 1, ip, "在线空闲", LocalDateTime.now(), null, null, null, true);
        saveDevice(current == null, row);
        publishDevice(deviceId);
        log.info("callbridge device online: {}", deviceId);
    }

    @Transactional
    public void onDisconnected(String deviceId) {
        if (sockets.online(deviceId)) {
            return;
        }
        controllable.remove(deviceId);
        controlResults.remove(deviceId);
        Map<String, Object> current = mapper.findDevice(deviceId);
        if (current == null) {
            return;
        }
        Map<String, Object> row = merged(deviceId, current, 0, null, "离线", null, null, null, null, false);
        saveDevice(false, row);
        publishDevice(deviceId);
        log.info("callbridge device offline: {}", deviceId);
    }

    @Transactional
    public void onText(String deviceId, String raw) {
        PhoneEventParser.Parsed parsed = PhoneEventParser.parse(raw);
        Map<String, Object> current = mapper.findDevice(deviceId);
        if ("call_control_result".equals(parsed.event)) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("taskId", parsed.taskId);
            result.put("accepted", parsed.controlAccepted);
            controlResults.put(deviceId, result);
            publishDevice(deviceId);
            return;
        }
        String state = parsed.stateText;
        if ("heartbeat".equals(parsed.event)) {
            if (parsed.remoteCallControl) {
                controllable.add(deviceId);
            } else {
                controllable.remove(deviceId);
            }
            Map<String, Object> live = mapper.findLive(deviceId);
            if (live != null) {
                state = PhoneEventParser.stateFor(CallBridgeViews.text(live.get("phase")));
            }
        }
        Map<String, Object> row = merged(deviceId, current, 1, null, state, LocalDateTime.now(),
            parsed.batteryLevel, parsed.charging == null ? null : Integer.valueOf(parsed.charging.booleanValue() ? 1 : 0),
            parsed.pendingUploads, false);
        saveDevice(current == null, row);
        if (isCallSignal(parsed.event)) {
            applyCall(deviceId, parsed);
        }
        publishDevice(deviceId);
        log.info("callbridge phone event device={} event={}", deviceId, parsed.event.isEmpty() ? "text" : parsed.event);
    }

    public Map<String, Object> live(String username) {
        Map<String, Object> binding = mapper.findActiveByAccount(username);
        String deviceId = binding == null ? "" : CallBridgeViews.text(binding.get("deviceId"));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("bound", Boolean.valueOf(binding != null));
        out.put("deviceId", deviceId);
        Map<String, Object> device = deviceId.isEmpty() ? null : mapper.findDevice(deviceId);
        Map<String, Object> deviceView = CallBridgeViews.device(device, binding == null ? null : username);
        if (!sockets.online(deviceId)) {
            deviceView.put("online", Boolean.FALSE);
            deviceView.put("state", "离线");
        }
        out.put("device", deviceView);
        out.put("live", deviceId.isEmpty() ? null : liveSnapshot(deviceId));
        out.put("remoteCallControl", sockets.online(deviceId) && controllable.contains(deviceId));
        out.put("controlResult", controlResults.get(deviceId));
        return out;
    }

    public List<Map<String, Object>> phoneDevices() {
        List<Map<String, Object>> rows = mapper.listDevices();
        List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            String deviceId = CallBridgeViews.text(row.get("deviceId"));
            Map<String, Object> binding = mapper.findActiveByDevice(deviceId);
            String username = binding == null ? null : CallBridgeViews.text(binding.get("accountUsername"));
            out.add(CallBridgeViews.device(row, username));
        }
        return out;
    }

    public List<Map<String, Object>> team() {
        List<Map<String, Object>> rows = mapper.listTeam();
        List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("deviceId", CallBridgeViews.text(row.get("deviceId")));
            item.put("online", Boolean.valueOf(sockets.online(CallBridgeViews.text(row.get("deviceId")))));
            item.put("state", CallBridgeViews.text(row.get("state")));
            item.put("batteryLevel", CallBridgeViews.integer(row.get("batteryLevel")));
            item.put("isCharging", Boolean.valueOf(CallBridgeViews.flag(row.get("isCharging"))));
            item.put("pendingUploads", CallBridgeViews.integer(row.get("pendingUploads")));
            item.put("lastHeartbeat", CallBridgeViews.time(row.get("lastHeartbeat")));
            item.put("accountUsername", blank(CallBridgeViews.text(row.get("accountUsername"))));
            out.add(item);
        }
        return out;
    }

    private void applyCall(String deviceId, PhoneEventParser.Parsed parsed) {
        Map<String, Object> live = mapper.findLive(deviceId);
        if ("idle".equals(parsed.event)) {
            if (live != null) {
                String phone = parsed.phone.isEmpty() ? CallBridgeViews.text(live.get("phone")) : parsed.phone;
                recordings.onHangup(deviceId, phone, CallBridgeViews.text(live.get("direction")),
                    CallBridgeViews.text(live.get("phase")), live.get("startedAt"), null);
                mapper.deleteLive(deviceId);
            }
            publishCall(deviceId, "idle", parsed.phone, false);
            return;
        }
        String phone = parsed.phone;
        String direction = live == null ? "" : CallBridgeViews.text(live.get("direction"));
        String phase = parsed.event;
        LocalDateTime started = live == null ? LocalDateTime.now() : asTime(live.get("startedAt"));
        boolean fresh = live == null;
        if ("ringing".equals(parsed.event)) {
            direction = "incoming";
            if (live == null || !phone.equals(CallBridgeViews.text(live.get("phone"))) || "outgoing".equals(CallBridgeViews.text(live.get("direction")))) {
                started = LocalDateTime.now();
                fresh = live == null;
            }
            if (phone.isEmpty() && live != null) {
                phone = CallBridgeViews.text(live.get("phone"));
            }
        } else if ("offhook".equals(parsed.event)) {
            if (live == null) {
                direction = "incoming";
                started = LocalDateTime.now();
            }
            if (phone.isEmpty() && live != null) {
                phone = CallBridgeViews.text(live.get("phone"));
            }
        } else if ("dial_ack".equals(parsed.event)) {
            if (!"incoming".equals(direction)) {
                direction = "outgoing";
            }
            if (live == null) {
                started = LocalDateTime.now();
            }
            if (phone.isEmpty() && live != null) {
                phone = CallBridgeViews.text(live.get("phone"));
            }
        }
        writeLive(deviceId, fresh, phone, phase, direction, started);
        publishCall(deviceId, parsed.event, phone, "ringing".equals(parsed.event) || "offhook".equals(parsed.event));
    }

    private void writeLive(String deviceId, boolean insert, String phone, String phase, String direction, LocalDateTime started) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("deviceId", deviceId);
        row.put("phone", phone == null ? "" : phone);
        row.put("phase", phase);
        row.put("direction", direction == null ? "" : direction);
        row.put("startedAt", started);
        if (insert) {
            mapper.insertLive(row);
        } else {
            mapper.updateLive(row);
        }
    }

    private Map<String, Object> liveSnapshot(String deviceId) {
        Map<String, Object> live = mapper.findLive(deviceId);
        if (live == null) {
            return null;
        }
        String phone = CallBridgeViews.text(live.get("phone"));
        String phase = CallBridgeViews.text(live.get("phase"));
        Map<String, Object> snap = new LinkedHashMap<String, Object>();
        snap.put("phase", phase);
        snap.put("event", phase);
        snap.put("phone", phone);
        snap.put("direction", CallBridgeViews.text(live.get("direction")));
        snap.put("startedAt", CallBridgeViews.time(live.get("startedAt")));
        snap.put("deviceId", deviceId);
        if ("ringing".equals(phase) || "offhook".equals(phase)) {
            snap.put("customer", recordings.customerView(phone));
            snap.put("recent_records", recordings.recentRecords(phone));
        }
        return snap;
    }

    private void publishCall(String deviceId, String eventName, String phone, boolean withCustomer) {
        Map<String, Object> binding = mapper.findActiveByDevice(deviceId);
        if (binding == null) {
            return;
        }
        Map<String, Object> event = new LinkedHashMap<String, Object>();
        event.put("event", eventName);
        event.put("deviceId", deviceId);
        event.put("phone", phone == null ? "" : phone);
        event.put("timestamp", CallBridgeViews.time(LocalDateTime.now()));
        if (withCustomer) {
            event.put("customer", recordings.customerView(phone));
            event.put("recent_records", recordings.recentRecords(phone));
        }
        events.callEvent(CallBridgeViews.text(binding.get("accountUsername")), event);
    }

    private void publishDevice(String deviceId) {
        Map<String, Object> binding = mapper.findActiveByDevice(deviceId);
        String username = binding == null ? null : CallBridgeViews.text(binding.get("accountUsername"));
        events.deviceUpdate(username, CallBridgeViews.device(mapper.findDevice(deviceId), username));
    }

    private void saveDevice(boolean insert, Map<String, Object> row) {
        if (insert) {
            mapper.insertDevice(row);
        } else {
            mapper.updateDevice(row);
        }
    }

    private Map<String, Object> merged(String deviceId, Map<String, Object> current, int online, String ip, String state,
                                       LocalDateTime heartbeat, Integer battery, Integer charging, Integer pending,
                                       boolean connecting) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("deviceId", deviceId);
        row.put("online", Integer.valueOf(online));
        row.put("ip", ip != null ? ip : (current == null ? "" : CallBridgeViews.text(current.get("ip"))));
        row.put("state", state);
        row.put("lastHeartbeat", heartbeat != null ? heartbeat : (current == null ? null : current.get("lastHeartbeat")));
        row.put("batteryLevel", battery != null ? battery : (current == null ? null : CallBridgeViews.integer(current.get("batteryLevel"))));
        row.put("isCharging", charging != null ? charging : Integer.valueOf(current != null && CallBridgeViews.flag(current.get("isCharging")) ? 1 : 0));
        Integer keptPending = current == null ? Integer.valueOf(0) : CallBridgeViews.integer(current.get("pendingUploads"));
        row.put("pendingUploads", pending != null ? pending : (keptPending == null ? Integer.valueOf(0) : keptPending));
        Object connected = current == null ? null : current.get("connectedAt");
        row.put("connectedAt", connecting || connected == null ? LocalDateTime.now() : connected);
        return row;
    }

    private static boolean isCallSignal(String event) {
        return "ringing".equals(event) || "offhook".equals(event) || "idle".equals(event) || "dial_ack".equals(event);
    }

    private static LocalDateTime asTime(Object value) {
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime();
        }
        return LocalDateTime.now();
    }

    private static String blank(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
