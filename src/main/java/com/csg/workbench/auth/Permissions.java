package com.csg.workbench.auth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

/**
 * A2 账号体系：角色 + 权限点。
 * 鉴权统一在接口层调用 require()，前端仅按 /api/session 返回的 permissions 渲染菜单与按钮。
 */
public final class Permissions {
    public static final String PAGE_DASHBOARD = "page.dashboard";
    public static final String PAGE_POOL = "page.pool";
    public static final String PAGE_REPORTS = "page.reports";
    public static final String PAGE_SOP_ADMIN = "page.sop-admin";
    public static final String PAGE_CUSTOMERS = "page.customers";
    public static final String PAGE_ACCOUNTS = "page.accounts";

    public static final String ACTION_DISPATCH = "action.dispatch";
    public static final String ACTION_ASSIGN_OTHERS = "action.assign-others";
    public static final String ACTION_SOP_EDIT = "action.sop-edit";
    public static final String ACTION_ACCOUNT_MANAGE = "action.account-manage";
    public static final String ACTION_DEVICE_EDIT = "action.device-edit";
    public static final String ACTION_EVIDENCE_EXEMPT = "action.evidence-exempt";
    public static final String ACTION_EVIDENCE_DELETE_CUSTOMER = "action.evidence-delete-customer";

    private static final Map<String, Set<String>> BY_ROLE = build();

    private Permissions() {
    }

    private static Map<String, Set<String>> build() {
        Map<String, Set<String>> map = new LinkedHashMap<String, Set<String>>();
        // 管理：全部权限点
        map.put("admin", all());
        // 调度：大屏/工单池/报表/客户与项目，可派单改派、直改档案、必传证据豁免；不可改 SOP 与权限
        map.put("dispatcher", of(
            PAGE_DASHBOARD, PAGE_POOL, PAGE_REPORTS, PAGE_CUSTOMERS,
            ACTION_DISPATCH, ACTION_ASSIGN_OTHERS, ACTION_DEVICE_EDIT, ACTION_EVIDENCE_EXEMPT
        ));
        // 坐席：我的待办 + 全量工单只读查询（page.pool） + 客户 4 项档案直改；不可派单改派、不可豁免
        map.put("operator", of(PAGE_POOL, ACTION_DEVICE_EDIT));
        // 工程师：仅本人待办；不可看他人单、不可改档案、不可删除客户原件
        map.put("engineer", set());
        // 质量/二线：SOP 维护与报表
        map.put("quality", of(PAGE_REPORTS, PAGE_SOP_ADMIN, ACTION_SOP_EDIT));
        // 外部角色：前端沿用外部隔离视图（我的待办/工单列表 + 只读知识库）
        map.put("provider", set());
        map.put("oem", set());
        return Collections.unmodifiableMap(map);
    }

    private static Set<String> all() {
        return of(
            PAGE_DASHBOARD, PAGE_POOL, PAGE_REPORTS, PAGE_SOP_ADMIN, PAGE_CUSTOMERS, PAGE_ACCOUNTS,
            ACTION_DISPATCH, ACTION_ASSIGN_OTHERS, ACTION_SOP_EDIT, ACTION_ACCOUNT_MANAGE,
            ACTION_DEVICE_EDIT, ACTION_EVIDENCE_EXEMPT, ACTION_EVIDENCE_DELETE_CUSTOMER
        );
    }

    private static Set<String> of(String... points) {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(points)));
    }

    private static Set<String> set() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>());
    }

    public static List<String> forRole(String role) {
        Set<String> points = BY_ROLE.get(role == null ? "" : role.trim());
        if (points == null) {
            points = set();
        }
        return Collections.unmodifiableList(new ArrayList<String>(points));
    }

    public static boolean allows(String role, String point) {
        Set<String> points = BY_ROLE.get(role == null ? "" : role.trim());
        return points != null && points.contains(point);
    }

    public static void require(String role, String point, String message) {
        if (!allows(role, point)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
        }
    }

    /**
     * 当无法从 DB 读取 account.role（如单元测试场景）时，按优先级从 Spring Security 权限推导出主角色。
     */
    public static String primaryRoleFromAuthorities(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return "";
        }
        Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
        Set<String> names = new LinkedHashSet<String>();
        for (GrantedAuthority g : authorities) {
            names.add(g.getAuthority());
        }
        if (names.contains("ROLE_ADMIN")) return "admin";
        if (names.contains("ROLE_DISPATCHER")) return "dispatcher";
        if (names.contains("ROLE_ENGINEER")) return "engineer";
        if (names.contains("ROLE_QUALITY")) return "quality";
        if (names.contains("ROLE_PROVIDER")) return "provider";
        if (names.contains("ROLE_OEM")) return "oem";
        if (names.contains("ROLE_OPERATOR")) return "operator";
        return "";
    }
}
