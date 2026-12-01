package com.csg.workbench.problem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class DispatchGateTest {
    @Test
    void rejectsIncompleteFieldsAndEvidenceUntilBothAreReady() {
        DispatchGate.DispatchFields fields = ready();
        fields.orderType = "";
        assertTrue(DispatchGate.missingFields(fields).contains("工单类型"));

        fields = ready();
        fields.serviceContent = "remove_pile";
        fields.oldReturn = 0;
        assertTrue(DispatchGate.missingFields(fields).contains("旧件退回"));

        assertEquals(Arrays.asList("现场照片", "桩体铭牌"), DispatchGate.missingEvidence(Collections.<String>emptyList()));
        assertTrue(DispatchGate.missingEvidence(Arrays.asList("photo", "site_compare")).isEmpty());
        assertTrue(DispatchGate.missingFields(ready()).isEmpty());
    }

    private static DispatchGate.DispatchFields ready() {
        DispatchGate.DispatchFields fields = new DispatchGate.DispatchFields();
        fields.orderType = "after_sales";
        fields.orderSource = "phone";
        fields.netId = "unassigned";
        fields.serviceCategory = "regular";
        fields.serviceContent = "no_remove";
        fields.handleMethod = "onsite";
        fields.keyOrder = 0;
        fields.claimFlag = 0;
        fields.extWarranty = 0;
        fields.oldReturn = 0;
        fields.shipMethod = "none";
        return fields;
    }
}
