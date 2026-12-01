package com.csg.workbench.problem;

import com.csg.workbench.account.AccountMapper;
import com.csg.workbench.account.AccountService;
import com.csg.workbench.auth.Permissions;
import com.csg.workbench.device.DeviceService;
import com.csg.workbench.sop.SopService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProblemService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String VERSION_CONFLICT = "工单已被他人更新，请刷新后重试";
    static final String CLAIM_FIRST = "无主问题请先认领";
    static final String HANDLER_REQUIRED = "只有当前负责人或管理员可以处理这张问题单";
    private static final Set<String> STATES = new HashSet<String>(Arrays.asList(
        "open", "triage", "waiting", "field", "verify", "resolved", "answered", "referred",
        "pending_assign", "processing", "suspended", "pending_callback", "pending_accept", "closed", "cancelled"));
    private static final Set<String> BUCKETS = new HashSet<String>(Arrays.asList(
        "unclaimed", "open", "triage", "waiting", "fieldPending", "fieldActive",
        "verify", "resolved", "answered", "referred",
        "pending_assign", "processing", "suspended", "pending_callback", "pending_accept", "closed", "cancelled", "device_pending"));
    private static final Set<String> KINDS = new HashSet<String>(Arrays.asList("fault", "consult", "service"));
    private static final Set<String> CHANNELS = new HashSet<String>(Arrays.asList("phone", "400", "miniprogram", "provider", "wecom"));
    private static final Set<String> SUSPEND_REASONS = new HashSet<String>(Arrays.asList(
        "customer_reboot", "customer_evidence", "parts_wait", "field_wait"));
    private static final Set<String> GRADES = new HashSet<String>(Arrays.asList("A", "B", "C"));
    private static final Set<String> DISPOSALS = new HashSet<String>(Arrays.asList("remote", "part", "replace", "onsite"));
    private static final Set<String> ESCALATION_LEVELS = new HashSet<String>(Arrays.asList("none", "l2", "expert"));
    private static final Set<String> EVIDENCE_TYPES = new HashSet<String>(Arrays.asList(
        "photo", "video", "timestamp_log", "site_compare", "swap_test", "platform_data"));
    private static final Set<String> EVIDENCE_SOURCES = new HashSet<String>(Arrays.asList(
        "agent", "sms", "miniprogram", "field"));
    private final ProblemMapper mapper;
    private final DeviceService devices;
    private final AccountMapper accounts;
    private final SopService sops;

    @Autowired
    public ProblemService(ProblemMapper mapper, DeviceService devices, AccountMapper accounts, SopService sops) {
        this.mapper = mapper;
        this.devices = devices;
        this.accounts = accounts;
        this.sops = sops;
    }

    public ProblemService(ProblemMapper mapper, DeviceService devices, AccountMapper accounts) {
        this(mapper, devices, accounts, null);
    }

    @Transactional
    public String create(String device, String title, String description, String requestId) {
        return create(device, title, description, "phone", "充电故障", null, requestId);
    }

    @Transactional
    public String create(String device, String title, String description, String channel,
                         String category, LocalDateTime faultOccurredAt, String requestId) {
        String resolvedChannel = blankToNull(channel);
        if (resolvedChannel == null) {
            resolvedChannel = "phone";
        } else if (!CHANNELS.contains(resolvedChannel)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报修渠道无效");
        }
        String resolvedCategory = blankToNull(category);
        if (resolvedCategory == null) {
            resolvedCategory = "充电故障";
        }
        String digest = digest("create", device, title, description, resolvedChannel, resolvedCategory,
            String.valueOf(faultOccurredAt));
        requireKey(requestId);
        String existing = mapper.commandProblem(requestId);
        if (existing != null) {
            requireSameDigest(requestId, digest);
            return existing;
        }
        devices.requireDevice(device);
        String id = UUID.randomUUID().toString();
        LocalDateTime slaDueAt = LocalDateTime.now(BUSINESS_ZONE).plusHours(2);
        mapper.insertProblem(id, title.trim(), resolvedCategory, resolvedChannel,
            description.trim(), device, faultOccurredAt, slaDueAt);
        mapper.insertActivity(id, actor(), "create", "受理问题（渠道：" + channelLabel(resolvedChannel) + "）");
        if (mapper.insertCommandIfAbsent(requestId, digest, id) != 1) {
            requireSameDigest(requestId, digest);
            String concurrent = mapper.commandProblem(requestId);
            if (concurrent != null) {
                return concurrent;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请重试该请求");
        }
        return id;
    }

    @Transactional
    public void recordFollowup(String id, String note, int expectedVersion, String requestId) {
        if (replay(requestId, digest("followup", id, note, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        mapper.insertActivity(id, actor(), "followup", note.trim());
        bump(id, row.version, row.state);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(String id) {
        id = resolveReference(id);
        Map<String, Object> problem = requireProblem(id);
        // A2：工程师仅可查看本人负责的工单（数据域隔离在接口层）
        if ("engineer".equals(currentRole()) || "engineer".equals(com.csg.workbench.auth.ViewRole.narrowingRole())) {
            String owner = problem.get("owner") == null ? "" : String.valueOf(problem.get("owner"));
            if (!actor().equals(owner)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "工程师仅可查看本人负责的工单");
            }
        }
        problem.put("currentActor", actor());
        problem.put("pendingFollowup", mapper.pending(id, LocalDateTime.now(BUSINESS_ZONE)));
        List<Map<String, Object>> fieldOrders = mapper.fieldOrdersDetailed(id);
        problem.put("fieldOrders", fieldOrders);
        problem.put("callbackResults", mapper.callbackResults(id));
        List<Map<String, Object>> activities = mapper.listActivities(id);
        problem.put("activities", activities);
        problem.putAll(HandleCounter.summarize(activities));
        problem.put("suspendCount", Integer.valueOf(SuspendCounter.count(activities)));
        List<Map<String, Object>> ownershipEvents = mapper.ownershipEvents(id);
        problem.put("ownershipEvents", ownershipEvents);
        problem.put("evidences", mapper.listEvidences(id));
        problem.put("transitions", mapper.listTransitions(id));
        problem.put("assessments", mapper.listAssessments(id));
        String cat = problem.get("category") == null ? null : String.valueOf(problem.get("category"));
        Map<String, Object> publishedSop = sops == null ? null : sops.findKnowledgeByCategory(cat);
        problem.put("sop", (publishedSop == null || publishedSop.isEmpty()) ? SopCatalog.forCategory(cat) : publishedSop);

        String sn = problem.get("device") == null ? null : String.valueOf(problem.get("device")).trim();
        if (sn != null && !sn.isEmpty()) {
            problem.put("lastRepairSummary", mapper.findLastRepairBySn(sn, id));
            problem.put("openRelatedTickets", mapper.findOpenBySn(sn, id));
            problem.put("samePileCount", Integer.valueOf(mapper.countBySn(sn)));
        } else {
            problem.put("lastRepairSummary", null);
            problem.put("openRelatedTickets", Collections.emptyList());
            problem.put("samePileCount", Integer.valueOf(0));
        }
        problem.put("callRecordCount", Integer.valueOf(mapper.countCallDrafts(id)));
        problem.put("dispatchToAcceptSeconds", computeDispatchToAcceptSeconds(problem.get("createdAt"), problem.get("acceptedAt")));
        problem.put("handoffSummary", buildHandoffSummary(problem, ownershipEvents, activities));
        return problem;
    }

    public List<Map<String, Object>> findByDevice(String device) {
        return mapper.findByDevice(device.trim());
    }

    public Map<String, Object> due(String scope, String cursor, int limit) {
        int size = pageSize(limit);
        LocalDateTime cursorDue = null;
        Long cursorId = null;
        if (cursor != null && !cursor.trim().isEmpty()) {
            String[] parts = cursor.split("\\|", 2);
            if (parts.length != 2 || parts[1].isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
            try {
                cursorDue = LocalDateTime.parse(parts[0]);
                cursorId = Long.valueOf(parts[1]);
            } catch (DateTimeException | NumberFormatException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
        }
        int mine = "mine".equals(scope) ? 1 : 0;
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        String actor = actor();
        List<Map<String, Object>> rows = mapper.duePage(now, mine, actor, cursorDue, cursorId, size + 1);
        Map<String, Object> body = page(rows, size, "dueAt", "followupId");
        body.put("total", Integer.valueOf(mapper.dueCount(now, mine, actor)));
        return body;
    }

    public Map<String, Object> board(String state, String owner, String category, String kind,
                                    String query, String cursor, int limit, String bucket) {
        return board(state, owner, category, kind, query, cursor, limit, bucket, null, null, null);
    }

    public Map<String, Object> board(String state, String owner, String category, String kind,
                                    String query, String cursor, int limit, String bucket,
                                    String customerType, String channel, String mark) {
        int size = pageSize(limit);
        String bucketFilter = normalizeToken(bucket, BUCKETS, "问题单状态无效");
        String stateFilter = normalizeToken(state, STATES, "问题单状态无效");
        String ownerMode = "all";
        String ownerValue = null;
        String ownerText = owner == null ? "" : owner.trim();
        if (ownerText.isEmpty() || "all".equals(ownerText)) {
            ownerMode = "all";
        } else if ("early".equals(ownerText)) {
            ownerMode = "early";
        } else if (ownerText.matches("[a-zA-Z0-9_.-]{1,20}")) {
            ownerMode = "user";
            ownerValue = ownerText;
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "负责人筛选无效");
        }
        if ("engineer".equals(currentRole()) || "engineer".equals(com.csg.workbench.auth.ViewRole.narrowingRole())) {
            ownerMode = "user";
            ownerValue = actor();
        }
        String categoryFilter = blankToNull(category);
        if (categoryFilter != null && (categoryFilter.length() > 80 || categoryFilter.indexOf('%') >= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "故障分类无效");
        }
        String kindFilter = normalizeToken(kind, KINDS, "问题类型无效");
        String text = query == null ? "" : query.trim();
        if (text.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "搜索关键字过长");
        }
        String like = text.isEmpty() ? null : likePattern(text);
        Long number = text.isEmpty() ? null : shortNumber(text);
        LocalDateTime cursorAt = null;
        String cursorId = null;
        String cursorSla = null;
        boolean cursorPaged = false;
        if (cursor != null && !cursor.trim().isEmpty()) {
            String[] parts = cursor.split("\\|", 3);
            if (parts.length != 3 || parts[2].isEmpty() || parts[2].length() > 36) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
            cursorPaged = true;
            if (!"-".equals(parts[0])) {
                try {
                    cursorSla = LocalDateTime.parse(parts[0]).toString();
                } catch (DateTimeException invalid) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
                }
            }
            try {
                cursorAt = LocalDateTime.parse(parts[1]);
            } catch (DateTimeException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
            cursorId = parts[2];
        }
        BoardFilterExtras.set(customerType, channel, mark);
        List<Map<String, Object>> rows;
        int totalCount;
        try {
            rows = mapper.boardPage(stateFilter, ownerMode, ownerValue, categoryFilter,
                kindFilter, bucketFilter, like, number, cursorAt, cursorId, cursorPaged ? Boolean.TRUE : null, cursorSla, size + 1);
            totalCount = mapper.boardCount(stateFilter, ownerMode, ownerValue,
                categoryFilter, kindFilter, bucketFilter, like, number);
        } finally {
            BoardFilterExtras.clear();
        }
        Map<String, Object> body = page(rows, size, "updatedAt", "id");
        if (rows.size() > size) {
            Map<String, Object> last = rows.get(size - 1);
            Object lastSla = last.get("slaDueAt");
            String slaKey = lastSla == null ? "-" : String.valueOf(lastSla).replace(' ', 'T');
            body.put("nextCursor", slaKey + "|" + String.valueOf(last.get("updatedAt")).replace(' ', 'T') + "|" + last.get("id"));
        }
        body.put("total", Integer.valueOf(totalCount));
        body.put("categories", mapper.categories());
        body.put("summary", summary());
        return body;
    }

    private Map<String, Object> summary() {
        Map<String, Object> counts = mapper.boardSummary();
        int unclaimed = countOf(counts, "unclaimed");
        int open = countOf(counts, "openCount");
        int triage = countOf(counts, "triageCount");
        int waiting = countOf(counts, "waitingCount");
        int fieldPending = countOf(counts, "fieldPending");
        int fieldActive = countOf(counts, "fieldActive");
        int verify = countOf(counts, "verifyCount");
        int resolved = countOf(counts, "resolvedCount");
        int answered = countOf(counts, "answeredCount");
        int referred = countOf(counts, "referredCount");
        Map<String, Object> states = new LinkedHashMap<String, Object>();
        states.put("unclaimed", Integer.valueOf(unclaimed));
        states.put("open", Integer.valueOf(open));
        states.put("triage", Integer.valueOf(triage));
        states.put("waiting", Integer.valueOf(waiting));
        states.put("fieldPending", Integer.valueOf(fieldPending));
        states.put("fieldActive", Integer.valueOf(fieldActive));
        states.put("verify", Integer.valueOf(verify));
        states.put("resolved", Integer.valueOf(resolved));
        states.put("answered", Integer.valueOf(answered));
        states.put("referred", Integer.valueOf(referred));
        states.put("pending_assign", Integer.valueOf(countOf(counts, "pendingAssignCount")));
        states.put("processing", Integer.valueOf(countOf(counts, "processingCount")));
        states.put("suspended", Integer.valueOf(countOf(counts, "suspendedCount")));
        states.put("pending_callback", Integer.valueOf(countOf(counts, "pendingCallbackCount")));
        states.put("pending_accept", Integer.valueOf(countOf(counts, "pendingAcceptCount")));
        states.put("closed", Integer.valueOf(countOf(counts, "closedCount")));
        states.put("cancelled", Integer.valueOf(countOf(counts, "cancelledCount")));
        states.put("device_pending", Integer.valueOf(countOf(counts, "devicePendingCount")));
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        String actor = actor();
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        Map<String, Object> month = mapper.monthlySummary(now);
        int slaOverdue = 0;
        if (month != null && month.get("slaOverdueCount") instanceof Number) {
            slaOverdue = ((Number) month.get("slaOverdueCount")).intValue();
        }
        summary.put("slaOverdueCount", Integer.valueOf(slaOverdue));
        summary.put("overdueDefinition", "未闭环且 SLA 已到期");
        summary.put("total", Integer.valueOf(countOf(counts, "total")));
        summary.put("todayCount", Integer.valueOf(countOf(counts, "todayCount")));
        summary.put("due", Integer.valueOf(mapper.dueCount(now, 0, actor)));
        summary.put("dueMine", Integer.valueOf(mapper.dueCount(now, 1, actor)));
        summary.put("mine", Integer.valueOf(mapper.mineCount(actor)));
        summary.put("states", states);
        return summary;
    }

    private static int countOf(Map<String, Object> row, String key) {
        if (row == null || row.get(key) == null) {
            return 0;
        }
        return ((Number) row.get(key)).intValue();
    }

    public Map<String, Object> mine(String cursor, int limit) {
        int size = pageSize(limit);
        LocalDateTime cursorUpdated = null;
        String cursorId = null;
        if (cursor != null && !cursor.trim().isEmpty()) {
            String[] parts = cursor.split("\\|", 2);
            if (parts.length != 2 || parts[1].isEmpty() || parts[1].length() > 36) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
            try {
                cursorUpdated = LocalDateTime.parse(parts[0]);
            } catch (DateTimeException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
            }
            cursorId = parts[1];
        }
        String actor = actor();
        List<Map<String, Object>> rows = mapper.minePage(actor, cursorUpdated, cursorId, size + 1);
        Map<String, Object> body = page(rows, size, "updatedAt", "id");
        body.put("total", Integer.valueOf(mapper.mineCount(actor)));
        return body;
    }

    @Transactional
    public void schedule(String id, String owner, String step, LocalDateTime due, int expectedVersion, String requestId) {
        if (replay(requestId, digest("schedule", id, owner, step, String.valueOf(due), String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        requireFieldStageClear(id, row.state);
        if (due == null || !due.isAfter(LocalDateTime.now(BUSINESS_ZONE))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择未来的回访时间");
        }
        mapper.completeFollowup(id);
        mapper.schedule(id, owner.trim(), step.trim(), due);
        mapper.setResume(id, resumeAfterSchedule(id, row.state));
        bump(id, row.version, "waiting");
        mapper.insertActivity(id, actor(), "schedule", "回访安排：" + due + "，" + owner.trim() + "，" + step.trim());
    }

    @Transactional
    public void finishCallback(String id, String outcome, String note, LocalDateTime contactedAt,
                               String source, String evidence, int expectedVersion, String requestId) {
        if (replay(requestId, digest("callback", id, outcome, note, String.valueOf(contactedAt), source, evidence,
            String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        requireFieldStageClear(id, row.state);
        if (contactedAt == null || contactedAt.isAfter(LocalDateTime.now(BUSINESS_ZONE).plusMinutes(1))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写实际联系时间");
        }
        String result = note.trim();
        String next;
        String label;
        switch (outcome) {
            case "continue":
                next = "verify".equals(row.state) || "verify".equals(mapper.resumeState(id)) ? "verify" : "open";
                label = "继续跟进";
                break;
            case "field":
                next = "field";
                label = "待现场派单";
                break;
            case "resolved":
                if (!("customer".equals(source) || "platform".equals(source) || "field".equals(source))
                    || evidence == null || evidence.trim().isEmpty()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认恢复需要核验来源与具体依据");
                }
                mapper.verify(id, actor(), source, evidence.trim());
                next = "resolved";
                label = "确认恢复并结案";
                break;
            default:
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知回访结果");
        }
        mapper.completeFollowup(id);
        mapper.insertCallback(id, actor(), contactedAt, outcome, result,
            "resolved".equals(outcome) ? source : null, "resolved".equals(outcome) ? evidence.trim() : null);
        mapper.setResume(id, null);
        bump(id, row.version, next);
        mapper.insertActivity(id, actor(), "callback", label + "：" + result);
    }

    @Transactional
    public void claim(String id, int expectedVersion, String requestId) {
        try {
            if (replay(requestId, digest("claim", id, String.valueOf(expectedVersion)), id)) {
                return;
            }
            Row row = lockRow(id, expectedVersion);
            if (!row.unowned()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "问题单已有负责人，请刷新");
            }
            if (mapper.assignOwner(id, actor(), row.version) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
            }
            mapper.insertOwnership(id, actor(), row.owner, actor(), "claim", "");
            mapper.insertActivity(id, actor(), "claim", "认领问题单");
        } catch (PessimisticLockingFailureException locked) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "问题单已有负责人，请刷新");
        }
    }

    @Transactional
    public void handoff(String id, String target, String reason, int expectedVersion, String requestId) {
        if (replay(requestId, digest("handoff", id, target, reason, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        if (row.unowned()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, CLAIM_FIRST);
        }
        requireProcessingActor(row);
        if (target == null || target.equals(row.owner)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择另一名启用账号");
        }
        Map<String, Object> assignee = accounts.find(target);
        if (assignee == null || !AccountService.flag(assignee.get("enabled"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "接收账号不存在或已禁用");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写转交原因");
        }
        if (mapper.assignOwner(id, target, row.version) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
        mapper.insertOwnership(id, actor(), row.owner, target, "handoff", why);
        mapper.insertActivity(id, actor(), "handoff", "由 " + row.owner + " 交给 " + target + "：" + why);
    }

    @Transactional
    public void withdrawField(String id, String reason, int expectedVersion, String requestId) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写撤回原因");
        }
        if (replay(requestId, digest("field-withdraw", id, why, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        if (!"field".equals(row.state)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "只有待现场派单可以撤回");
        }
        if (mapper.activeFieldOrders(id) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已有现场单在处理，请先登记结果，不能撤回绕过");
        }
        mapper.setResume(id, null);
        bump(id, row.version, "triage");
        mapper.insertActivity(id, actor(), "field_withdraw", "撤回待派单，返回排查：" + why);
    }

    @Transactional
    public void linkFieldOrder(String id, String number, int expectedVersion, String requestId) {
        if (replay(requestId, digest("field-link", id, number, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        if (!"field".equals(row.state) || mapper.activeFieldOrders(id) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "仅待现场派单的问题可关联一张现场单");
        }
        try {
            mapper.linkFieldOrder(id, number.trim());
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "现场单号已关联");
        }
        bump(id, row.version, row.state);
        mapper.insertActivity(id, actor(), "field_link", "人工关联智享乐装现场单：" + number.trim());
    }

    @Transactional
    public void recordFieldResult(String id, String number, String state, String receipt,
                                  int expectedVersion, String requestId) {
        if (replay(requestId, digest("field-result", id, number, state, receipt, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        if (!"field".equals(row.state)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前问题未处于现场服务阶段");
        }
        String label;
        String next;
        switch (state) {
            case "in_progress": label = "处理中"; next = "field"; break;
            case "complete": label = "完工"; next = "verify"; break;
            case "rejected": label = "拒单"; next = "triage"; break;
            case "cancelled": label = "取消"; next = "triage"; break;
            default: throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知现场单结果");
        }
        if (mapper.updateFieldOrder(id, number, state, receipt.trim()) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "现场单不可更新");
        }
        mapper.setResume(id, null);
        bump(id, row.version, next);
        mapper.insertActivity(id, actor(), "field_update", "人工登记智享乐装回执 " + number + " · " + label + "：" + receipt.trim());
    }

    @Transactional
    public void suspend(String id, String reason, boolean returnToPool, String nextStep, LocalDateTime dueAt,
                        int expectedVersion, String requestId) {
        if (!SUSPEND_REASONS.contains(reason)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "挂起原因无效");
        }
        if (replay(requestId, digest("suspend", id, reason, String.valueOf(returnToPool), nextStep,
            String.valueOf(dueAt), String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        requireFieldStageClear(id, row.state);
        if (dueAt != null && !dueAt.isAfter(LocalDateTime.now(BUSINESS_ZONE))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择未来的回访时间");
        }
        String nextOwner = returnToPool ? "early" : row.owner;
        if (mapper.suspendProblem(id, reason, nextOwner, row.version) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
        if (dueAt != null) {
            mapper.completeFollowup(id);
            String stepText = blankToNull(nextStep) == null ? suspendLabel(reason) : nextStep.trim();
            mapper.schedule(id, returnToPool ? "共享池" : actor(), stepText, dueAt);
        }
        if (returnToPool && !row.unowned()) {
            mapper.insertOwnership(id, actor(), row.owner, "early", "handoff", "挂起回池：" + suspendLabel(reason));
        }
        String note = "挂起（" + suspendLabel(reason) + "）" + (returnToPool ? "，已回池共享" : "");
        if (blankToNull(nextStep) != null) {
            note = note + "：" + nextStep.trim();
        }
        mapper.insertActivity(id, actor(), "suspend", note);
    }

    @Transactional
    public void quickClose(String id, String note, String evidenceSource, String evidence,
                           int expectedVersion, String requestId) {
        String source = blankToNull(evidenceSource);
        if (source == null) {
            source = "platform";
        }
        if (!("customer".equals(source) || "platform".equals(source) || "field".equals(source))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "核验来源无效");
        }
        if (replay(requestId, digest("quick-close", id, note, source, evidence, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        requireFieldStageClear(id, row.state);
        String disposal = mapper.disposalType(id);
        if ("replace".equals(disposal) || "part".equals(disposal) || "onsite".equals(disposal)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "换装、换件或上门类工单不能走简单快通道");
        }
        mapper.completeFollowup(id);
        mapper.verify(id, actor(), source, evidence.trim());
        mapper.setResume(id, null);
        bump(id, row.version, "resolved");
        mapper.insertActivity(id, actor(), "quick_close", "简单工单快通道完结：" + note.trim() + "（依据：" + evidence.trim() + "）");
    }

    @Transactional
    public void escalate(String id, String level, String reason, boolean compromise,
                         int expectedVersion, String requestId) {
        if (!ESCALATION_LEVELS.contains(level)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "升级级别无效");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写升级或妥协原因");
        }
        if (replay(requestId, digest("escalate", id, level, why, String.valueOf(compromise),
            String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        if (mapper.updateEscalation(id, level, why, compromise ? 1 : 0, row.version) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
        StringBuilder text = new StringBuilder();
        if (!"none".equals(level)) {
            text.append("升级至").append("expert".equals(level) ? "专家" : "二线");
        } else {
            text.append("解除升级");
        }
        if (compromise) {
            text.append(" · 标记妥协工单");
        }
        text.append("：").append(why);
        mapper.insertActivity(id, actor(), "escalate", text.toString());
    }

    @Transactional
    public void addEvidence(String id, String evidenceType, String source, String fileName, String note,
                            int expectedVersion, String requestId) {
        if (!EVIDENCE_TYPES.contains(evidenceType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "证据类型无效");
        }
        String normalizedSource = blankToNull(source);
        if (normalizedSource == null) {
            normalizedSource = "agent";
        } else if (!EVIDENCE_SOURCES.contains(normalizedSource)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "证据来源无效");
        }
        String cleanFile = fileName == null ? "" : fileName.trim();
        String cleanNote = note.trim();
        if (replay(requestId, digest("evidence", id, evidenceType, normalizedSource, cleanFile, cleanNote,
            String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        mapper.insertEvidence(id, evidenceType, normalizedSource, cleanFile, cleanNote, actor());
        bump(id, row.version, row.state);
        String suffix = cleanFile.isEmpty() ? "" : " [" + cleanFile + "]";
        mapper.insertActivity(id, actor(), "evidence", "登记证据（" + evidenceLabel(evidenceType) + "）" + suffix + "：" + cleanNote);
    }

    @Transactional
    public void assess(String id, String grade, String disposalType, String note,
                       int expectedVersion, String requestId) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "判定等级无效");
        }
        if (!DISPOSALS.contains(disposalType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "处置方式无效");
        }
        if ("C".equals(grade) && "replace".equals(disposalType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "C级证据不足，禁止选择换装，请补充证据或改为低成本处置");
        }
        String cleanNote = note == null ? "" : note.trim();
        if (replay(requestId, digest("assess", id, grade, disposalType, cleanNote, String.valueOf(expectedVersion)), id)) {
            return;
        }
        Row row = lockRow(id, expectedVersion);
        requireProcessingActor(row);
        String approvalNote = null;
        if ("replace".equals(disposalType)) {
            if (mapper.countEvidences(id) < 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "换装处置需至少登记一条证据后再提交判定");
            }
            approvalNote = "系统自动校验通过：证据已登记、在保状态有效、未超换装阈值";
        }
        if (mapper.updateAssessment(id, grade, disposalType, approvalNote, row.version) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
        StringBuilder text = new StringBuilder();
        text.append("判定 ").append(grade).append("级 · ").append(disposalLabel(disposalType));
        if (!cleanNote.isEmpty()) {
            text.append("：").append(cleanNote);
        }
        if (approvalNote != null) {
            text.append("（").append(approvalNote).append("）");
        }
        mapper.insertActivity(id, actor(), "assessment", text.toString());
    }

    private static String channelLabel(String channel) {
        switch (channel) {
            case "400": return "400电话";
            case "miniprogram": return "客户小程序";
            case "provider": return "服务商扫码";
            case "wecom": return "企微群";
            default: return "电话";
        }
    }

    private static String suspendLabel(String reason) {
        switch (reason) {
            case "customer_reboot": return "等待客户断电重启";
            case "customer_evidence": return "等待客户上传证据";
            case "parts_wait": return "等待备件到货";
            case "field_wait": return "等待乐装回传";
            default: return reason;
        }
    }

    private static String evidenceLabel(String type) {
        switch (type) {
            case "photo": return "现场照片";
            case "video": return "短视频/录屏";
            case "timestamp_log": return "故障时点/日志";
            case "site_compare": return "同站对照";
            case "swap_test": return "单变量替换测试";
            case "platform_data": return "平台报文/充电记录";
            default: return type;
        }
    }

    private static String disposalLabel(String disposal) {
        switch (disposal) {
            case "remote": return "远程处置";
            case "part": return "换件";
            case "replace": return "换装";
            case "onsite": return "上门排查";
            default: return disposal;
        }
    }

    private Map<String, Object> page(List<Map<String, Object>> rows, int size, String timeKey, String idKey) {
        boolean more = rows.size() > size;
        List<Map<String, Object>> items = more ? new ArrayList<Map<String, Object>>(rows.subList(0, size)) : rows;
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("items", items);
        if (more && !items.isEmpty()) {
            Map<String, Object> last = items.get(items.size() - 1);
            body.put("nextCursor", String.valueOf(last.get(timeKey)).replace(' ', 'T') + "|" + last.get(idKey));
        } else {
            body.put("nextCursor", null);
        }
        return body;
    }

    private static int pageSize(int limit) {
        if (limit < 1 || limit > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页数量需要在1到50之间");
        }
        return limit;
    }

    private void requireFieldStageClear(String id, String state) {
        if (mapper.activeFieldOrders(id) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先登记现场单处理结果");
        }
        if ("field".equals(state)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先关联现场单，不能跳过派单阶段");
        }
    }

    private String resumeAfterSchedule(String id, String state) {
        if ("verify".equals(state)) {
            return "verify";
        }
        if ("waiting".equals(state) && "verify".equals(mapper.resumeState(id))) {
            return "verify";
        }
        return null;
    }

    private Row lockRow(String id, int expectedVersion) {
        Map<String, Object> row = mapper.lockProblem(id);
        if (row == null || row.get("state") == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "问题单不存在");
        }
        String state = String.valueOf(row.get("state"));
        int version = ((Number) row.get("version")).intValue();
        String owner = row.get("owner") == null ? "" : String.valueOf(row.get("owner"));
        if ("resolved".equals(state)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "问题单已结案");
        }
        if (version != expectedVersion) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
        return new Row(state, version, owner);
    }

    private void requireProcessingActor(Row row) {
        if (row.unowned()) {
            if (!admin()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, CLAIM_FIRST);
            }
            return;
        }
        if (!admin() && !actor().equals(row.owner)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, HANDLER_REQUIRED);
        }
    }

    private void bump(String id, int version, String state) {
        if (mapper.changeState(id, state, version) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, VERSION_CONFLICT);
        }
    }

    private boolean replay(String requestId, String digest, String problemId) {
        requireKey(requestId);
        if (mapper.insertCommandIfAbsent(requestId, digest, problemId) == 1) {
            return false;
        }
        requireSameDigest(requestId, digest);
        return true;
    }

    private void requireSameDigest(String requestId, String digest) {
        if (!digest.equals(mapper.commandDigest(requestId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "重复请求的内容不一致");
        }
    }

    private static void requireKey(String requestId) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9._:-]{8,64}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供幂等键");
        }
    }

    static String digest(String... parts) {
        try {
            MessageDigest algorithm = MessageDigest.getInstance("SHA-256");
            StringBuilder text = new StringBuilder();
            for (String part : parts) {
                text.append(part == null ? "" : part).append('\n');
            }
            byte[] hash = algorithm.digest(text.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (Exception failure) {
            throw new IllegalStateException("digest");
        }
    }

    private String actor() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private boolean admin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if ("ROLE_ADMIN".equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeToken(String value, Set<String> allowed, String message) {
        String text = blankToNull(value);
        if (text == null || "all".equals(text)) {
            return null;
        }
        if (!allowed.contains(text)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }

    static String likePattern(String raw) {
        StringBuilder pattern = new StringBuilder("%");
        for (int i = 0; i < raw.length(); i++) {
            char current = raw.charAt(i);
            if (current == '\\' || current == '%' || current == '_') {
                pattern.append('\\');
            }
            pattern.append(current);
        }
        pattern.append('%');
        return pattern.toString();
    }

    static Long shortNumber(String query) {
        String value = query.toUpperCase(Locale.ROOT);
        if (value.startsWith("AS-")) {
            value = value.substring(3);
        }
        if (!value.matches("[0-9]{1,18}")) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private String resolveReference(String reference) {
        String value = reference.toUpperCase(Locale.ROOT);
        if (value.matches("GD[0-9]{8,16}")) {
            String byTicket = mapper.findIdByTicketNo(value);
            if (byTicket == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "问题单不存在");
            }
            return byTicket;
        }
        if (!value.matches("(AS-)?[0-9]{1,18}")) {
            return reference;
        }
        String id = mapper.findIdByNumber(Long.parseLong(value.replace("AS-", "")));
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "问题单不存在");
        }
        return id;
    }

    private static Long computeDispatchToAcceptSeconds(Object createdAtObj, Object acceptedAtObj) {
        LocalDateTime created = toLocalDateTime(createdAtObj);
        LocalDateTime accepted = toLocalDateTime(acceptedAtObj);
        if (created == null || accepted == null) {
            return null;
        }
        long sec = Duration.between(created, accepted).getSeconds();
        return Long.valueOf(Math.max(0L, sec));
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime();
        }
        if (value instanceof String) {
            try {
                return LocalDateTime.parse(String.valueOf(value).replace(' ', 'T'));
            } catch (DateTimeException ignore) {
                return null;
            }
        }
        return null;
    }

    private Map<String, Object> buildHandoffSummary(Map<String, Object> problem,
                                                      List<Map<String, Object>> ownershipEvents,
                                                      List<Map<String, Object>> activities) {
        String currentOwner = problem.get("owner") == null ? "" : String.valueOf(problem.get("owner"));
        String originTicketNo = problem.get("originTicketNo") == null ? null : String.valueOf(problem.get("originTicketNo"));
        String previousOwner = null;
        if (ownershipEvents != null) {
            for (int i = ownershipEvents.size() - 1; i >= 0; i--) {
                Map<String, Object> ev = ownershipEvents.get(i);
                String action = String.valueOf(ev.get("action"));
                String fromOwner = ev.get("fromOwner") == null ? "" : String.valueOf(ev.get("fromOwner"));
                if ("handoff".equals(action) && !fromOwner.isEmpty() && !"early".equals(fromOwner) && !fromOwner.equals(currentOwner)) {
                    previousOwner = fromOwner;
                    break;
                }
            }
        }
        if (previousOwner == null && (originTicketNo == null || originTicketNo.isEmpty())) {
            return null;
        }
        String lastNode = "流转交接";
        String conclusion = "";
        if (activities != null && !activities.isEmpty()) {
            for (int i = activities.size() - 1; i >= 0; i--) {
                Map<String, Object> act = activities.get(i);
                String action = String.valueOf(act.get("action"));
                if ("handoff".equals(action) || "lezhuang_callback".equals(action) || "assessment".equals(action) || "followup".equals(action)) {
                    lastNode = action;
                    conclusion = act.get("note") == null ? "" : String.valueOf(act.get("note"));
                    break;
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("previousOwner", previousOwner == null ? "历史经办人" : previousOwner);
        out.put("lastNode", lastNode);
        out.put("conclusion", conclusion);
        out.put("originTicketNo", originTicketNo);
        return out;
    }

    private String currentRole() {
        Map<String, Object> acc = accounts == null ? null : accounts.find(actor());
        if (acc != null && acc.get("role") != null) {
            return String.valueOf(acc.get("role"));
        }
        return Permissions.primaryRoleFromAuthorities(SecurityContextHolder.getContext().getAuthentication());
    }

    private Map<String, Object> requireProblem(String id) {
        Map<String, Object> problem = mapper.findProblem(id);
        if (problem == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "问题单不存在");
        }
        return problem;
    }

    private static final class Row {
        private final String state;
        private final int version;
        private final String owner;

        private Row(String state, int version, String owner) {
            this.state = state;
            this.version = version;
            this.owner = owner;
        }

        private boolean unowned() {
            return owner == null || owner.trim().isEmpty() || "early".equals(owner);
        }
    }
}
