-- CallBridge 通话记录与草稿高频查询复合索引。
CREATE INDEX idx_work_phone_call_record_device_created ON work_phone_call_record (device_id, created_at);
CREATE INDEX idx_work_phone_draft_device_phone_status ON work_phone_draft (device_id, phone, status);
CREATE INDEX idx_work_phone_draft_record_account ON work_phone_draft (call_record_id, account_username);
