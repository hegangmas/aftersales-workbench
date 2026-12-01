package com.csg.workbench.problem;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SuspendCounterTest {
    @Test
    void countsOnlySuspendActivities() {
        assertEquals(2, SuspendCounter.count(Arrays.asList(row("suspend"), row("followup"), row("suspend"))));
        assertEquals(0, SuspendCounter.count(null));
    }

    private static Map<String, Object> row(String action) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("action", action);
        return row;
    }
}
