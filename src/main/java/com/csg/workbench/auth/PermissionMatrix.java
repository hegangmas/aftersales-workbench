package com.csg.workbench.auth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 角色 × 页面矩阵。与前端 menuConfig 的可见范围保持一致，供权限页展示和测试核对。 */
public final class PermissionMatrix {
    private static final String[] ROLES = {
        "admin", "dispatcher", "operator", "engineer", "quality", "provider", "oem"
    };
    private static final String[] PAGES = {
        "dispatch", "pool", "mine", "workbench", "calls", "device", "knowledge",
        "admin-customers", "admin-sop", "admin-reports", "admin-accounts"
    };

    private PermissionMatrix() {
    }

    public static boolean canSee(String role, String page) {
        if (role == null || page == null) {
            return false;
        }
        if ("knowledge".equals(page) || "mine".equals(page)) {
            return contains(ROLES, role);
        }
        if ("pool".equals(page)) {
            return contains(ROLES, role) && !"engineer".equals(role);
        }
        if ("provider".equals(role) || "oem".equals(role)) {
            return false;
        }
        if ("engineer".equals(role)) {
            return "workbench".equals(page);
        }
        if ("operator".equals(role)) {
            return "workbench".equals(page) || "calls".equals(page) || "device".equals(page);
        }
        if ("quality".equals(role)) {
            return "workbench".equals(page) || "calls".equals(page) || "device".equals(page)
                || "admin-sop".equals(page) || "admin-reports".equals(page);
        }
        if ("dispatcher".equals(role)) {
            return !"admin-sop".equals(page) && !"admin-accounts".equals(page);
        }
        return "admin".equals(role);
    }

    public static Map<String, Object> document() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (String role : ROLES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("role", role);
            row.put("label", label(role));
            Map<String, Boolean> pages = new LinkedHashMap<String, Boolean>();
            for (String page : PAGES) {
                pages.put(page, Boolean.valueOf(canSee(role, page)));
            }
            row.put("pages", pages);
            row.put("dataScope", scope(role));
            rows.add(row);
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("pages", Arrays.asList(PAGES));
        body.put("roles", rows);
        body.put("viewSwitch", "仅管理员可在管理员、调度、坐席、工程师、质量、服务商、车企客户之间切换可见页面；其他账号固定为自己的角色。工程师视角的工单列表只含本人负责的工单。");
        return body;
    }

    private static String scope(String role) {
        if ("engineer".equals(role)) {
            return "仅本人负责的未闭环工单";
        }
        if ("provider".equals(role) || "oem".equals(role)) {
            return "工单池与待办只读，不含工作台、设备和管理";
        }
        if ("operator".equals(role)) {
            return "可查全量工单，处理限于本人负责的工单";
        }
        return "内部全量工单";
    }

    private static String label(String role) {
        if ("admin".equals(role)) return "管理员";
        if ("dispatcher".equals(role)) return "调度";
        if ("operator".equals(role)) return "坐席";
        if ("engineer".equals(role)) return "工程师";
        if ("quality".equals(role)) return "质量";
        if ("provider".equals(role)) return "服务商";
        if ("oem".equals(role)) return "车企客户";
        return role;
    }

    private static boolean contains(String[] values, String role) {
        for (String value : values) {
            if (value.equals(role)) {
                return true;
            }
        }
        return false;
    }
}
