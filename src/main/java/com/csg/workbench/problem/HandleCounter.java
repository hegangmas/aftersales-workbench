package com.csg.workbench.problem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本单累计处理次数。每条命中的处理动作记一次，从已有 activity 回算，不另建表。
 */
public final class HandleCounter {
    private static final List<String> ACTIONS = Arrays.asList(
        "followup", "dispatch", "assign", "handoff", "suspend", "quick_close", "close");

    private HandleCounter() {
    }

    public static Map<String, Object> summarize(List<Map<String, Object>> activities) {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (String action : ACTIONS) {
            counts.put(action, Integer.valueOf(0));
        }
        if (activities != null) {
            for (Map<String, Object> activity : activities) {
                if (activity == null || activity.get("action") == null) {
                    continue;
                }
                String action = String.valueOf(activity.get("action"));
                Integer current = counts.get(action);
                if (current != null) {
                    counts.put(action, Integer.valueOf(current.intValue() + 1));
                }
            }
        }
        int total = 0;
        List<Map<String, Object>> breakdown = new ArrayList<Map<String, Object>>();
        for (String action : ACTIONS) {
            int count = counts.get(action).intValue();
            total += count;
            if (count > 0) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("action", action);
                row.put("label", label(action));
                row.put("count", Integer.valueOf(count));
                breakdown.add(row);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("handleCount", Integer.valueOf(total));
        out.put("handleBreakdown", breakdown);
        return out;
    }

    public static String label(String action) {
        if ("followup".equals(action)) {
            return "写跟进";
        }
        if ("dispatch".equals(action)) {
            return "派单";
        }
        if ("assign".equals(action)) {
            return "分配";
        }
        if ("handoff".equals(action)) {
            return "转派";
        }
        if ("suspend".equals(action)) {
            return "挂起";
        }
        if ("quick_close".equals(action)) {
            return "快通道结案";
        }
        if ("close".equals(action)) {
            return "结案";
        }
        return action == null ? "" : action;
    }
}
