package com.csg.workbench.callbridge;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class CallBridgeCommandService {
    private final PhoneSocketRegistry sockets;
    private final CallBridgeSignalService signals;
    private final CallBridgeMapper mapper;
    private final CallBridgeEventHub events;
    private final ObjectMapper json;

    public CallBridgeCommandService(PhoneSocketRegistry sockets, CallBridgeSignalService signals,
                                    CallBridgeMapper mapper, CallBridgeEventHub events, ObjectMapper json) {
        this.sockets = sockets;
        this.signals = signals;
        this.mapper = mapper;
        this.events = events;
        this.json = json;
    }

    public SendResult send(String deviceId, String action, String phone) {
        SendResult result = new SendResult();
        result.deviceId = deviceId;
        result.action = action;
        result.phone = phone == null ? "" : phone;
        result.taskId = "t_" + System.currentTimeMillis();
        if (!sockets.online(deviceId)) {
            result.ok = false;
            result.error = "设备 " + deviceId + " 未连接";
            return result;
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("action", action);
        if ("dial".equals(action)) {
            payload.put("phone", result.phone);
        }
        payload.put("taskId", result.taskId);
        try {
            boolean sent = sockets.send(deviceId, json.writeValueAsString(payload));
            if (!sent) {
                result.ok = false;
                result.error = "设备 " + deviceId + " 未连接";
                return result;
            }
        } catch (Exception ex) {
            result.ok = false;
            result.error = "设备 " + deviceId + " 未连接";
            return result;
        }
        if ("dial".equals(action)) {
            signals.markOutgoing(deviceId, result.phone);
            Map<String, Object> event = new LinkedHashMap<String, Object>();
            event.put("event", "dial_sent");
            event.put("deviceId", deviceId);
            event.put("phone", result.phone);
            event.put("taskId", result.taskId);
            event.put("timestamp", CallBridgeViews.time(java.time.LocalDateTime.now()));
            Map<String, Object> binding = mapper.findActiveByDevice(deviceId);
            String username = binding == null ? null : CallBridgeViews.text(binding.get("accountUsername"));
            events.callEvent(username, event);
        }
        result.ok = true;
        return result;
    }

    public static final class SendResult {
        public boolean ok;
        public String error;
        public String deviceId;
        public String phone;
        public String action;
        public String taskId;
    }
}
