package com.csg.workbench.device;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.csg.workbench.problem.ProblemMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class DeviceServiceTest {
    @Mock private DeviceMapper deviceMapper;
    @Mock private ProblemMapper problemMapper;
    private DeviceService service;

    @BeforeEach
    void setup() {
        service = new DeviceService(deviceMapper, problemMapper);
    }

    @Test
    void updateProfileFieldUpdatesAllowedFieldAndWritesAudit() {
        Map<String, Object> dev = new LinkedHashMap<String, Object>();
        dev.put("sn", "SIM-AC-001");
        dev.put("customerId", "CUST-001");
        when(deviceMapper.findBySn("SIM-AC-001")).thenReturn(dev);

        Map<String, Object> cust = new LinkedHashMap<String, Object>();
        cust.put("id", "CUST-001");
        cust.put("phone", "13800001111");
        when(deviceMapper.findCustomer("CUST-001")).thenReturn(cust);

        Map<String, Object> res = service.updateProfileField("SIM-AC-001", "customerPhone", "13911112222", "agent");
        assertEquals(Boolean.TRUE, res.get("changed"));
        assertEquals("13911112222", res.get("value"));
        verify(deviceMapper).updateCustomerPhone("13911112222", "CUST-001");
        verify(deviceMapper).insertProfileAudit("CUST-001", "customerPhone", "13800001111", "13911112222", "agent");
    }

    @Test
    void updateProfileFieldRejectsReadOnlyFieldsLikeSnOrSim() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.updateProfileField("SIM-AC-001", "simExpiresAt", "2028-01-01", "agent"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void submitChangeRequestPersistsRebindApplication() {
        Map<String, Object> dev = new LinkedHashMap<String, Object>();
        dev.put("sn", "SIM-AC-001");
        dev.put("warrantyStatus", "在保");
        dev.put("warrantyUntil", "2027-06-30");
        when(deviceMapper.findBySn("SIM-AC-001")).thenReturn(dev);

        Map<String, Object> out = service.submitChangeRequest(
            "SIM-AC-001", "rebind_sn", "SIM-AC-999", "整桩更换需换绑新SN", "dispatcher");
        assertEquals("pending", out.get("status"));
        verify(deviceMapper).insertChangeRequest(eq("SIM-AC-001"), eq("rebind_sn"),
            eq("SIM-AC-001"), eq("SIM-AC-999"), eq("整桩更换需换绑新SN"), any());
    }
}
