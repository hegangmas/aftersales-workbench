package com.csg.workbench.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PermissionMatrixTest {
    @Test
    void keepsExternalRolesOutAndGivesEngineersOnlyTheirPages() {
        assertTrue(PermissionMatrix.canSee("admin", "admin-accounts"));
        assertTrue(PermissionMatrix.canSee("admin", "calls"));
        assertFalse(PermissionMatrix.canSee("engineer", "pool"));
        assertTrue(PermissionMatrix.canSee("engineer", "workbench"));
        assertFalse(PermissionMatrix.canSee("engineer", "calls"));
        assertFalse(PermissionMatrix.canSee("provider", "workbench"));
        assertFalse(PermissionMatrix.canSee("oem", "device"));
        assertTrue(PermissionMatrix.canSee("operator", "calls"));
        assertFalse(PermissionMatrix.canSee("dispatcher", "admin-accounts"));
        assertTrue(PermissionMatrix.document().containsKey("roles"));
    }
}
