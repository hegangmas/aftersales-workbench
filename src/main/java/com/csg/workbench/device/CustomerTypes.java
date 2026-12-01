package com.csg.workbench.device;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 客户类型只保留四个中文枚举。历史英文码在写入和界面上映射到这四类，不另增第五类。
 * enterprise / project 归入运营商：它们是站点或项目侧客户，不是车企，也不是渠道商。
 */
public final class CustomerTypes {
    public static final String OWNER = "个人车主";
    public static final String OPERATOR = "运营商";
    public static final String OEM = "车企客户";
    public static final String CHANNEL = "渠道商";

    private CustomerTypes() {
    }

    public static String canonical(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return OWNER;
        }
        String key = raw.trim();
        if (isOwner(key)) {
            return OWNER;
        }
        if (isOperator(key)) {
            return OPERATOR;
        }
        if (isOem(key)) {
            return OEM;
        }
        if (isChannel(key)) {
            return CHANNEL;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "客户类型仅支持：个人车主、运营商、车企客户、渠道商");
    }

    public static int slaMinutes(String raw) {
        String type;
        try {
            type = canonical(raw);
        } catch (ResponseStatusException ignored) {
            return 120;
        }
        if (OWNER.equals(type)) {
            return 30;
        }
        if (OEM.equals(type)) {
            return 60;
        }
        if (CHANNEL.equals(type)) {
            return 240;
        }
        return 120;
    }

    public static String label(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        try {
            return canonical(raw);
        } catch (ResponseStatusException ignored) {
            return "";
        }
    }

    private static boolean isOwner(String key) {
        return OWNER.equals(key) || "retail".equals(key) || "个人/零售".equals(key) || "零售客户".equals(key);
    }

    private static boolean isOperator(String key) {
        return OPERATOR.equals(key)
            || "station".equals(key)
            || "operator".equals(key)
            || "enterprise".equals(key)
            || "project".equals(key)
            || "大客户".equals(key)
            || "运营商客户".equals(key)
            || "工程项目客户".equals(key)
            || "政企 / 大客户".equals(key);
    }

    private static boolean isOem(String key) {
        return OEM.equals(key) || "oem".equals(key);
    }

    private static boolean isChannel(String key) {
        return CHANNEL.equals(key) || "dealer".equals(key) || "经销商".equals(key);
    }
}
