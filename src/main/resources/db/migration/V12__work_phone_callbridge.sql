-- 工作机通话桥接小样。device_id 是安卓工作机编号，不是充电桩 SN。
-- 只新增表，不改历史工单结构，也不自动创建正式工单。

CREATE TABLE work_phone_device (
  device_id VARCHAR(64) NOT NULL PRIMARY KEY,
  online TINYINT(1) NOT NULL DEFAULT 0,
  ip VARCHAR(64) NOT NULL DEFAULT '',
  state VARCHAR(80) NOT NULL DEFAULT '离线',
  last_heartbeat DATETIME(6) NULL,
  battery_level INT NULL,
  is_charging TINYINT(1) NOT NULL DEFAULT 0,
  pending_uploads INT NOT NULL DEFAULT 0,
  connected_at DATETIME(6) NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE work_phone_binding (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  account_username VARCHAR(20) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  active TINYINT(1) NOT NULL DEFAULT 1,
  bound_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  unbound_at DATETIME(6) NULL,
  active_account_key VARCHAR(20) GENERATED ALWAYS AS (IF(active = 1, account_username, NULL)) STORED,
  active_device_key VARCHAR(64) GENERATED ALWAYS AS (IF(active = 1, device_id, NULL)) STORED,
  UNIQUE KEY uk_work_phone_active_account (active_account_key),
  UNIQUE KEY uk_work_phone_active_device (active_device_key),
  INDEX idx_work_phone_binding_device (device_id, active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE work_phone_call_record (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  device_id VARCHAR(64) NOT NULL,
  phone VARCHAR(30) NOT NULL DEFAULT '',
  call_type VARCHAR(16) NOT NULL,
  duration_sec INT NOT NULL DEFAULT 0,
  file_name VARCHAR(120) NOT NULL DEFAULT '',
  file_path VARCHAR(500) NOT NULL DEFAULT '',
  file_size BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  UNIQUE KEY uk_work_phone_record_natural (device_id, phone, call_type, file_name),
  INDEX idx_work_phone_record_phone (phone, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE work_phone_draft (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  source_event_id VARCHAR(160) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  account_username VARCHAR(20) NULL,
  phone VARCHAR(30) NOT NULL DEFAULT '',
  call_type VARCHAR(16) NOT NULL,
  title VARCHAR(150) NOT NULL DEFAULT '来电待确认',
  description VARCHAR(1000) NOT NULL DEFAULT '来电待确认',
  status VARCHAR(24) NOT NULL DEFAULT 'pending',
  problem_id VARCHAR(36) NULL,
  call_record_id BIGINT UNSIGNED NULL,
  activity_written TINYINT(1) NOT NULL DEFAULT 0,
  customer_name VARCHAR(100) NOT NULL DEFAULT '',
  charger_sn VARCHAR(40) NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  UNIQUE KEY uk_work_phone_draft_source (source_event_id),
  INDEX idx_work_phone_draft_account (account_username, status, id),
  INDEX idx_work_phone_draft_device (device_id, status, id),
  INDEX idx_work_phone_draft_record (call_record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE work_phone_live_call (
  device_id VARCHAR(64) NOT NULL PRIMARY KEY,
  phone VARCHAR(30) NOT NULL DEFAULT '',
  phase VARCHAR(24) NOT NULL DEFAULT '',
  direction VARCHAR(16) NOT NULL DEFAULT '',
  started_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
