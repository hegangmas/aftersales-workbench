package com.csg.workbench.callbridge;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 坐席事件只推给绑定账号。调度/管理员只接收不含来电号码的设备在线状态。
 */
@Component
public class CallBridgeEventHub {
    private static final Logger log = LoggerFactory.getLogger(CallBridgeEventHub.class);
    private final CopyOnWriteArrayList<Subscription> subscriptions = new CopyOnWriteArrayList<Subscription>();

    public SseEmitter subscribe(String username, boolean supervisor) {
        SseEmitter emitter = new SseEmitter(0L);
        final Subscription subscription = new Subscription(username, supervisor, emitter);
        subscriptions.add(subscription);
        emitter.onCompletion(new Runnable() {
            @Override
            public void run() {
                subscriptions.remove(subscription);
            }
        });
        emitter.onTimeout(new Runnable() {
            @Override
            public void run() {
                subscriptions.remove(subscription);
            }
        });
        emitter.onError(new java.util.function.Consumer<Throwable>() {
            @Override
            public void accept(Throwable error) {
                subscriptions.remove(subscription);
            }
        });
        try {
            emitter.send(SseEmitter.event().comment("ready"));
        } catch (IOException ex) {
            subscriptions.remove(subscription);
            emitter.complete();
        }
        return emitter;
    }

    public void deviceUpdate(String boundUsername, java.util.Map<String, Object> device) {
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("type", "device_update");
        payload.put("device", device);
        if (boundUsername != null && !boundUsername.isEmpty()) {
            send(boundUsername, false, "device_update", payload);
        }
        send(boundUsername, true, "device_update", payload);
    }

    public void callEvent(String boundUsername, java.util.Map<String, Object> event) {
        if (boundUsername == null || boundUsername.isEmpty()) {
            return;
        }
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("type", "call_event");
        payload.putAll(event);
        send(boundUsername, false, "call_event", payload);
    }

    public void newRecord(String boundUsername, java.util.Map<String, Object> record) {
        if (boundUsername == null || boundUsername.isEmpty()) {
            return;
        }
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("type", "new_record");
        payload.put("record", record);
        send(boundUsername, false, "new_record", payload);
    }

    private void send(String username, boolean supervisorsOnly, String name, java.util.Map<String, Object> payload) {
        List<Subscription> dead = new java.util.ArrayList<Subscription>();
        for (Subscription subscription : subscriptions) {
            boolean match = supervisorsOnly
                ? subscription.supervisor && (username == null || !subscription.username.equals(username))
                : username != null && username.equals(subscription.username);
            if (!match) {
                continue;
            }
            try {
                subscription.emitter.send(SseEmitter.event().name(name).data(payload));
            } catch (Exception ex) {
                dead.add(subscription);
            }
        }
        subscriptions.removeAll(dead);
        if (!dead.isEmpty()) {
            log.debug("dropped {} stale callbridge subscriptions", Integer.valueOf(dead.size()));
        }
    }

    private static final class Subscription {
        private final String username;
        private final boolean supervisor;
        private final SseEmitter emitter;

        private Subscription(String username, boolean supervisor, SseEmitter emitter) {
            this.username = username;
            this.supervisor = supervisor;
            this.emitter = emitter;
        }
    }
}
