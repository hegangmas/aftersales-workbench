package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import java.util.Collections;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CallBridgeBindingServiceTest {
    @Mock
    private CallBridgeMapper mapper;
    @Mock
    private CallBridgeEventHub events;
    private CallBridgeBindingService service;

    @BeforeEach
    void setup() {
        service = new CallBridgeBindingService(mapper, events);
    }

    @Test
    void oneAccountAndOneDeviceStayExclusive() {
        when(mapper.findActiveByDevice("phone_a")).thenReturn(null);
        when(mapper.findActiveByAccount("agent")).thenReturn(null);
        when(mapper.findActiveByDevice("phone_b")).thenReturn(null);
        service.bind("agent", "phone_a");
        verify(mapper).insertBinding("agent", "phone_a");

        when(mapper.findActiveByDevice("phone_a")).thenReturn(Collections.singletonMap("accountUsername", "agent"));
        assertThrows(ResponseStatusException.class, () -> service.bind("other", "phone_a"));
        verify(mapper, never()).insertBinding("other", "phone_a");

        when(mapper.findActiveByAccount("agent")).thenReturn(Collections.singletonMap("deviceId", "phone_a"));
        assertThrows(ResponseStatusException.class, () -> service.bind("agent", "phone_b"));
        verify(mapper, never()).insertBinding("agent", "phone_b");
    }
}
