package com.csg.workbench.callbridge;

import com.csg.workbench.account.AccountService;
import com.csg.workbench.auth.Permissions;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class CallBridgeWorkbenchController {
    private final CallBridgeBindingService bindings;
    private final CallBridgeSignalService signals;
    private final CallBridgeRecordingService recordings;
    private final CallBridgeCommandService commands;
    private final CallBridgeEventHub events;
    private final CallBridgeProperties properties;
    private final AccountService accounts;

    public CallBridgeWorkbenchController(CallBridgeBindingService bindings, CallBridgeSignalService signals,
                                         CallBridgeRecordingService recordings, CallBridgeCommandService commands,
                                         CallBridgeEventHub events, CallBridgeProperties properties,
                                         AccountService accounts) {
        this.bindings = bindings;
        this.signals = signals;
        this.recordings = recordings;
        this.commands = commands;
        this.events = events;
        this.properties = properties;
        this.accounts = accounts;
    }

    @GetMapping("/api/callbridge/live")
    public Map<String, Object> live(Authentication auth) {
        requireInternal(auth);
        Map<String, Object> body = signals.live(auth.getName());
        body.put("connectionAddress", properties.getAdvertisedAddress());
        body.put("apkAvailable", Files.isRegularFile(apkFile()) && Files.isReadable(apkFile()));
        String configuredKey = properties.getApiKey().trim();
        body.put("phoneCredentialsRequired", !configuredKey.isEmpty());
        body.put("phoneApiKey", configuredKey);
        return body;
    }

    @GetMapping("/api/callbridge/app.apk")
    public ResponseEntity<Resource> downloadApk(Authentication auth) throws IOException {
        requireInternal(auth);
        Path file = apkFile();
        if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "管理员尚未发布安卓安装包");
        }
        return ResponseEntity.ok()
            .header("Content-Disposition", "attachment; filename=CallBridge-Redmi.apk")
            .header("Cache-Control", "private, no-store")
            .contentType(MediaType.parseMediaType("application/vnd.android.package-archive"))
            .contentLength(Files.size(file))
            .body(new FileSystemResource(file));
    }

    private Path apkFile() {
        return Paths.get(properties.getApkPath());
    }

    @GetMapping("/api/callbridge/team")
    public Map<String, Object> team(Authentication auth) {
        requireSupervisor(auth);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("devices", signals.team());
        body.put("employees", accounts.assignable().stream()
            .filter(account -> !"provider".equals(account.get("role")) && !"oem".equals(account.get("role")))
            .map(account -> CallBridgeViews.text(account.get("username")))
            .collect(java.util.stream.Collectors.toList()));
        body.put("connectionAddress", properties.getAdvertisedAddress());
        body.put("phonePort", properties.getPort());
        return body;
    }

    @GetMapping("/api/callbridge/calls")
    public Map<String, Object> calls(Authentication auth) {
        requireInternal(auth);
        return recordings.callCenter(auth.getName(), supervisor(auth));
    }

    @GetMapping("/api/callbridge/drafts")
    public Map<String, Object> drafts(Authentication auth) {
        requireInternal(auth);
        return recordings.board(auth.getName());
    }

    @PostMapping("/api/callbridge/binding")
    public Map<String, Object> bind(Authentication auth, @Valid @RequestBody BindRequest request) {
        requireInternal(auth);
        requireAdmin(auth);
        String username = request.username == null || request.username.trim().isEmpty()
            ? auth.getName() : request.username.trim();
        Map<String, Object> account = accounts.find(username);
        if (account == null || !CallBridgeViews.flag(account.get("enabled"))
            || "provider".equals(account.get("role")) || "oem".equals(account.get("role"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效的在用员工账号");
        }
        return bindings.bind(username, request.deviceId);
    }

    @PostMapping("/api/callbridge/binding/unbind")
    public Map<String, Object> unbind(Authentication auth, @RequestBody(required = false) BindRequest request) {
        requireAdmin(auth);
        String username = request == null || request.username == null || request.username.trim().isEmpty()
            ? auth.getName() : request.username.trim();
        return bindings.unbind(username);
    }

    @PostMapping("/api/callbridge/commands")
    public Map<String, Object> command(Authentication auth, @Valid @RequestBody CommandRequest request) {
        requireInternal(auth);
        String action = request.action == null ? "" : request.action.trim();
        boolean remoteControl = "answer".equals(action) || "hangup".equals(action);
        if (!"dial".equals(action) && !remoteControl) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的电话指令");
        }
        String deviceId = request.deviceId == null ? "" : request.deviceId.trim();
        Map<String, Object> live = signals.live(auth.getName());
        String ownDevice = CallBridgeViews.text(live.get("deviceId"));
        if (deviceId.isEmpty()) {
            deviceId = ownDevice;
        } else if (!deviceId.equals(ownDevice) && (remoteControl || !supervisor(auth))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能操作自己绑定的工作机");
        }
        if (!CallBridgePhones.isDeviceId(deviceId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先绑定工作机");
        }
        if (remoteControl) {
            if (!CallBridgeViews.flag(live.get("remoteCallControl"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "工作手机未允许网页控制，请在手机上操作");
            }
            Object current = live.get("live");
            if (!(current instanceof Map)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "当前没有可操作的通话");
            }
            Map<?, ?> call = (Map<?, ?>) current;
            String expectedPhase = "answer".equals(action) ? "ringing" : "offhook";
            String currentStart = CallBridgeViews.text(call.get("startedAt"));
            if (!expectedPhase.equals(call.get("phase")) || currentStart.isEmpty() || !currentStart.equals(request.startedAt)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "通话状态已变化，请刷新后重试");
            }
        }
        String phone = CallBridgePhones.normalize(request.phone);
        if ("dial".equals(action) && phone.length() < 3) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写拨打号码");
        }
        CallBridgeCommandService.SendResult result = commands.send(deviceId, action, phone);
        if (!result.ok) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "工作机未连接");
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", Boolean.TRUE);
        body.put("deviceId", result.deviceId);
        body.put("action", result.action);
        body.put("taskId", result.taskId);
        if ("dial".equals(action)) {
            body.put("phone", result.phone);
        }
        return body;
    }

    @PostMapping("/api/callbridge/records/{id}/draft")
    public Map<String, Object> manualDraft(Authentication auth, @PathVariable("id") long id) {
        requireInternal(auth);
        return recordings.createManualDraft(auth.getName(), id);
    }

    @GetMapping(path = "/api/callbridge/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(Authentication auth) {
        requireInternal(auth);
        return events.subscribe(auth.getName(), supervisor(auth));
    }

    @GetMapping("/api/callbridge/recordings/{id}/audio")
    public void audio(Authentication auth, @PathVariable("id") long id, HttpServletRequest request,
                      HttpServletResponse response, @RequestParam(value = "download", defaultValue = "0") int download) throws IOException {
        requireInternal(auth);
        CallBridgeRecordingService.StoredAudio audio = recordings.openAudio(auth.getName(), id);
        long size = Files.size(audio.file);
        AudioByteRanges.Slice slice = AudioByteRanges.resolve(request.getHeader("Range"), size);
        response.setHeader("Accept-Ranges", "bytes");
        response.setContentType(audio.mime);
        if (download == 1) {
            response.setHeader("Content-Disposition", "attachment; filename=\"" + audio.file.getFileName().toString() + "\"");
        }
        if (slice.status == 416) {
            response.setStatus(416);
            response.setHeader("Content-Range", "bytes */" + size);
            return;
        }
        response.setStatus(slice.status);
        if (slice.status == 206) {
            response.setHeader("Content-Range", "bytes " + slice.start + "-" + slice.end + "/" + size);
        }
        response.setHeader("Content-Length", String.valueOf(slice.length()));
        try (RandomAccessFile file = new RandomAccessFile(audio.file.toFile(), "r");
             OutputStream out = response.getOutputStream()) {
            file.seek(slice.start);
            byte[] buffer = new byte[8192];
            long remaining = slice.length();
            while (remaining > 0) {
                int read = file.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    break;
                }
                out.write(buffer, 0, read);
                remaining -= read;
            }
        }
    }

    private static void requireInternal(Authentication auth) {
        String role = Permissions.primaryRoleFromAuthorities(auth);
        if ("provider".equals(role) || "oem".equals(role) || role.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色不能使用工作机");
        }
    }

    private static void requireSupervisor(Authentication auth) {
        requireInternal(auth);
        if (!supervisor(auth)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有管理员或调度可以查看团队工作机");
        }
    }

    private static boolean supervisor(Authentication auth) {
        String role = Permissions.primaryRoleFromAuthorities(auth);
        return "admin".equals(role) || "dispatcher".equals(role);
    }

    private static void requireAdmin(Authentication auth) {
        if (!"admin".equals(Permissions.primaryRoleFromAuthorities(auth))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请联系管理员分配或更换工作手机");
        }
    }

    public static class BindRequest {
        public String username;
        @NotBlank(message = "请填写工作机编号")
        public String deviceId;
    }

    public static class CommandRequest {
        @NotBlank(message = "请填写指令")
        public String action;
        public String phone;
        public String deviceId;
        public String startedAt;
    }
}
