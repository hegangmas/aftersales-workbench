-- R13：客户类型收口为四个中文枚举。R25：示例/测试数据打标，清除接口按 sample_flag 删除。
-- 不改 V1–V12。不改 demo 密码。不改 work_phone_*。

ALTER TABLE customer_profile
  ADD COLUMN sample_flag TINYINT(1) NOT NULL DEFAULT 0 AFTER sla_minutes;

ALTER TABLE problem
  ADD COLUMN sample_flag TINYINT(1) NOT NULL DEFAULT 0 AFTER ticket_kind;

UPDATE customer_profile
SET customer_type = CASE
  WHEN customer_type IN ('个人车主', 'retail', '个人/零售', '零售客户') THEN '个人车主'
  WHEN customer_type IN ('运营商', 'station', 'operator', 'enterprise', 'project', '大客户', '运营商客户', '工程项目客户', '政企 / 大客户') THEN '运营商'
  WHEN customer_type IN ('车企客户', 'oem') THEN '车企客户'
  WHEN customer_type IN ('渠道商', 'dealer', '经销商') THEN '渠道商'
  ELSE customer_type
END;

ALTER TABLE customer_profile
  MODIFY COLUMN customer_type VARCHAR(32) NOT NULL DEFAULT '个人车主';

UPDATE customer_profile
SET sample_flag = 1
WHERE id IN ('CUST-001', 'CUST-002', 'CUST-003')
   OR name LIKE '%示例%'
   OR name LIKE '%[QA%'
   OR name LIKE '%QA全流程%'
   OR name LIKE '%无头浏览器%'
   OR name LIKE '%qa29%';

UPDATE problem p
INNER JOIN device_profile d ON d.sn = p.device
INNER JOIN customer_profile c ON c.id = d.customer_id
SET p.sample_flag = 1
WHERE c.sample_flag = 1;

UPDATE problem p
INNER JOIN customer_profile c ON c.id = p.customer_id
SET p.sample_flag = 1
WHERE c.sample_flag = 1;

UPDATE problem
SET sample_flag = 1
WHERE title LIKE '%[QA%'
   OR title LIKE '%QA全流程%'
   OR title LIKE '%无头浏览器%'
   OR title LIKE '%qa29%'
   OR owner LIKE 'qa29%';

ALTER TABLE call_record
  MODIFY COLUMN recording_status VARCHAR(40) NOT NULL DEFAULT '无录音';

UPDATE call_record
SET recording_status = '无录音'
WHERE recording_status = '录音已挂接（模拟）';
