package com.csg.workbench.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.server.ResponseStatusException;

class PermissionsTest {
    @Test
    void operatorCanQueryPoolAndEditDeviceProfileButCannotDispatchOrExempt() {
        assertTrue(Permissions.allows("operator", Permissions.PAGE_POOL));
        assertTrue(Permissions.allows("operator", Permissions.ACTION_DEVICE_EDIT));
        assertFalse(Permissions.allows("operator", Permissions.PAGE_DASHBOARD));
        assertFalse(Permissions.allows("operator", Permissions.ACTION_DISPATCH));
        assertFalse(Permissions.allows("operator", Permissions.ACTION_ASSIGN_OTHERS));
        assertFalse(Permissions.allows("operator", Permissions.ACTION_EVIDENCE_EXEMPT));
        assertFalse(Permissions.allows("operator", Permissions.ACTION_SOP_EDIT));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> Permissions.require("operator", Permissions.ACTION_DISPATCH, "无派单权限"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void dispatcherHasDashboardDispatchCustomersAndExemptButCannotEditSopOrAccounts() {
        assertTrue(Permissions.allows("dispatcher", Permissions.PAGE_DASHBOARD));
        assertTrue(Permissions.allows("dispatcher", Permissions.PAGE_CUSTOMERS));
        assertTrue(Permissions.allows("dispatcher", Permissions.ACTION_DISPATCH));
        assertTrue(Permissions.allows("dispatcher", Permissions.ACTION_ASSIGN_OTHERS));
        assertTrue(Permissions.allows("dispatcher", Permissions.ACTION_DEVICE_EDIT));
        assertTrue(Permissions.allows("dispatcher", Permissions.ACTION_EVIDENCE_EXEMPT));
        assertFalse(Permissions.allows("dispatcher", Permissions.ACTION_SOP_EDIT));
        assertFalse(Permissions.allows("dispatcher", Permissions.ACTION_ACCOUNT_MANAGE));
    }

    @Test
    void engineerAndExternalRolesHaveEmptyPrivilegeSet() {
        assertTrue(Permissions.forRole("engineer").isEmpty());
        assertTrue(Permissions.forRole("provider").isEmpty());
        assertTrue(Permissions.forRole("oem").isEmpty());
    }

    @Test
    void primaryRoleFromAuthoritiesResolvesExactRoleWithHierarchy() {
        UsernamePasswordAuthenticationToken disp = new UsernamePasswordAuthenticationToken(
            "dispatcher", "x", AuthorityUtils.createAuthorityList("ROLE_DISPATCHER", "ROLE_OPERATOR"));
        assertEquals("dispatcher", Permissions.primaryRoleFromAuthorities(disp));

        UsernamePasswordAuthenticationToken eng = new UsernamePasswordAuthenticationToken(
            "engineer", "x", AuthorityUtils.createAuthorityList("ROLE_ENGINEER", "ROLE_OPERATOR"));
        assertEquals("engineer", Permissions.primaryRoleFromAuthorities(eng));

        UsernamePasswordAuthenticationToken agent = new UsernamePasswordAuthenticationToken(
            "agent", "x", AuthorityUtils.createAuthorityList("ROLE_OPERATOR"));
        assertEquals("operator", Permissions.primaryRoleFromAuthorities(agent));
    }
}
