package com.csg.workbench.integration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 400 客服系统模拟实现。
 */
@Component
@ConditionalOnProperty(name = "workbench.integration.mode", havingValue = "simulated", matchIfMissing = true)
public class SimulatedCallCenterClient implements CallCenterClient {

    @Override
    public CallCenterResult queryCallHistory(String sn, String customerPhone, boolean simulateFailure, String queriedAt) {
        String ts = SourceStatus.resolveQueriedAt(queriedAt);
        if (simulateFailure) {
            return CallCenterResult.degraded("暂不可用", ts);
        }
        return CallCenterResult.success(new ArrayList<Map<String, Object>>(), sampleCall(customerPhone), "已同步", ts);
    }

    private static Map<String, Object> sampleCall(String phone) {
        Map<String, Object> call = new LinkedHashMap<String, Object>();
        call.put("callId", "CALL-400-SIM-01");
        call.put("caller", phone == null ? "138****1234" : phone);
        call.put("duration", "00:22");
        call.put("recordingStatus", "录音中");
        return call;
    }
}
