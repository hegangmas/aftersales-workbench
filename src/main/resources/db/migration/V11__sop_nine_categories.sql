-- V11：D2 知识库故障大类按"现象 + 部位"重建为 9 类（去掉"其他"兜底），存量工单分类同步映射。

-- 1) 旧发布版全部归档（管理端历史版本仍可查）
UPDATE sop_entry SET status = 'archived' WHERE status = 'published';

-- 2) 9 类 V3.0 发布版（客户段统一不超过 3 步，右栏必填材料与 D1 必传项同源）
INSERT INTO sop_entry (category, title, version, status, evidence_mode, customer_steps_json, onsite_steps_json,
  required_evidence_json, grade_hint, grade_thresholds_json, auto_approval_rules_json, updated_by) VALUES
('无法充电·桩体', '无法充电·桩体 · SOP步骤', 'V3.0', 'published', '时序+可视混合类',
 '["确认车辆已熄火、枪头插到位并听到锁止声","查看桩体指示灯颜色与屏幕报错代码","引导客户断电1分钟后重新上电复测"]',
 '["核对平台报文与故障时点充电记录","现场测量输出电压/PE接地并与同站对照","单变量替换（枪头/模块）并留复测依据"]',
 '["photo","platform_data"]',
 'A级需平台报文/日志佐证；B级需现场采集与对照；C级仅现象描述禁止换装',
 '{"A":"平台故障码命中且有日志","B":"现场实测电压/对照记录>=2项","C":"仅口述现象无日志"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('充电中断·枪头', '充电中断·枪头/桩体 · SOP步骤', 'V3.0', 'published', '时序类（故障时点+充电记录）',
 '["记录中断精确时间（到分钟）及车端提示","检查枪头与插座是否松动或过热并重新插拔","条件允许时换枪或换车对照测试"]',
 '["调取平台会话停止原因与电流曲线","现场检测枪温、接触器与接地电阻","单变量替换测试并留痕"]',
 '["timestamp_log","platform_data","swap_test"]',
 'A级需平台停止原因+日志；B级需同站对照或替换测试；C级禁止换装',
 '{"A":"平台停止原因明确为桩端硬件故障","B":"同站对照确认非车端问题","C":"无法复现"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('离线失联·通信模块', '离线失联·通信模块 · SOP步骤', 'V3.0', 'published', '时序/通信类（照片无效）',
 '["确认桩体电源正常与网络指示灯状态","记录断网大致时间并观察周边4G信号","引导断电1分钟后上电观察重连"]',
 '["核查SIM卡槽接触与天线连接","核对SIM到期时间与程序版本","采集本地通信日志并与同站其他桩对照"]',
 '["timestamp_log","site_compare","platform_data"]',
 'A级需通信日志/SIM状态佐证；B级需现场信号与卡槽核查；C级禁止换装',
 '{"A":"确认4G模块硬件失效","B":"排除SIM欠费与弱信号","C":"偶发离线"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('黑屏显示异常·屏幕', '黑屏显示异常·屏幕 · SOP步骤', 'V3.0', 'published', '可视类（屏幕画面照片/短视频）',
 '["拍摄屏幕黑屏或花屏的清晰照片","确认现场供电正常且无跳闸","断电1分钟后重启观察屏幕是否恢复"]',
 '["现场核验屏幕排线与供电电压","读取桩体日志确认是否系统卡死","更换显示模块后复测启动画面"]',
 '["photo","video"]',
 'A级需日志佐证系统故障；B级需现场供电核验；C级禁止换装',
 '{"A":"日志明确显示模块故障","B":"排线/供电问题现场确认","C":"偶发无法复现"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('枪锁卡滞·枪头', '枪锁卡滞·枪头 · SOP步骤', 'V3.0', 'published', '可视+操作类（录屏优先）',
 '["录下插枪-锁止-拔枪全过程短视频","检查锁止插针是否弯曲或有异物","换用同站另一把枪对照验证"]',
 '["现场拆检枪锁机构并留存照片","测量锁止电磁铁动作电流","更换枪头后完整插拔复测"]',
 '["video","photo"]',
 'A级需拆检证据；B级需对照验证记录；C级禁止换装',
 '{"A":"锁止机构明确损坏","B":"异物/磨损现场清除","C":"偶发卡滞"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('烧蚀破损·外观件', '烧蚀破损·外观件 · SOP步骤', 'V3.0', 'published', '可视类（清晰照片或短视频）',
 '["确认现场无漏电冒烟等安全风险","拍摄受损部位全景与细节清晰照片","停止使用该枪并等待工程师上门"]',
 '["核验实物损伤程度与绝缘状态","测量绝缘与接触电阻并留数据","更换外观件/线束后完整复测"]',
 '["photo","video"]',
 'A级需照片+绝缘数据；B级需现场核验；安全类缺陷即时停用',
 '{"A":"烧蚀明确且绝缘异常","B":"外观破损无电气异常","C":"仅口述"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('计量计费异常·计量/平台', '计量计费异常·计量/平台 · SOP步骤', 'V3.0', 'published', '平台账单+电量对照',
 '["核对充电订单号、起止时间与账单金额","确认车端表显充电量与结算电量差异","留存异常订单截图或订单编号"]',
 '["核查电表计量模块脉冲与CT接线","对比平台原始报文电量与本地电表读数","确认计量误差是否超出国标范围"]',
 '["platform_data","timestamp_log"]',
 'A级需电表与平台报文差异佐证；B级需现场校准记录；C级仅客户主观异议',
 '{"A":"计量误差>2%且电表故障","B":"需现场校准复测","C":"仅客户主观异议"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('空开跳闸·配电箱', '空开跳闸·配电箱 · SOP步骤', 'V3.0', 'published', '可视+电气测量类',
 '["拍摄配电箱空开状态与铭牌照片","确认跳闸时机（插枪即跳/充电中跳）","合闸一次观察是否复跳并记录"]',
 '["现场测量漏保动作值与线路绝缘","核验线径、空开规格与接地阻值","区分桩端漏电与配电侧容量问题"]',
 '["photo","timestamp_log"]',
 'A级需漏电实测；B级需配电侧核验；涉及施工责任走安装整改',
 '{"A":"桩端漏电实测成立","B":"配电侧容量/空开选型问题","C":"未复现"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":true},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin'),
