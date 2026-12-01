package com.csg.workbench.problem;

/**
 * 工单池附加筛选。不改 BoardQueries 的方法签名，避免牵动已有的 mapper 调用约定。
 * 取值只接受白名单，调用方必须在 finally 里 clear。
 */
public final class BoardFilterExtras {
    private static final ThreadLocal<String> CUSTOMER_TYPE = new ThreadLocal<String>();
    private static final ThreadLocal<String> CHANNEL = new ThreadLocal<String>();
    private static final ThreadLocal<String> MARK = new ThreadLocal<String>();

    private BoardFilterExtras() {
    }

    public static void set(String customerType, String channel, String mark) {
        CUSTOMER_TYPE.set(blank(customerType));
        CHANNEL.set(blank(channel));
        MARK.set(blank(mark));
    }

    public static void clear() {
        CUSTOMER_TYPE.remove();
        CHANNEL.remove();
        MARK.remove();
    }

    public static String customerType() {
        return CUSTOMER_TYPE.get();
    }

    public static String channel() {
        return CHANNEL.get();
    }

    public static String mark() {
        return MARK.get();
    }

    private static String blank(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }
}
