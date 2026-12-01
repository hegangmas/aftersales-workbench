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
        assertEquals(30, CustomerTypes.slaMinutes("个人车主"));
        assertEquals(120, CustomerTypes.slaMinutes("运营商"));
        assertEquals(120, CustomerTypes.slaMinutes("enterprise"));
        assertEquals(60, CustomerTypes.slaMinutes("oem"));
        assertEquals(240, CustomerTypes.slaMinutes("渠道商"));
    }
}
