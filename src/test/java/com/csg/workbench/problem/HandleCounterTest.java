package com.csg.workbench.problem;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HandleCounterTest {
    @Test
    void countsEachHandlingActionAndSkipsCreateOrEvidence() {
        Map<String, Object> summary = HandleCounter.summarize(Arrays.asList(
            action("create"),
            action("followup"),
            action("followup"),
            action("dispatch"),
            action("assign"),
            action("force_distribute"),
            action("handoff"),
            action("suspend"),
            action("evidence"),
            action("quick_close"),
            action("close")
        ));
        assertEquals(Integer.valueOf(8), summary.get("handleCount"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> breakdown = (List<Map<String, Object>>) summary.get("handleBreakdown");
        assertEquals(Integer.valueOf(2), countOf(breakdown, "followup"));
        assertEquals(Integer.valueOf(0), countOf(breakdown, "force_distribute"));
        assertEquals("写跟进", labelOf(breakdown, "followup"));
    }

    @Test
    void emptyHistoryIsZero() {
        Map<String, Object> summary = HandleCounter.summarize(null);
        assertEquals(Integer.valueOf(0), summary.get("handleCount"));
        assertEquals(Collections.emptyList(), summary.get("handleBreakdown"));
    }

    private static Map<String, Object> action(String name) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("action", name);
        return row;
    }

    private static int countOf(List<Map<String, Object>> breakdown, String action) {
        for (Map<String, Object> row : breakdown) {
            if (action.equals(row.get("action"))) {
                return ((Integer) row.get("count")).intValue();
            }
        }
        return 0;
    }

    private static String labelOf(List<Map<String, Object>> breakdown, String action) {
        for (Map<String, Object> row : breakdown) {
            if (action.equals(row.get("action"))) {
                return String.valueOf(row.get("label"));
            }
        }
        return "";
    }
}
