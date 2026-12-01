package com.csg.workbench.callbridge;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CallBridgeBindingService {
    private final CallBridgeMapper mapper;
    private final CallBridgeEventHub events;

    public CallBridgeBindingService(CallBridgeMapper mapper, CallBridgeEventHub events) {
        this.mapper = mapper;
        this.events = events;
    }

    @Transactional
    public Map<String, Object> bind(String username, String deviceId) {
        String id = deviceId == null ? "" : deviceId.trim();
        if (!CallBridgePhones.isDeviceId(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工作机编号只能包含字母、数字和 ._-: ，且不超过64字");
        }
        mapper.ensureDevice(id);
        mapper.lockDevice(id);
        Map<String, Object> owner = mapper.findActiveByDevice(id);
        Map<String, Object> current = mapper.findActiveByAccount(username);
        if (owner != null && !username.equals(CallBridgeViews.text(owner.get("accountUsername")))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该工作手机已分配，请先解除原绑定");
        }
        if (current != null && !id.equals(CallBridgeViews.text(current.get("deviceId")))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该员工已绑定工作手机，请先解除原绑定");
        }
        if (owner == null && current == null) {
            try {
                mapper.insertBinding(username, id);
            } catch (org.springframework.dao.DuplicateKeyException ex) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "绑定已变化，请刷新后重试");
            }
        }
        events.deviceUpdate(username, CallBridgeViews.device(mapper.findDevice(id), username));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("bound", Boolean.TRUE);
        out.put("deviceId", id);
        out.put("accountUsername", username);
        return out;
    }

    @Transactional
    public Map<String, Object> unbind(String username) {
        Map<String, Object> current = mapper.findActiveByAccount(username);
        if (current != null) {
            Long id = CallBridgeViews.longValue(current.get("id"));
            mapper.deactivateBinding(id.longValue());
            String deviceId = CallBridgeViews.text(current.get("deviceId"));
            events.deviceUpdate(null, CallBridgeViews.device(mapper.findDevice(deviceId), null));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("bound", Boolean.FALSE);
        return out;
    }
}
