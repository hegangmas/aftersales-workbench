package com.csg.workbench.device;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DeviceController {
    private final DeviceService devices;

    public DeviceController(DeviceService devices) {
        this.devices = devices;
    }

    @GetMapping({"/api/devices/lookup", "/api/devices/search"})
    public Map<String, Object> lookup(@RequestParam String query,
                                      @RequestParam(required = false) String failSource) {
        return devices.lookup(query, failSource);
    }

    @GetMapping("/api/devices/recent")
    public List<Map<String, Object>> recentDevices() {
        return devices.recentDevices();
    }

    @GetMapping("/api/customers")
    public List<Map<String, Object>> customers() {
        return devices.listCustomers();
    }

    @GetMapping("/api/admin/customer-sla")
    public List<Map<String, Object>> customerSla(Authentication auth) {
        String role = com.csg.workbench.auth.Permissions.primaryRoleFromAuthorities(auth);
        if (!("admin".equals(role) || "dispatcher".equals(role) || "quality".equals(role))) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "只有管理员、调度或质量可以查看客户类型工时");
        }
        return devices.listCustomerSla();
    }

    @GetMapping("/api/customers/projects")
    public List<Map<String, Object>> projects(Authentication auth) {
        com.csg.workbench.auth.Permissions.require(
            com.csg.workbench.auth.Permissions.primaryRoleFromAuthorities(auth),
            com.csg.workbench.auth.Permissions.PAGE_CUSTOMERS,
            "只有管理员或调度可以查看项目台账");
        return devices.listProjects();
    }

    @PostMapping("/api/customers")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> createCustomer(Authentication auth, @Valid @RequestBody CreateCustomerRequest req) {
        com.csg.workbench.auth.Permissions.require(
            com.csg.workbench.auth.Permissions.primaryRoleFromAuthorities(auth),
            com.csg.workbench.auth.Permissions.PAGE_CUSTOMERS,
            "只有管理员或调度可以维护客户与项目档案");
        String id = devices.createCustomerAndDevice(req.name, req.contactName, req.phone, req.projectCode,
            req.projectName, req.address, req.customerType, req.slaMinutes == null ? 120 : req.slaMinutes.intValue(),
            req.sn, req.model, req.productType, req.warrantyUntil);
        return Collections.singletonMap("id", id);
    }

    /** B1：档案四类字段直改（保存即生效并写审计）。工程师角色无 action.device-edit 权限点，直接 403。 */
    @PostMapping("/api/devices/profile-field")
    public Map<String, Object> updateProfileField(Authentication auth, @Valid @RequestBody ProfileFieldRequest req) {
        com.csg.workbench.auth.Permissions.require(
            com.csg.workbench.auth.Permissions.primaryRoleFromAuthorities(auth),
            com.csg.workbench.auth.Permissions.ACTION_DEVICE_EDIT,
            "当前角色无档案编辑权限");
        return devices.updateProfileField(req.sn, req.field, req.value, auth.getName());
    }

    @GetMapping("/api/devices/profile-audit")
    public List<Map<String, Object>> profileAudit(@RequestParam String customerId) {
        return devices.profileAudit(customerId);
    }

    /** B1：SN 换绑 / 质保异议轻量申请入口（落库留痕，二期做审批页）。 */
    @PostMapping("/api/devices/change-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> submitChangeRequest(Authentication auth, @Valid @RequestBody ChangeRequestBody req) {
        return devices.submitChangeRequest(req.sn, req.requestType, req.proposedValue, req.reason, auth.getName());
    }

    @GetMapping("/api/devices/change-requests")
    public List<Map<String, Object>> listChangeRequests(@RequestParam String sn) {
        return devices.listChangeRequests(sn);
    }

    public static class ProfileFieldRequest {
        @NotBlank(message = "缺少设备SN") public String sn;
        @NotBlank(message = "缺少字段名") public String field;
        public String value;
    }

    public static class ChangeRequestBody {
        @NotBlank(message = "缺少设备SN") public String sn;
        @NotBlank(message = "缺少申请类型") public String requestType;
        @NotBlank(message = "请填写变更目标值") public String proposedValue;
        @NotBlank(message = "请填写申请原因") public String reason;
    }

    public static class CreateCustomerRequest {
        @NotBlank(message = "请填写客户名称") public String name;
        @NotBlank(message = "请填写联系人") public String contactName;
        @NotBlank(message = "请填写联系电话") public String phone;
        public String projectCode;
        public String projectName;
        public String address;
        public String customerType;
        public Integer slaMinutes;
        public String sn;
        public String model;
        public String productType;
        public String warrantyUntil;
    }
}
