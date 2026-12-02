package com.csg.workbench.callbridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * CallBridge 设备端鉴权工具。默认 fail-closed：未配置密钥时拒绝请求，仅当显式开启 allowAnonymous 时允许匿名。
 * 配置了密钥后，要求请求头 {@code X-API-Key} 或查询参数 {@code apiKey} 匹配。
 */
public final class CallBridgeApiKeys {
    private CallBridgeApiKeys() {
    }

    public static boolean allows(String expected, String headerValue, String queryValue) {
        return allows(expected, headerValue, queryValue, false);
    }

    public static boolean allows(String expected, String headerValue, String queryValue, boolean allowAnonymous) {
        String required = expected == null ? "" : expected.trim();
        if (required.isEmpty()) {
            return allowAnonymous;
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
