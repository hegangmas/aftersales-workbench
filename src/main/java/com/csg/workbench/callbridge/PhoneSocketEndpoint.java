package com.csg.workbench.callbridge;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import javax.websocket.CloseReason;
import javax.websocket.Endpoint;
import javax.websocket.EndpointConfig;
import javax.websocket.MessageHandler;
import javax.websocket.Session;

final class PhoneSocketEndpoint extends Endpoint {
    private final PhoneSocketRegistry registry;
    private final CallBridgeSignalService signals;

    PhoneSocketEndpoint(PhoneSocketRegistry registry, CallBridgeSignalService signals) {
        this.registry = registry;
        this.signals = signals;
    }

    @Override
    public void onOpen(Session session, EndpointConfig config) {
        String deviceId = query(session, "deviceId");
        if (deviceId.isEmpty()) {
            deviceId = "agent_01";
        }
        if (!CallBridgePhones.isDeviceId(deviceId)) {
            close(session);
            return;
        }
        final String id = deviceId;
        session.setMaxIdleTimeout(150_000L);
        session.getUserProperties().put("deviceId", id);
        registry.replace(id, session);
        signals.onConnected(id, "未知");
        session.addMessageHandler(String.class, new MessageHandler.Whole<String>() {
            @Override
            public void onMessage(String message) {
                if (!registry.isCurrent(id, session)) {
                    return;
                }
                try {
                    signals.onText(id, message);
                } catch (RuntimeException ex) {
                    org.slf4j.LoggerFactory.getLogger(PhoneSocketEndpoint.class)
                        .warn("callbridge message failed: {}", ex.getClass().getSimpleName());
                }
            }
        });
    }

    @Override
    public void onClose(Session session, CloseReason closeReason) {
        detach(session);
    }

    @Override
    public void onError(Session session, Throwable throwable) {
        detach(session);
    }

    private void detach(Session session) {
        Object value = session.getUserProperties().get("deviceId");
        if (value == null) {
            return;
        }
        String deviceId = String.valueOf(value);
        registry.detach(deviceId, session);
        try {
            signals.onDisconnected(deviceId);
        } catch (RuntimeException ex) {
            org.slf4j.LoggerFactory.getLogger(PhoneSocketEndpoint.class)
                .warn("callbridge disconnect failed: {}", ex.getClass().getSimpleName());
        }
    }

    private static void close(Session session) {
        try {
            session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "invalid deviceId"));
        } catch (IOException ignore) {
            // 连接已不可用时忽略
        }
    }

    private static String query(Session session, String name) {
        Map<String, List<String>> params = session.getRequestParameterMap();
        if (params == null) {
            return "";
        }
        List<String> values = params.get(name);
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return "";
        }
        return values.get(0).trim();
    }
}
