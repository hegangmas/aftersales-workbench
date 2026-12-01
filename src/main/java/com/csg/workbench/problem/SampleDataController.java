package com.csg.workbench.problem;

import com.csg.workbench.auth.Permissions;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SampleDataController {
    private final SampleDataService sampleData;

    public SampleDataController(SampleDataService sampleData) {
        this.sampleData = sampleData;
    }

    @GetMapping("/api/admin/sample-data")
    public Map<String, Object> status(Authentication authentication) {
        requireReader(authentication);
        return sampleData.status();
    }

    @PostMapping("/api/admin/sample-data/clear")
    public Map<String, Object> clear(Authentication authentication) {
        String role = Permissions.primaryRoleFromAuthorities(authentication);
        if (!"admin".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有管理员可以清除示例数据");
        }
        return sampleData.clear();
    }

    private static void requireReader(Authentication authentication) {
        String role = Permissions.primaryRoleFromAuthorities(authentication);
        if (!"admin".equals(role) && !"dispatcher".equals(role) && !"quality".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色不能查看示例数据状态");
        }
    }
}
