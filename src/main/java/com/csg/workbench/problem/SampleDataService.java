package com.csg.workbench.problem;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 示例数据只按 sample_flag 识别。清除由管理员在界面上主动触发，本类不在启动时执行。
 * 不触碰 work_phone_* 与通话模块表。
 */
@Service
public class SampleDataService {
    private static final List<String> PROBLEM_CHILDREN = Arrays.asList(
        "activity",
        "followup",
        "handoff",
        "field_order",
        "verification",
        "command_log",
        "callback_result",
        "ownership_event",
        "evidence_item",
        "assessment_record",
        "state_transition_log",
        "call_record"
    );

    private final JdbcTemplate jdbc;

    public SampleDataService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> status() {
        int problems = count("SELECT COUNT(*) FROM problem WHERE sample_flag = 1");
        int customers = count("SELECT COUNT(*) FROM customer_profile WHERE sample_flag = 1");
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("present", Boolean.valueOf(problems > 0 || customers > 0));
        body.put("problemCount", Integer.valueOf(problems));
        body.put("customerCount", Integer.valueOf(customers));
        return body;
    }

    @Transactional
    public Map<String, Object> clear() {
        jdbc.update("UPDATE problem p INNER JOIN device_profile d ON d.sn = p.device "
            + "INNER JOIN customer_profile c ON c.id = d.customer_id SET p.sample_flag = 1 WHERE c.sample_flag = 1");
        jdbc.update("UPDATE problem p INNER JOIN customer_profile c ON c.id = p.customer_id "
            + "SET p.sample_flag = 1 WHERE c.sample_flag = 1");
        Map<String, Object> before = status();
        for (String table : PROBLEM_CHILDREN) {
            jdbc.update("DELETE child FROM " + table + " child "
                + "INNER JOIN problem p ON p.id = child.problem_id WHERE p.sample_flag = 1");
        }
        jdbc.update("DELETE FROM problem WHERE sample_flag = 1");
        jdbc.update("DELETE mapping FROM phone_sn_mapping mapping "
            + "INNER JOIN device_profile d ON d.sn = mapping.sn "
            + "INNER JOIN customer_profile c ON c.id = d.customer_id WHERE c.sample_flag = 1");
        jdbc.update("DELETE req FROM device_change_request req "
            + "INNER JOIN device_profile d ON d.sn = req.sn "
            + "INNER JOIN customer_profile c ON c.id = d.customer_id WHERE c.sample_flag = 1");
        jdbc.update("DELETE audit FROM profile_audit audit "
            + "INNER JOIN customer_profile c ON c.id = audit.target "
            + "WHERE c.sample_flag = 1 AND audit.target_kind = 'customer'");
        jdbc.update("DELETE audit FROM profile_audit audit "
            + "INNER JOIN device_profile d ON d.sn = audit.target "
            + "INNER JOIN customer_profile c ON c.id = d.customer_id WHERE c.sample_flag = 1");
        jdbc.update("DELETE d FROM device_profile d "
            + "INNER JOIN customer_profile c ON c.id = d.customer_id WHERE c.sample_flag = 1");
        jdbc.update("DELETE FROM customer_profile WHERE sample_flag = 1");
        Map<String, Object> cleared = new LinkedHashMap<String, Object>(before);
        cleared.put("cleared", Boolean.TRUE);
        return cleared;
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value.intValue();
    }
}
