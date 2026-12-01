package com.csg.workbench.problem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 派单前必填 11 项与必传凭证。快通道结案不走这里。
 * 派单「类别」用 serviceCategory，避免和工单故障分类 category 混用。
 */
public final class DispatchGate {
    public static final List<String> REQUIRED_EVIDENCE = Collections.unmodifiableList(
        Arrays.asList("photo", "nameplate"));

    private static final Set<String> ORDER_TYPES = set("install_repair", "after_sales");
    private static final Set<String> ORDER_SOURCES = set("phone", "miniprogram", "provider", "oem", "wecom");
    private static final Set<String> SERVICE_CATEGORIES = set("regular", "special");
    private static final Set<String> SERVICE_CONTENTS = set("remove_pile", "no_remove");
    private static final Set<String> HANDLE_METHODS = set("onsite", "remote", "replace", "return_factory");
    private static final Set<String> SHIP_METHODS = set("express", "vehicle", "pickup", "none");

    private DispatchGate() {
    }

    public static List<String> missingFields(DispatchFields fields) {
        List<String> missing = new ArrayList<String>();
        if (fields == null) {
            missing.add("派单字段");
            return missing;
        }
        require(missing, "工单类型", ORDER_TYPES.contains(fields.orderType));
        require(missing, "订单来源", ORDER_SOURCES.contains(fields.orderSource));
        require(missing, "指派网点", notBlank(fields.netId));
        require(missing, "类别", SERVICE_CATEGORIES.contains(fields.serviceCategory));
        require(missing, "服务内容", SERVICE_CONTENTS.contains(fields.serviceContent));
        require(missing, "处理方式", HANDLE_METHODS.contains(fields.handleMethod));
        require(missing, "重点工单", fields.keyOrder == 0 || fields.keyOrder == 1);
        require(missing, "是否索赔", fields.claimFlag == 0 || fields.claimFlag == 1);
        if (fields.claimFlag == 1) {
            require(missing, "索赔单号", notBlank(fields.claimNo));
        }
        require(missing, "是否延保", fields.extWarranty == 0 || fields.extWarranty == 1);
        require(missing, "旧件退回", fields.oldReturn == 0 || fields.oldReturn == 1);
        require(missing, "发货方式", SHIP_METHODS.contains(fields.shipMethod));
        if (("remove_pile".equals(fields.serviceContent)
            || "replace".equals(fields.handleMethod)
            || "return_factory".equals(fields.handleMethod)) && fields.oldReturn != 1) {
            missing.add("旧件退回");
        }
        return missing;
    }

    public static List<String> missingEvidence(Collection<String> evidenceTypes) {
        Set<String> have = new LinkedHashSet<String>();
        if (evidenceTypes != null) {
            have.addAll(evidenceTypes);
        }
        if (have.contains("site_compare")) {
            have.add("nameplate");
        }
        List<String> missing = new ArrayList<String>();
        if (!have.contains("photo")) {
            missing.add("现场照片");
        }
        if (!have.contains("nameplate")) {
            missing.add("桩体铭牌");
        }
        return missing;
    }

    public static String evidenceLabel(String type) {
        if ("photo".equals(type)) {
            return "现场照片";
        }
        if ("nameplate".equals(type) || "site_compare".equals(type)) {
            return "桩体铭牌";
        }
        return type;
    }

    private static void require(List<String> missing, String label, boolean ok) {
        if (!ok) {
            missing.add(label);
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<String>(Arrays.asList(values));
    }

    public static final class DispatchFields {
        public String orderType;
        public String orderSource;
        public String netId;
        public String serviceCategory;
        public String serviceContent;
        public String handleMethod;
        public int keyOrder;
        public int claimFlag;
        public String claimNo;
        public int extWarranty;
        public int oldReturn;
        public String shipMethod;
    }
}
