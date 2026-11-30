package com.csg.workbench.callbridge;

import static org.mockito.Mockito.times;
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
        service.bind("agent", "phone_a");
        service.bind("agent", "phone_b");
        service.bind("other", "phone_b");

        verify(mapper, times(2)).deactivateAccount("agent");
        verify(mapper, times(1)).deactivateAccount("other");
        verify(mapper, times(1)).deactivateDevice("phone_a");
        verify(mapper, times(2)).deactivateDevice("phone_b");
        verify(mapper).insertBinding("agent", "phone_a");
        verify(mapper).insertBinding("agent", "phone_b");
        verify(mapper).insertBinding("other", "phone_b");
    }
}
