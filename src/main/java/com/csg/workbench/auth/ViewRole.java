package com.csg.workbench.auth;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/**
 * 管理员可用 X-Workbench-View 切换可见范围。其他角色只能使用自己的角色。
 * 缺省不传该头时，行为与原来一致。
 */
public final class ViewRole {
    public static final String HEADER = "X-Workbench-View";
    private static final Set<String> ROLES = new HashSet<String>(Arrays.asList(
        "admin", "dispatcher", "operator", "engineer", "quality", "provider", "oem"));

    private ViewRole() {
    }

    public static String narrowingRole() {
        ServletRequestAttributes attrs = currentRequest();
        if (attrs == null) {
            return null;
        }
        String header = attrs.getRequest().getHeader(HEADER);
        if (header == null || header.trim().isEmpty()) {
            return null;
        }
        String view = header.trim();
        if (!ROLES.contains(view)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "视角无效");
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String real = Permissions.primaryRoleFromAuthorities(auth);
        if (view.equals(real)) {
            return null;
        }
        if (!"admin".equals(real)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有管理员可以切换视角");
        }
        return view;
    }

    private static ServletRequestAttributes currentRequest() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes)) {
            return null;
        }
        return (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
    }

    public static HttpServletRequest requestOrNull() {
        ServletRequestAttributes attrs = currentRequest();
        return attrs == null ? null : attrs.getRequest();
    }
}