('安装接线缺陷·施工工艺', '安装接线缺陷·施工工艺 · SOP步骤', 'V3.0', 'published', '可视类（现场照片为主）',
 '["确认现场无漏电冒烟等安全风险","请客户拍摄安装位置、配电箱与铭牌照片","核对原始安装验收单与施工服务商"]',
 '["现场核验线径、空开规格与接地阻值","留存整改前后对比照片","关联原安装服务商责任归属"]',
 '["photo","video"]',
 '安装施工问题优先走安装整改，非设备本身故障禁止换装',
 '{"A":"明确施工不符合规范","B":"需现场核查责任归属","C":"无现场照片"}',
 '[{"id":"r1","label":"条件1 故障码命中换装清单","enabled":false},{"id":"r2","label":"条件2 必填证据齐全且设备在保","enabled":true},{"id":"r3","label":"条件3 同SN历史换装次数未超阈值(<=2次)","enabled":true}]',
 'admin');

-- 3) 存量工单分类映射（保持历史工单可被新 SOP 联动命中）
UPDATE problem SET category = '无法充电·桩体'        WHERE category = '无法充电';
UPDATE problem SET category = '充电中断·枪头'        WHERE category = '充电中断';
UPDATE problem SET category = '离线失联·通信模块'    WHERE category = '设备离线';
UPDATE problem SET category = '计量计费异常·计量/平台' WHERE category = '计费异常';
UPDATE problem SET category = '安装接线缺陷·施工工艺' WHERE category = '安装问题';

-- 4) "其他"兜底类按现象关键词拆分
UPDATE problem SET category = '枪锁卡滞·枪头'     WHERE category = '其他' AND title LIKE '%枪%';
UPDATE problem SET category = '黑屏显示异常·屏幕'  WHERE category = '其他' AND (title LIKE '%屏%' OR title LIKE '%黑%');
UPDATE problem SET category = '空开跳闸·配电箱'    WHERE category = '其他' AND (title LIKE '%空开%' OR title LIKE '%跳闸%' OR title LIKE '%电箱%');
UPDATE problem SET category = '烧蚀破损·外观件'    WHERE category = '其他' AND (title LIKE '%烧%' OR title LIKE '%破%' OR title LIKE '%外观%');
UPDATE problem SET category = '无法充电·桩体'      WHERE category = '其他';
