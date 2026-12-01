package com.csg.workbench.auth;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminInsightController {
    private final JdbcTemplate jdbc;

    public AdminInsightController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/admin/permissions")
    public Map<String, Object> permissions(Authentication auth) {
        Permissions.require(Permissions.primaryRoleFromAuthorities(auth), Permissions.PAGE_ACCOUNTS,
            "只有管理员可以查看权限与配置");
        Map<String, Object> body = PermissionMatrix.document();
        List<Map<String, Object>> audits = jdbc.queryForList(
            "SELECT actor, action, target, createdAt, source FROM ("
                + "SELECT actor, action, target, created_at AS createdAt, '账号' AS source FROM security_audit "
                + "UNION ALL SELECT actor, field_name, target, changed_at, '档案' FROM profile_audit"
                + ") audit_rows ORDER BY createdAt DESC LIMIT 30");
        body.put("audits", audits);
        return body;
    }
}
