package com.csg.workbench.callbridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 空密钥与现有安卓端兼容：不拒绝。配置了密钥后，要求请求头 {@code X-API-Key} 或查询参数 {@code apiKey}。
 */
public final class CallBridgeApiKeys {
    private CallBridgeApiKeys() {
    }

    public static boolean allows(String expected, String headerValue, String queryValue) {
        String required = expected == null ? "" : expected.trim();
        if (required.isEmpty()) {
            return true;
        }
        String provided = headerValue == null ? "" : headerValue.trim();
        if (provided.isEmpty() && queryValue != null) {
            provided = queryValue.trim();
        }
        return MessageDigest.isEqual(required.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8));
    }

    public static String queryParam(String query, String name) {
        if (query == null || query.isEmpty() || name == null || name.isEmpty()) {
            return "";
        }
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (!name.equals(decode(key))) {
                continue;
            }
            return eq < 0 ? "" : decode(pair.substring(eq + 1));
        }
        return "";
    }

    private static String decode(String raw) {
        try {
            return java.net.URLDecoder.decode(raw, "UTF-8");
        } catch (java.io.UnsupportedEncodingException ex) {
            return raw;
        }
    }
}
