package com.csg.workbench.problem;

import java.util.List;
import java.util.Map;

/** 本单挂起次数：每条 action=suspend 的活动记一次。 */
public final class SuspendCounter {
    private SuspendCounter() {
    }

    public static int count(List<Map<String, Object>> activities) {
        int total = 0;
        if (activities == null) {
            return 0;
        }
        for (Map<String, Object> activity : activities) {
            if (activity != null && "suspend".equals(String.valueOf(activity.get("action")))) {
                total += 1;
            }
        }
        return total;
    }
}
