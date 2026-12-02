package com.csg.workbench.callbridge;

import com.csg.workbench.device.DeviceService;
import com.csg.workbench.problem.ProblemMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CallBridgeRecordingService {
    private static final Logger log = LoggerFactory.getLogger(CallBridgeRecordingService.class);

    private final CallBridgeMapper mapper;
    private final ProblemMapper problems;
    private final DeviceService devices;
    private final CallBridgeEventHub events;
    private final CallBridgeProperties properties;

    public CallBridgeRecordingService(CallBridgeMapper mapper, ProblemMapper problems, DeviceService devices,
                                      CallBridgeEventHub events, CallBridgeProperties properties) {
        this.mapper = mapper;
        this.problems = problems;
        this.devices = devices;
        this.events = events;
        this.properties = properties;
    }

    @Transactional
    public IngestResult ingest(String deviceId, String phone, String callType, int durationSec, String fileName, byte[] body, Long callTimestamp) {
        final byte[] bytes = body == null ? new byte[0] : body;
        return ingestInternal(deviceId, phone, callType, durationSec, fileName, bytes.length, callTimestamp, new TargetWriter() {
            @Override
            public Path write(long recordId, String safeName) {
                return writeFile(recordId, safeName, bytes);
            }
        });
    }

    @Transactional
    public IngestResult ingestFile(String deviceId, String phone, String callType, int durationSec, String fileName,
                                   final Path sourceFile, long fileSize, Long callTimestamp) {
        long size = Math.max(0L, fileSize);
        return ingestInternal(deviceId, phone, callType, durationSec, fileName, size, callTimestamp, new TargetWriter() {
            @Override
            public Path write(long recordId, String safeName) {
                return moveOrCopyFile(recordId, safeName, sourceFile);
            }
        });
    }

    private IngestResult ingestInternal(String deviceId, String phone, String callType, int durationSec, String fileName,
                                        long fileSize, Long callTimestamp, TargetWriter targetWriter) {
        String device = deviceId == null || deviceId.trim().isEmpty() ? "unknown" : deviceId.trim();
        if (!CallBridgePhones.isDeviceId(device)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工作机编号无效");
        }
        String caller = CallBridgePhones.normalize(phone);
        String type = CallBridgePhones.callType(callType);
        String safeName = CallBridgePhones.safeFileName(fileName);
        if (!CallBridgePhones.isAllowedAudioFileName(safeName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的录音文件格式");
        }
        int duration = Math.max(0, durationSec);
        LocalDateTime callStartedAt = callTimestamp != null && callTimestamp >= 946684800000L
            && callTimestamp <= System.currentTimeMillis() + 300_000L
            ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(callTimestamp), java.time.ZoneId.systemDefault())
            : null;
        lock(device);

        Map<String, Object> existing = mapper.findRecordByNatural(device, caller, type, safeName);
        long recordId;
        if (existing == null) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("deviceId", device);
            row.put("phone", caller);
            row.put("callType", type);
            row.put("durationSec", Integer.valueOf(duration));
            row.put("fileName", safeName);
            row.put("filePath", "");
            row.put("fileSize", Long.valueOf(fileSize));
            row.put("callStartedAt", callStartedAt);
            try {
                mapper.insertRecord(row);
                recordId = CallBridgeViews.longValue(row.get("id")).longValue();
            } catch (DuplicateKeyException duplicate) {
                existing = mapper.findRecordByNatural(device, caller, type, safeName);
                if (existing == null) {
                    throw duplicate;
                }
                recordId = CallBridgeViews.longValue(existing.get("id")).longValue();
            }
        } else {
            recordId = CallBridgeViews.longValue(existing.get("id")).longValue();
        }
        Path file = targetWriter.write(recordId, safeName);
        Map<String, Object> update = new LinkedHashMap<String, Object>();
        update.put("id", Long.valueOf(recordId));
        update.put("durationSec", Integer.valueOf(duration));
        update.put("filePath", file.toString());
        update.put("fileSize", Long.valueOf(fileSize));
        update.put("callStartedAt", callStartedAt);
        mapper.updateRecordFile(update);

        Long draftId = null;
        String draftStatus = CallBridgeDraftPolicy.NONE;
        if (!CallBridgeDraftPolicy.NONE.equals(CallBridgeDraftPolicy.onUpload(type, false))) {
            DraftWrite written = upsertInboundDraft(device, caller, type, duration, Long.valueOf(recordId), null, null, callStartedAt);
            draftId = written.id;
            draftStatus = written.status;
        }
        publishRecord(device, recordId, caller, type, duration, safeName);
        IngestResult result = new IngestResult();
        result.recordId = recordId;
        result.savedName = safeName;
        result.draftId = draftId;
        result.draftStatus = draftStatus;
        return result;
    }

    @Transactional
    public void onHangup(String deviceId, String phone, String direction, String phase, Object startedAt, String username) {
        if (CallBridgeDraftPolicy.NONE.equals(CallBridgeDraftPolicy.onHangup(direction, phase))) {
            return;
        }
        String caller = CallBridgePhones.normalize(phone);
        LocalDateTime started = asTime(startedAt);
        if (!caller.isEmpty() && mapper.findDraftSince(deviceId, caller, started) != null) {
            return;
        }
        String callType = CallBridgeDraftPolicy.hangupCallType(phase);
        String source = CallBridgeDraftPolicy.sourceForSession(deviceId, caller, CallBridgeViews.epochMillis(startedAt));
        if (mapper.findDraftBySource(source) != null) {
            return;
        }
        lock(deviceId);
        if (mapper.findDraftBySource(source) != null) {
            return;
        }
        upsertInboundDraft(deviceId, caller, callType, 0, null, source, username, null);
    }

    @Transactional
    public Map<String, Object> createManualDraft(String username, long recordId) {
        Map<String, Object> record = mapper.findRecord(recordId);
        if (record == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "录音不存在");
        }
        if (!canListen(username, record)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权为该录音生成预建单");
        }
        String source = CallBridgeDraftPolicy.sourceForRecord(recordId);
        Map<String, Object> existing = mapper.findDraftBySource(source);
        if (existing != null) {
            return draftView(existing, null);
        }
        String callType = CallBridgePhones.callType(CallBridgeViews.text(record.get("callType")));
        String phone = CallBridgeViews.text(record.get("phone"));
        CustomerSnap customer = lookup(phone);
        Map<String, Object> row = baseDraft(source, CallBridgeViews.text(record.get("deviceId")), username, phone, callType,
            customer, CallBridgeDraftPolicy.PENDING, null, Long.valueOf(recordId), 0);
        mapper.insertDraft(row);
        return draftView(row, null);
    }

    public StoredAudio openAudio(String username, long recordId) {
        Map<String, Object> record = mapper.findRecord(recordId);
        if (record == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "录音不存在");
        }
        if (!canListen(username, record)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权收听该录音");
        }
        Path file = storedFile(record);
        if (file == null || !Files.isRegularFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "录音文件不存在");
        }
        return new StoredAudio(file, mime(file.getFileName().toString()));
    }

    public Map<String, Object> board(String username) {
        Map<String, Object> binding = mapper.findActiveByAccount(username);
        String deviceId = binding == null ? "" : CallBridgeViews.text(binding.get("deviceId"));
        List<Map<String, Object>> drafts = mapper.listDrafts(username, deviceId, binding == null ? null : binding.get("boundAt"));
        List<Map<String, Object>> draftViews = new ArrayList<Map<String, Object>>();
        Map<Long, Long> draftByRecord = new LinkedHashMap<Long, Long>();
        for (Map<String, Object> draft : drafts) {
            draftViews.add(draftView(draft, CallBridgeViews.text(draft.get("ticketNo"))));
            Long recordId = CallBridgeViews.longValue(draft.get("callRecordId"));
            Long draftId = CallBridgeViews.longValue(draft.get("id"));
            if (recordId != null && draftId != null) {
                draftByRecord.put(recordId, draftId);
            }
        }
        List<Map<String, Object>> recordings = new ArrayList<Map<String, Object>>();
        if (!deviceId.isEmpty()) {
            for (Map<String, Object> record : mapper.recentByDevice(deviceId)) {
                Long id = CallBridgeViews.longValue(record.get("id"));
                if (isFromBinding(record, binding) || draftByRecord.containsKey(id)) {
                    recordings.add(recordView(record, draftByRecord.get(id)));
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("drafts", draftViews);
        out.put("recordings", recordings);
        return out;
    }

    private DraftWrite upsertInboundDraft(String deviceId, String phone, String callType, int duration, Long recordId,
                                          String sessionSource, String username, LocalDateTime callStartedAt) {
        String account = username == null || username.isEmpty() ? boundAccount(deviceId) : username;
        CustomerSnap customer = lookup(phone);
        Map<String, Object> open = phone.isEmpty() ? null : mapper.findOpenProblemByPhone(phone);
        String disposition = open == null ? CallBridgeDraftPolicy.PENDING : CallBridgeDraftPolicy.ATTACH;
        String source = recordId == null ? sessionSource : CallBridgeDraftPolicy.sourceForRecord(recordId.longValue());
        Map<String, Object> draft = source == null ? null : mapper.findDraftBySource(source);
        if (draft == null && recordId != null && !phone.isEmpty()) {
            if (callStartedAt == null) {
                draft = mapper.findOpenSessionDraft(deviceId, phone);
            } else {
                long started = CallBridgeViews.epochMillis(callStartedAt);
                List<Map<String, Object>> candidates = mapper.matchOpenSessionDraft(deviceId, phone, started - 10_000L, started + 10_000L);
                if (candidates.size() == 1) {
                    draft = candidates.get(0);
                }
            }
        }
        String problemId = open == null ? null : CallBridgeViews.text(open.get("id"));
        boolean writeActivity = open != null;
        if (draft != null) {
            boolean written = CallBridgeViews.flag(draft.get("activityWritten"));
            String status = CallBridgeViews.text(draft.get("status"));
            String keptProblem = blankToNull(CallBridgeViews.text(draft.get("problemId")));
            if ("attached".equals(status) && keptProblem != null) {
                problemId = keptProblem;
                writeActivity = false;
            } else if (written) {
                writeActivity = false;
                if (keptProblem != null) {
                    problemId = keptProblem;
                    disposition = CallBridgeDraftPolicy.ATTACH;
                }
            }
            if (writeActivity && problemId != null) {
                problems.insertActivity(problemId, actor(account), "call_recording",
                    activityNote(callType, phone, duration, recordId));
            }
            Map<String, Object> update = baseDraft(source, deviceId, accountOr(draft, account), phone, callType, customer,
                problemId == null ? CallBridgeDraftPolicy.PENDING : CallBridgeDraftPolicy.ATTACH,
                problemId, recordId == null ? CallBridgeViews.longValue(draft.get("callRecordId")) : recordId,
                writeActivity || written ? 1 : 0);
            update.put("id", draft.get("id"));
            mapper.updateDraft(update);
            DraftWrite writtenDraft = new DraftWrite();
            writtenDraft.id = CallBridgeViews.longValue(draft.get("id"));
            writtenDraft.status = CallBridgeViews.text(update.get("status"));
            return writtenDraft;
        }
        if (writeActivity && problemId != null) {
            problems.insertActivity(problemId, actor(account), "call_recording",
                activityNote(callType, phone, duration, recordId));
        }
        Map<String, Object> row = baseDraft(source, deviceId, account, phone, callType, customer, disposition, problemId,
            recordId, writeActivity ? 1 : 0);
        mapper.insertDraft(row);
        DraftWrite created = new DraftWrite();
        created.id = CallBridgeViews.longValue(row.get("id"));
        created.status = disposition;
        return created;
    }

    private void publishRecord(String deviceId, long recordId, String phone, String callType, int duration, String fileName) {
        Map<String, Object> record = recordView(recordId, deviceId, phone, callType, duration, fileName, null);
        try {
            events.newRecord(boundAccount(deviceId), record);
        } catch (RuntimeException ex) {
            log.warn("callbridge record event failed: {}", ex.getClass().getSimpleName());
        }
    }

    private Map<String, Object> baseDraft(String source, String deviceId, String account, String phone, String callType,
                                          CustomerSnap customer, String status, String problemId, Long recordId,
                                          int activityWritten) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("sourceEventId", source);
        row.put("deviceId", deviceId);
        row.put("accountUsername", blankToNull(account));
        row.put("phone", phone);
        row.put("callType", callType);
        row.put("title", title(callType));
        row.put("description", description(callType));
        row.put("status", CallBridgeDraftPolicy.ATTACH.equals(status) ? "attached" : "pending");
        row.put("problemId", problemId);
        row.put("callRecordId", recordId);
        row.put("activityWritten", Integer.valueOf(activityWritten));
        row.put("customerName", customer.name);
        row.put("chargerSn", customer.chargerSn);
        return row;
    }

    private Map<String, Object> draftView(Map<String, Object> draft, String ticketNo) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", CallBridgeViews.longValue(draft.get("id")));
        view.put("sourceEventId", CallBridgeViews.text(draft.get("sourceEventId")));
        view.put("deviceId", CallBridgeViews.text(draft.get("deviceId")));
        view.put("phone", CallBridgeViews.text(draft.get("phone")));
        view.put("callType", CallBridgeViews.text(draft.get("callType")));
        view.put("title", CallBridgeViews.text(draft.get("title")));
        view.put("description", CallBridgeViews.text(draft.get("description")));
        view.put("status", CallBridgeViews.text(draft.get("status")));
        view.put("problemId", blankToNull(CallBridgeViews.text(draft.get("problemId"))));
        view.put("ticketNo", blankToNull(ticketNo == null ? CallBridgeViews.text(draft.get("ticketNo")) : ticketNo));
        view.put("callRecordId", CallBridgeViews.longValue(draft.get("callRecordId")));
        view.put("customerName", CallBridgeViews.text(draft.get("customerName")));
        view.put("chargerSn", blankToNull(CallBridgeViews.text(draft.get("chargerSn"))));
        view.put("durationSec", CallBridgeViews.integer(draft.get("durationSec")));
        view.put("fileName", CallBridgeViews.text(draft.get("fileName")));
        view.put("createdAt", CallBridgeViews.time(draft.get("createdAt")));
        view.put("officialTicketCreated", Boolean.FALSE);
        return view;
    }

    private Map<String, Object> recordView(Map<String, Object> record, Long draftId) {
        return recordView(CallBridgeViews.longValue(record.get("id")).longValue(),
            CallBridgeViews.text(record.get("deviceId")), CallBridgeViews.text(record.get("phone")),
            CallBridgeViews.text(record.get("callType")),
            CallBridgeViews.integer(record.get("durationSec")) == null ? 0 : CallBridgeViews.integer(record.get("durationSec")).intValue(),
            CallBridgeViews.text(record.get("fileName")), draftId);
    }

    private Map<String, Object> recordView(long id, String deviceId, String phone, String callType, int duration,
                                           String fileName, Long draftId) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", Long.valueOf(id));
        view.put("deviceId", deviceId);
        view.put("phone", phone);
        view.put("callType", callType);
        view.put("call_type", callType);
        view.put("durationSec", Integer.valueOf(duration));
        view.put("duration_sec", Integer.valueOf(duration));
        view.put("fileName", fileName);
        view.put("file_name", fileName);
        view.put("draftId", draftId);
        return view;
    }

    private boolean canListen(String username, Map<String, Object> record) {
        String deviceId = CallBridgeViews.text(record.get("deviceId"));
        Map<String, Object> binding = mapper.findActiveByAccount(username);
        if (binding != null && deviceId.equals(CallBridgeViews.text(binding.get("deviceId")))
            && isFromBinding(record, binding)) {
            return true;
        }
        Long recordId = CallBridgeViews.longValue(record.get("id"));
        return recordId != null && mapper.findDraftOwner(recordId.longValue(), username) != null;
    }

    private static boolean isFromBinding(Map<String, Object> record, Map<String, Object> binding) {
        Object created = record.get("createdAt");
        Object bound = binding.get("boundAt");
        return created != null && bound != null
            && CallBridgeViews.epochMillis(created) >= CallBridgeViews.epochMillis(bound);
    }

    private String boundAccount(String deviceId) {
        Map<String, Object> binding = mapper.findActiveByDevice(deviceId);
        return binding == null ? null : blankToNull(CallBridgeViews.text(binding.get("accountUsername")));
    }

    private String accountOr(Map<String, Object> draft, String fallback) {
        String existing = blankToNull(CallBridgeViews.text(draft.get("accountUsername")));
        return existing == null ? fallback : existing;
    }

    private void lock(String deviceId) {
        mapper.ensureDevice(deviceId);
        mapper.lockDevice(deviceId);
    }

    private Path resolveTarget(long recordId, String safeName) {
        try {
            Path root = Paths.get(properties.getRecordingsDir()).toAbsolutePath().normalize();
            Files.createDirectories(root);
            Path target = root.resolve(recordId + "_" + safeName).normalize();
            if (!target.startsWith(root)) {
                throw new IllegalStateException("recording path escaped");
            }
            return target;
        } catch (IOException ex) {
            throw new IllegalStateException("recording write failed", ex);
        }
    }

    private Path writeFile(long recordId, String safeName, final byte[] bytes) {
        return writeTargetFile(recordId, safeName, new PathWriter() {
            @Override
            public void writeTo(Path target) throws IOException {
                Files.write(target, bytes);
            }
        });
    }

    private Path moveOrCopyFile(long recordId, String safeName, final Path sourceFile) {
        if (sourceFile == null || !Files.isRegularFile(sourceFile)) {
            throw new IllegalStateException("recording source missing");
        }
        return writeTargetFile(recordId, safeName, new PathWriter() {
            @Override
            public void writeTo(Path target) throws IOException {
                try {
                    Files.move(sourceFile, target, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException moveEx) {
                    Files.copy(sourceFile, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        });
    }

    private Path writeTargetFile(long recordId, String safeName, PathWriter writer) {
        Path target = resolveTarget(recordId, safeName);
        boolean createdNew = !Files.exists(target);
        if (createdNew) {
            deleteOnRollback(target);
        }
        try {
            writer.writeTo(target);
            return target;
        } catch (IOException ex) {
            if (createdNew) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException ignored) {
                }
            }
            throw new IllegalStateException("recording write failed", ex);
        }
    }

    private void deleteOnRollback(final Path target) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        Files.deleteIfExists(target);
                    } catch (IOException ex) {
                        log.warn("failed to cleanup rolled-back recording file: {}", target.getFileName());
                    }
                }
            }
        });
    }

    private Path storedFile(Map<String, Object> record) {
        try {
            Path root = Paths.get(properties.getRecordingsDir()).toAbsolutePath().normalize();
            String stored = CallBridgeViews.text(record.get("filePath"));
            if (stored.isEmpty()) {
                return null;
            }
            Path file = Paths.get(stored).toAbsolutePath().normalize();
            if (!file.startsWith(root)) {
                return null;
            }
            return file;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private CustomerSnap lookup(String phone) {
        CustomerSnap snap = new CustomerSnap();
        if (phone == null || phone.isEmpty()) {
            return snap;
        }
        try {
            Map<String, Object> row = devices.searchOne(phone);
            if (row == null) {
                return snap;
            }
            String contact = CallBridgeViews.text(row.get("contactName"));
            String customer = CallBridgeViews.text(row.get("customerName"));
            snap.name = trim(contact.isEmpty() ? customer : contact, 100);
            snap.chargerSn = trim(CallBridgeViews.text(row.get("sn")), 40);
            snap.address = trim(CallBridgeViews.text(row.get("siteAddress")), 255);
            snap.found = true;
        } catch (RuntimeException ex) {
            log.warn("callbridge customer lookup failed: {}", ex.getClass().getSimpleName());
        }
        return snap;
    }

    public Map<String, Object> customerView(String phone) {
        CustomerSnap snap = lookup(phone);
        if (!snap.found) {
            return null;
        }
        Map<String, Object> customer = new LinkedHashMap<String, Object>();
        customer.put("phone", phone);
        customer.put("name", snap.name);
        customer.put("device_sn", snap.chargerSn);
        customer.put("address", snap.address);
        return customer;
    }

    public List<Map<String, Object>> recentRecords(String phone) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (phone == null || phone.isEmpty()) {
            return out;
        }
        for (Map<String, Object> row : mapper.recentByPhone(phone, 3)) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", CallBridgeViews.longValue(row.get("id")));
            item.put("phone", CallBridgeViews.text(row.get("phone")));
            item.put("call_type", CallBridgeViews.text(row.get("callType")));
            item.put("duration_sec", CallBridgeViews.integer(row.get("durationSec")));
            item.put("file_name", CallBridgeViews.text(row.get("fileName")));
            item.put("created_at", CallBridgeViews.time(row.get("createdAt")));
            out.add(item);
        }
        return out;
    }

    private static String title(String callType) {
        if ("missed".equals(callType)) {
            return "未接来电待确认";
        }
        if ("outgoing".equals(callType)) {
            return "外呼待确认";
        }
        return "来电待确认";
    }

    private static String description(String callType) {
        if ("missed".equals(callType)) {
            return "未接来电待确认。请人工确认后再建单。本记录不会自动创建正式工单。";
        }
        if ("outgoing".equals(callType)) {
            return "外呼待确认，由坐席手动生成。本记录不会自动创建正式工单。";
        }
        return "来电待确认。请人工确认后再建单。本记录不会自动创建正式工单。";
    }

    private static String activityNote(String callType, String phone, int duration, Long recordId) {
        String kind = "missed".equals(callType) ? "未接来电" : "来电";
        String recording = recordId == null ? "录音尚未上传" : ("录音编号 " + recordId);
        return "通话录音草稿：" + kind + " " + phone + "，时长 " + duration + " 秒，" + recording + "。请人工确认，尚未创建正式工单。";
    }

    private static String actor(String username) {
        if (username == null || username.trim().isEmpty()) {
            return "callbridge";
        }
        String value = username.trim();
        return value.length() > 20 ? value.substring(0, 20) : value;
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static LocalDateTime asTime(Object value) {
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime();
        }
        return LocalDateTime.now();
    }

    private static String blankToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    private static String mime(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (lower.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (lower.endsWith(".aac")) {
            return "audio/aac";
        }
        if (lower.endsWith(".wav")) {
            return "audio/wav";
        }
        if (lower.endsWith(".ogg")) {
            return "audio/ogg";
        }
        if (lower.endsWith(".amr")) {
            return "audio/amr";
        }
        return "application/octet-stream";
    }

    /**
     * 通话中心最近记录。管理员和调度看全部；其他内部角色只看本人通话。
     * 本人通话与试听相同：当前有效绑定的设备上、创建时间不早于 boundAt 的记录，以及草稿 account_username 为本人的记录。
     * 返回号码与库中一致。
     */
    public Map<String, Object> callCenter(String username, boolean allRecords) {
        List<Map<String, Object>> rows = allRecords ? mapper.recentCallLog() : mapper.recentCallLogForAccount(username);
        int incoming = 0;
        int outgoing = 0;
        int missed = 0;
        int duration = 0;
        int counted = 0;
        for (Map<String, Object> row : rows) {
            String type = String.valueOf(row.get("callType"));
            if ("outgoing".equals(type)) {
                outgoing += 1;
            } else if ("missed".equals(type)) {
                missed += 1;
            } else {
                incoming += 1;
            }
            Object seconds = row.get("durationSec");
            if (seconds instanceof Number) {
                duration += ((Number) seconds).intValue();
                counted += 1;
            }
            Object path = row.get("filePath");
            row.put("hasRecording", Boolean.valueOf(path != null && !String.valueOf(path).trim().isEmpty()));
            row.remove("filePath");
            row.put("callStartedAt", CallBridgeViews.time(row.get("callStartedAt")));
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("items", rows);
        body.put("incoming", Integer.valueOf(incoming));
        body.put("outgoing", Integer.valueOf(outgoing));
        body.put("missed", Integer.valueOf(missed));
        body.put("averageSeconds", Integer.valueOf(counted == 0 ? 0 : duration / counted));
        body.put("scope", allRecords ? "all" : "own");
        return body;
    }

    public static final class IngestResult {
        public long recordId;
        public String savedName;
        public Long draftId;
        public String draftStatus;
    }

    public static final class StoredAudio {
        public final Path file;
        public final String mime;

        public StoredAudio(Path file, String mime) {
            this.file = file;
            this.mime = mime;
        }
    }

    private static final class DraftWrite {
        private Long id;
        private String status;
    }

    private static final class CustomerSnap {
        private String name = "";
        private String chargerSn = "";
        private String address = "";
        private boolean found;
    }

    private interface TargetWriter {
        Path write(long recordId, String safeName);
    }

    private interface PathWriter {
        void writeTo(Path target) throws IOException;
    }
}
