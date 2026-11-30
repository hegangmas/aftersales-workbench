package com.csg.workbench.callbridge;

/**
 * 来电/未接生成预建单；外呼不自动生成。有在途工单则挂录音草稿，否则进入待确认队列。
 * 任何分支都不创建正式工单。
 */
public final class CallBridgeDraftPolicy {
    public static final String NONE = "none";
    public static final String PENDING = "pending";
    public static final String ATTACH = "attach";

    private CallBridgeDraftPolicy() {
    }

    public static String onHangup(String direction, String phase) {
        if ("outgoing".equals(direction)) {
            return NONE;
        }
        if ("ringing".equals(phase) || "offhook".equals(phase) || "incoming".equals(direction)) {
            return PENDING;
        }
        return NONE;
    }

    public static String hangupCallType(String phase) {
        return "offhook".equals(phase) ? "incoming" : "missed";
    }

    public static String onUpload(String callType, boolean openTicket) {
        if ("outgoing".equals(callType)) {
            return NONE;
        }
        return openTicket ? ATTACH : PENDING;
    }

    public static String sourceForRecord(long recordId) {
        return "callbridge:" + recordId;
    }

    public static String sourceForSession(String deviceId, String phone, long startedEpochMillis) {
        return "callbridge:session:" + deviceId + ":" + phone + ":" + startedEpochMillis;
    }
}
