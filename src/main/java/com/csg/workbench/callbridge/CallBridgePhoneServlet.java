package com.csg.workbench.callbridge;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.servlet.MultipartConfigElement;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;
import org.springframework.web.server.ResponseStatusException;

final class CallBridgePhoneServlet extends HttpServlet {
    static final long MAX_BYTES = 50L * 1024L * 1024L;
    private static final int MAX_FIELD_BYTES = 16 * 1024;
    private final CallBridgeSignalService signals;
    private final CallBridgeRecordingService recordings;
    private final CallBridgeCommandService commands;
    private final ObjectMapper json;
    private final CallBridgeProperties properties;

    CallBridgePhoneServlet(CallBridgeSignalService signals, CallBridgeRecordingService recordings,
                           CallBridgeCommandService commands, ObjectMapper json, CallBridgeProperties properties) {
        this.signals = signals;
        this.recordings = recordings;
        this.commands = commands;
        this.json = json;
        this.properties = properties;
    }

    static MultipartConfigElement multipartConfig() {
        return new MultipartConfigElement(System.getProperty("java.io.tmpdir"), MAX_BYTES, MAX_BYTES + 1024L * 1024L, 256 * 1024);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = CallBridgeApiKeyValve.pathOf(request.getRequestURI());
        if ("/health".equals(path)) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.TRUE);
            body.put("timestamp", CallBridgeViews.time(LocalDateTime.now()));
            write(response, 200, body);
            return;
        }
        if ("/api/devices".equals(path) || "/api/status".equals(path)) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.TRUE);
            body.put("devices", signals.phoneDevices());
            write(response, 200, body);
            return;
        }
        if ("/answer".equals(path) || "/hangup".equals(path)) {
            writeError(response, 400, "answer and hangup are handled on the phone");
            return;
        }
        if ("/dial".equals(path)) {
            if (properties.getApiKey().trim().isEmpty()) {
                writeError(response, 403, "use authenticated workbench to dial");
                return;
            }
            writeCommand(response, path, request.getParameter("deviceId"), request.getParameter("phone"));
            return;
        }
        writeError(response, 404, "not found");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = CallBridgeApiKeyValve.pathOf(request.getRequestURI());
        if (!"/api/upload".equals(path)) {
            writeError(response, 404, "not found");
            return;
        }
        Path tempFile = null;
        try {
            Part file = request.getPart("file");
            if (file == null) {
                writeError(response, 400, "missing file");
                return;
            }
            try (InputStream fileStream = file.getInputStream()) {
                tempFile = writeLimitedToTempFile(fileStream);
            }
            long fileSize = Files.size(tempFile);
            String fileName = form(request, "fileName");
            if (fileName.isEmpty()) {
                fileName = file.getSubmittedFileName() == null ? "" : file.getSubmittedFileName();
            }
            CallBridgeRecordingService.IngestResult saved = recordings.ingestFile(form(request, "deviceId"),
                form(request, "phone"), form(request, "callType"),
                CallBridgePhones.duration(form(request, "durationSec")), fileName, tempFile, fileSize,
                CallBridgeViews.longValue(form(request, "callTimestamp")));
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.TRUE);
            body.put("saved", saved.savedName);
            body.put("recordId", Long.valueOf(saved.recordId));
            write(response, 200, body);
        } catch (ResponseStatusException ex) {
            writeError(response, ex.getStatus().value(), "rejected");
        } catch (IllegalStateException ex) {
            writeError(response, 400, "upload rejected");
        } catch (Exception ex) {
            writeError(response, 500, "upload failed");
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void writeCommand(HttpServletResponse response, String path, String deviceId, String phone) throws IOException {
        String id = deviceId == null || deviceId.trim().isEmpty() ? "agent_01" : deviceId.trim();
        if (!CallBridgePhones.isDeviceId(id)) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.FALSE);
            body.put("error", "工作机编号无效");
            write(response, 200, body);
            return;
        }
        String action = path.substring(1);
        String caller = CallBridgePhones.normalize(phone);
        if ("dial".equals(action) && caller.length() < 3) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.FALSE);
            body.put("error", "缺少拨打号码");
            write(response, 200, body);
            return;
        }
        CallBridgeCommandService.SendResult result = commands.send(id, action, caller);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", Boolean.valueOf(result.ok));
        if (!result.ok) {
            body.put("error", result.error);
            write(response, 200, body);
            return;
        }
        body.put("deviceId", result.deviceId);
        if ("dial".equals(action)) {
            body.put("phone", result.phone);
            body.put("taskId", result.taskId);
        } else {
            body.put("action", result.action);
        }
        write(response, 200, body);
    }

    private static String form(HttpServletRequest request, String name) throws Exception {
        String value = request.getParameter(name);
        if (value != null) {
            return value;
        }
        Part part = request.getPart(name);
        if (part == null) {
            return "";
        }
        try (InputStream in = part.getInputStream()) {
            return readSmallField(in);
        }
    }

    static Path writeLimitedToTempFile(InputStream input) throws IOException {
        Path tempFile = Files.createTempFile("callbridge-upload-", ".tmp");
        boolean keep = false;
        try {
            byte[] buffer = new byte[8192];
            long total = 0;
            try (OutputStream out = Files.newOutputStream(tempFile)) {
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    total += read;
                    if (total > MAX_BYTES) {
                        throw new IllegalStateException("too large");
                    }
                    out.write(buffer, 0, read);
                }
            }
            keep = true;
            return tempFile;
        } finally {
            if (!keep) {
                Files.deleteIfExists(tempFile);
            }
        }
    }

    private static String readSmallField(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            total += read;
            if (total > MAX_FIELD_BYTES) {
                throw new IllegalStateException("field too large");
            }
            out.write(buffer, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void write(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getWriter(), body);
    }

    private void writeError(HttpServletResponse response, int status, String error) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", Boolean.FALSE);
        body.put("error", error);
        write(response, status, body);
    }
}
