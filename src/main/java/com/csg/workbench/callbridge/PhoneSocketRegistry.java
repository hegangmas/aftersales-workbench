package com.csg.workbench.callbridge;

import java.util.concurrent.ConcurrentHashMap;
import javax.websocket.Session;
import org.springframework.stereotype.Component;

@Component
public class PhoneSocketRegistry {
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<String, Session>();

    public void replace(String deviceId, Session session) {
        Session previous = sessions.put(deviceId, session);
        if (previous != null && previous != session && previous.isOpen()) {
            try {
                previous.close();
            } catch (Exception ignore) {
                sessions.remove(deviceId, previous);
            }
        }
    }

    public void detach(String deviceId, Session session) {
        sessions.remove(deviceId, session);
    }

    public boolean isCurrent(String deviceId, Session session) {
        return sessions.get(deviceId) == session && session.isOpen();
    }

    public boolean online(String deviceId) {
        Session session = sessions.get(deviceId);
        return session != null && session.isOpen();
    }

    public boolean send(String deviceId, String json) {
        Session session = sessions.get(deviceId);
        if (session == null || !session.isOpen()) {
            return false;
        }
        try {
            synchronized (session) {
                session.getBasicRemote().sendText(json);
            }
            return true;
        } catch (Exception ex) {
            sessions.remove(deviceId, session);
            return false;
        }
    }
}
