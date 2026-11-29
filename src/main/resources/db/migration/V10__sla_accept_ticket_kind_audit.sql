-- V10：B2 SLA 自接单起算 / B5 工单标识与二次来电原单号 / B1 档案编辑审计与换绑异议申请

ALTER TABLE problem
  ADD COLUMN accepted_at DATETIME NULL AFTER accepted_by,
  ADD COLUMN ticket_kind VARCHAR(16) NOT NULL DEFAULT 'new' AFTER scenario,
  ADD COLUMN origin_ticket_no VARCHAR(32) NULL AFTER reopened_from_id;

-- B5 存量回填：由重开产生的单标记为二次来电单并带出原单号
UPDATE problem p
  JOIN problem o ON o.id = p.reopened_from_id
  SET p.ticket_kind = 'second_call', p.origin_ticket_no = o.ticket_no;

-- B2 存量回填：已离开待分配的在途/历史单，优先取最后一次 assign 活动时间作为接单时刻
UPDATE problem p
  SET p.accepted_at = (
    SELECT MAX(a.created_at) FROM activity a
    WHERE a.problem_id = p.id AND a.action = 'assign'
  )
  WHERE p.accepted_at IS NULL AND p.state <> 'pending_assign';

-- 无 assign 活动记录的非待分配老数据回退至建单时刻
UPDATE problem SET accepted_at = created_at WHERE accepted_at IS NULL AND state <> 'pending_assign';

-- B2 口径切换：未承接（待分配）工单清空旧时限，已承接未闭环工单按 accepted_at + 客户 SLA 分钟重算
UPDATE problem p
  LEFT JOIN device_profile d ON d.sn = p.device
  LEFT JOIN customer_profile c ON c.id = d.customer_id
  SET p.sla_due_at = CASE
      WHEN p.state = 'pending_assign' THEN NULL
      ELSE DATE_ADD(p.accepted_at, INTERVAL COALESCE(c.sla_minutes, 120) MINUTE)
    END
  WHERE p.state <> 'closed';

-- B1 档案编辑留痕表（客户姓名/联系人/电话/地址）
CREATE TABLE profile_audit (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  target VARCHAR(64) NOT NULL COMMENT '被修改对象：客户ID或桩SN',
  target_kind VARCHAR(16) NOT NULL DEFAULT 'customer' COMMENT 'customer / device',
  field_name VARCHAR(40) NOT NULL,
  old_value VARCHAR(255) NULL,
  new_value VARCHAR(255) NULL,
  actor VARCHAR(20) NOT NULL,
  changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  INDEX profile_audit_target (target, changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- B1 换绑 SN / 质保异议轻量申请表
CREATE TABLE device_change_request (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  sn VARCHAR(40) NOT NULL,
  request_type VARCHAR(32) NOT NULL COMMENT 'rebind_sn / warranty_dispute',
  current_value VARCHAR(120) NULL,
  proposed_value VARCHAR(120) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'pending',
  applicant VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  INDEX change_req_sn (sn, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
