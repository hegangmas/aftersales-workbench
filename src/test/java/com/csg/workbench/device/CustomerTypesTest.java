package com.csg.workbench.device;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class CustomerTypesTest {
    @Test
    void mapsLegacyCodesOntoFourChineseTypes() {
        assertEquals(CustomerTypes.OWNER, CustomerTypes.canonical(null));
        assertEquals(CustomerTypes.OWNER, CustomerTypes.canonical(" retail "));
        assertEquals(CustomerTypes.OPERATOR, CustomerTypes.canonical("station"));
        assertEquals(CustomerTypes.OPERATOR, CustomerTypes.canonical("enterprise"));
        assertEquals(CustomerTypes.OPERATOR, CustomerTypes.canonical("project"));
        assertEquals(CustomerTypes.OEM, CustomerTypes.canonical("oem"));
        assertEquals(CustomerTypes.CHANNEL, CustomerTypes.canonical("dealer"));
        assertEquals(CustomerTypes.CHANNEL, CustomerTypes.canonical("渠道商"));
        assertEquals("", CustomerTypes.label("not-a-type"));
        assertThrows(ResponseStatusException.class, () -> CustomerTypes.canonical("not-a-type"));
    }
}
