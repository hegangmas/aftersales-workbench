-- 客户类型 SLA、派单快照、设备补充字段、项目台账。
-- 不改 V1–V13，不删工单，不改 demo 密码，不改 work_phone_*。

CREATE TABLE customer_type_sla (
  customer_type VARCHAR(32) NOT NULL PRIMARY KEY,
  sla_minutes INT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO customer_type_sla (customer_type, sla_minutes) VALUES
  ('个人车主', 30),
  ('运营商', 120),
  ('车企客户', 60),
  ('渠道商', 240);

UPDATE customer_profile c
INNER JOIN customer_type_sla s ON s.customer_type = c.customer_type
SET c.sla_minutes = s.sla_minutes;

ALTER TABLE device_profile
  ADD COLUMN pile_brand VARCHAR(40) NOT NULL DEFAULT '' AFTER product_type,
  ADD COLUMN assembly_part_no VARCHAR(64) NOT NULL DEFAULT '' AFTER model,
  ADD COLUMN sim_no VARCHAR(40) NOT NULL DEFAULT '' AFTER sim_expires_at;

CREATE TABLE dispatch_snapshot (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  problem_id VARCHAR(36) NOT NULL,
  external_no VARCHAR(40) NOT NULL DEFAULT '',
  order_type VARCHAR(32) NOT NULL,
  order_source VARCHAR(32) NOT NULL,
  net_id VARCHAR(64) NOT NULL,
  service_category VARCHAR(32) NOT NULL,
  service_content VARCHAR(32) NOT NULL,
  handle_method VARCHAR(32) NOT NULL,
  key_order TINYINT(1) NOT NULL DEFAULT 0,
  claim_flag TINYINT(1) NOT NULL DEFAULT 0,
  claim_no VARCHAR(64) NOT NULL DEFAULT '',
  ext_warranty TINYINT(1) NOT NULL DEFAULT 0,
  old_return TINYINT(1) NOT NULL DEFAULT 0,
  ship_method VARCHAR(32) NOT NULL,
  expect_visit_at DATETIME NULL,
  spare_parts VARCHAR(200) NOT NULL DEFAULT '',
  remark VARCHAR(500) NOT NULL DEFAULT '',
  sync_recording TINYINT(1) NOT NULL DEFAULT 1,
  exempt_reason VARCHAR(200) NOT NULL DEFAULT '',
  snapshot_json TEXT NOT NULL,
  created_by VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  INDEX idx_dispatch_snapshot_problem (problem_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE project_ledger (
  project_code VARCHAR(64) NOT NULL PRIMARY KEY,
  project_name VARCHAR(120) NOT NULL DEFAULT '',
  customer_id VARCHAR(36) NULL,
  pile_count INT NOT NULL DEFAULT 0,
  region VARCHAR(80) NOT NULL DEFAULT '',
  note VARCHAR(500) NOT NULL DEFAULT '',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO project_ledger (project_code, project_name, customer_id, pile_count, region)
SELECT c.project_code,
       MAX(c.project_name),
       MIN(c.id),
       COUNT(d.sn),
       ''
FROM customer_profile c
LEFT JOIN device_profile d ON d.customer_id = c.id
WHERE c.project_code IS NOT NULL AND c.project_code <> ''
GROUP BY c.project_code;
