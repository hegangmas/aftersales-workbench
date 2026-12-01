package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.BooleanSupplier;
import javax.websocket.ClientEndpoint;
import javax.websocket.ContainerProvider;
import javax.websocket.OnMessage;
import javax.websocket.Session;
import javax.websocket.WebSocketContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class CallBridgePhoneServerTest {
    private static final String PASSWORD = System.getenv().getOrDefault("MVC_TEST_PASSWORD", "TempPass123");
    private static final Path RECORDINGS = recordingsDir();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String user = System.getenv("MVC_TEST_DB_USER");
        String password = System.getenv("MVC_TEST_DB_PASSWORD");
        String database = System.getenv().getOrDefault("MVC_TEST_DB_URL",
            "jdbc:mysql://127.0.0.1:3306/soongo_aftersales_mvc?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true");
        if (user == null || password == null) {
            throw new IllegalStateException("MVC database settings are required");
        }
        registry.add("WORKBENCH_DB_URL", () -> database);
        registry.add("WORKBENCH_DB_USER", () -> user);
        registry.add("WORKBENCH_DB_PASSWORD", () -> password);
        registry.add("WORKBENCH_LOGIN_USER", () -> "operator");
        registry.add("WORKBENCH_LOGIN_PASSWORD_HASH", () -> "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD));
        registry.add("WORKBENCH_SECURE_COOKIE", () -> "false");
        registry.add("workbench.callbridge.enabled", () -> "true");
        registry.add("workbench.callbridge.port", () -> "0");
        registry.add("workbench.callbridge.bind-address", () -> "127.0.0.1");
        registry.add("workbench.callbridge.api-key", () -> "test-key");
        registry.add("workbench.callbridge.recordings-dir", RECORDINGS::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CallBridgePhoneServer phoneServer;

    @AfterEach
    void cleanup() {
        clean();
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM activity WHERE problem_id LIKE 'cb-it-%'");
        jdbc.update("DELETE FROM work_phone_draft WHERE device_id LIKE 'cb-it-%' OR phone LIKE '1390000%'");
        jdbc.update("DELETE FROM work_phone_call_record WHERE device_id LIKE 'cb-it-%'");
        jdbc.update("DELETE FROM work_phone_live_call WHERE device_id LIKE 'cb-it-%'");
        jdbc.update("DELETE FROM work_phone_binding WHERE device_id LIKE 'cb-it-%' OR account_username IN ('cboperator', 'cbagent')");
        jdbc.update("DELETE FROM work_phone_device WHERE device_id LIKE 'cb-it-%'");
        jdbc.update("DELETE FROM problem WHERE id LIKE 'cb-it-%'");
        jdbc.update("DELETE FROM customer_profile WHERE id LIKE 'CUST-CB-%'");
        jdbc.update("INSERT INTO account (username, password_hash, role, enabled) "
            + "SELECT 'cboperator', password_hash, 'operator', 1 FROM account WHERE username = 'operator' "
            + "ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), role = 'operator', enabled = 1");
        jdbc.update("INSERT INTO account (username, password_hash, role, enabled) "
            + "SELECT 'cbagent', password_hash, 'operator', 1 FROM account WHERE username = 'operator' "
            + "ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), role = 'operator', enabled = 1");
        jdbc.update("INSERT INTO account (username, password_hash, role, enabled) "
            + "SELECT 'cbadmin', password_hash, 'admin', 1 FROM account WHERE username = 'operator' "
            + "ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), role = 'admin', enabled = 1");
    }

    @Test
    void phonePortKeepsProtocolAndWorkbenchStaysAuthenticated() throws Exception {
        assertTrue(phoneServer.getPort() > 0);
        HttpResult health = http("GET", "/health", null, null);
        assertEquals(200, health.status);
        assertEquals(Boolean.TRUE, JsonPath.read(health.body, "$.ok"));

        HttpResult rejected = upload("cb-it-up", "13900002222", "missed", "again.mp3", "hello".getBytes(StandardCharsets.UTF_8), null);
        assertEquals(401, rejected.status);
        assertTrue(rejected.body.contains("X-API-Key"));

        mvc.perform(get("/api/callbridge/live")).andExpect(status().isUnauthorized());
        mvc.perform(get("/ws/workbench")).andExpect(status().isNotFound());
        HttpResult foreign = http("GET", "/api/callbridge/live", null, "test-key");
        assertEquals(404, foreign.status);

        MockHttpSession operator = login("cboperator");
        mvc.perform(post("/api/upload").session(operator).header("X-CSRF-TOKEN", csrf(operator))
                .contentType(MediaType.TEXT_PLAIN).content("nope"))
            .andExpect(status().isNotFound());

        jdbc.update("INSERT INTO customer_profile (id, name, contact_name, phone) VALUES ('CUST-CB-1', '桥接客户', '张三', '13900001111')");
        jdbc.update("INSERT INTO problem (id, scenario, title, category, channel, description, kind, state, owner, device, customer_id) "
            + "VALUES ('cb-it-open', 'V11-STRICT', '在途测试', '无法充电', '400', '已有在途', 'fault', 'processing', 'agent', 'SIM-CB-IT', 'CUST-CB-1')");
        int problemsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM problem", Integer.class).intValue();

        MockHttpSession admin = login("cbadmin");
        bind(admin, "cboperator", "cb-it-up").andExpect(status().isOk());

        HttpResult first = upload("cb-it-up", "13900001111", "incoming", "open.mp3", "0123456789".getBytes(StandardCharsets.UTF_8), "test-key");
        assertEquals(200, first.status);
        Number recordId = JsonPath.read(first.body, "$.recordId");
        HttpResult again = upload("cb-it-up", "13900001111", "incoming", "open.mp3", "0123456789".getBytes(StandardCharsets.UTF_8), "test-key");
        assertEquals(recordId, JsonPath.read(again.body, "$.recordId"));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
            "SELECT COUNT(*) FROM work_phone_call_record WHERE device_id = 'cb-it-up' AND phone = '13900001111'", Integer.class));
        assertEquals("callbridge:" + recordId.longValue(), jdbc.queryForObject(
            "SELECT source_event_id FROM work_phone_draft WHERE call_record_id = ?", String.class, recordId.longValue()));
        assertEquals("attached", jdbc.queryForObject(
            "SELECT status FROM work_phone_draft WHERE call_record_id = ?", String.class, recordId.longValue()));
        assertEquals("cb-it-open", jdbc.queryForObject(
            "SELECT problem_id FROM work_phone_draft WHERE call_record_id = ?", String.class, recordId.longValue()));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
            "SELECT COUNT(*) FROM activity WHERE problem_id = 'cb-it-open' AND action = 'call_recording'", Integer.class));
        upload("cb-it-up", "13900001111", "incoming", "open.mp3", "0123456789".getBytes(StandardCharsets.UTF_8), "test-key");
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
            "SELECT COUNT(*) FROM activity WHERE problem_id = 'cb-it-open' AND action = 'call_recording'", Integer.class));

        HttpResult missed = upload("cb-it-up", "13900002222", "missed", "miss.mp3", "miss".getBytes(StandardCharsets.UTF_8), "test-key");
        Number missedId = JsonPath.read(missed.body, "$.recordId");
        assertEquals("pending", jdbc.queryForObject(
            "SELECT status FROM work_phone_draft WHERE call_record_id = ?", String.class, missedId.longValue()));
        assertEquals(null, jdbc.queryForObject(
            "SELECT problem_id FROM work_phone_draft WHERE call_record_id = ?", String.class, missedId.longValue()));

        HttpResult outgoing = upload("cb-it-up", "13900003333", "outgoing", "out.mp3", "out".getBytes(StandardCharsets.UTF_8), "test-key");
        Number outgoingId = JsonPath.read(outgoing.body, "$.recordId");
        assertEquals(Integer.valueOf(0), jdbc.queryForObject(
            "SELECT COUNT(*) FROM work_phone_draft WHERE call_record_id = ?", Integer.class, outgoingId.longValue()));
        assertEquals(Integer.valueOf(problemsBefore), jdbc.queryForObject("SELECT COUNT(*) FROM problem", Integer.class));

        byte[] audio = mvc.perform(get("/api/callbridge/recordings/" + recordId.longValue() + "/audio")
                .session(operator).header("Range", "bytes=0-3"))
            .andExpect(status().isPartialContent())
            .andReturn().getResponse().getContentAsByteArray();
        assertEquals("0123", new String(audio, StandardCharsets.UTF_8));
        MockHttpSession other = login("cbagent");
        mvc.perform(get("/api/callbridge/recordings/" + recordId.longValue() + "/audio").session(other))
            .andExpect(status().isForbidden());

        mvc.perform(post("/api/callbridge/records/" + outgoingId.longValue() + "/draft").session(operator)
                .header("X-CSRF-TOKEN", csrf(operator)).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk());
        assertEquals("pending", jdbc.queryForObject(
            "SELECT status FROM work_phone_draft WHERE call_record_id = ?", String.class, outgoingId.longValue()));
        assertEquals(Integer.valueOf(problemsBefore), jdbc.queryForObject("SELECT COUNT(*) FROM problem", Integer.class));
    }

    @Test
    void bindingIsExclusiveAndRingingReachesOnlyTheBoundAgent() throws Exception {
        MockHttpSession operator = login("cboperator");
        MockHttpSession other = login("cbagent");
        MockHttpSession admin = login("cbadmin");
        bind(other, "cbagent", "cb-it-a").andExpect(status().isForbidden());
        bind(admin, "cboperator", "cb-it-a").andExpect(status().isOk());
        bind(admin, "cbagent", "cb-it-a").andExpect(status().isConflict());
        bind(admin, "cboperator", "cb-it-b").andExpect(status().isConflict());
        assertEquals("cboperator", jdbc.queryForObject(
            "SELECT account_username FROM work_phone_binding WHERE device_id = 'cb-it-a' AND active = 1", String.class));

        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        Grabber grabber = new Grabber();
        Session socket = container.connectToServer(grabber, URI.create(
            "ws://127.0.0.1:" + phoneServer.getPort() + "/ws?deviceId=cb-it-a&apiKey=test-key"));
        try {
            socket.getBasicRemote().sendText("{\"event\":\"ping\",\"batteryLevel\":77,\"isCharging\":false,\"pendingUploads\":1}");
            waitUntil(new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    String body = read(operator, "/api/callbridge/live");
                    return body.contains("\"online\":true") && body.contains("77");
                }
            });
            socket.getBasicRemote().sendText("{\"event\":\"ringing\",\"phone\":\"13900004444\"}");
            waitUntil(new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return read(operator, "/api/callbridge/live").contains("\"phase\":\"ringing\"");
                }
            });
            String outsider = read(other, "/api/callbridge/live");
            assertFalse(outsider.contains("13900004444"));
            String team = read(admin, "/api/callbridge/team");
            assertTrue(team.contains("cb-it-a"));
            assertFalse(team.contains("13900004444"));
            socket.getBasicRemote().sendText("{\"event\":\"idle\"}");
            waitUntil(new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    Integer count = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM work_phone_draft WHERE device_id = 'cb-it-a' AND phone = '13900004444' AND status = 'pending'",
                        Integer.class);
                    return count != null && count.intValue() == 1;
                }
            });
            assertEquals(Integer.valueOf(0), jdbc.queryForObject(
                "SELECT COUNT(*) FROM problem WHERE description LIKE '%13900004444%'", Integer.class));
        } finally {
            socket.close();
        }
        try {
            container.connectToServer(new Grabber(), URI.create(
                "ws://127.0.0.1:" + phoneServer.getPort() + "/ws?deviceId=cb-it-a"));
            fail("websocket without api key should be rejected");
        } catch (Exception expected) {
            assertNotNull(expected);
        }
    }

    private org.springframework.test.web.servlet.ResultActions bind(MockHttpSession session, String username, String deviceId) throws Exception {
        return mvc.perform(post("/api/callbridge/binding").session(session).header("X-CSRF-TOKEN", csrf(session))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"" + username + "\",\"deviceId\":\"" + deviceId + "\"}"));
    }

    private String read(MockHttpSession session, String path) {
        try {
            return mvc.perform(get(path).session(session)).andReturn().getResponse().getContentAsString();
        } catch (Exception ex) {
            return "";
        }
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult csrf = mvc.perform(get("/api/session/csrf")).andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) csrf.getRequest().getSession(false);
        mvc.perform(post("/api/session/login").session(session).header("X-CSRF-TOKEN", tokenOf(csrf))
                .param("username", username).param("password", PASSWORD))
            .andExpect(status().isNoContent());
        return session;
    }

    private String csrf(MockHttpSession session) throws Exception {
        return tokenOf(mvc.perform(get("/api/session/csrf").session(session)).andExpect(status().isOk()).andReturn());
    }

    private static String tokenOf(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString().replaceAll(".*\"token\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    }

    private HttpResult upload(String deviceId, String phone, String callType, String fileName, byte[] body, String apiKey) throws Exception {
        String boundary = "----CallBridgeBoundary";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, boundary, "deviceId", deviceId);
        field(out, boundary, "phone", phone);
        field(out, boundary, "callType", callType);
        field(out, boundary, "durationSec", "12");
        field(out, boundary, "fileName", fileName);
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n").getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: application/octet-stream\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return http("POST", "/api/upload", out.toByteArray(), apiKey, "multipart/form-data; boundary=" + boundary);
    }

    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private HttpResult http(String method, String path, byte[] body, String apiKey) throws Exception {
        return http(method, path, body, apiKey, "application/json");
    }

    private HttpResult http(String method, String path, byte[] body, String apiKey, String contentType) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:" + phoneServer.getPort() + path).openConnection();
        connection.setRequestMethod(method);
        if (apiKey != null) {
            connection.setRequestProperty("X-API-Key", apiKey);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", contentType);
            connection.getOutputStream().write(body);
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        HttpResult result = new HttpResult();
        result.status = status;
        result.body = readStream(stream);
        return result;
    }

    private static String readStream(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int read;
        while ((read = stream.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void waitUntil(BooleanSupplier condition) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(40L);
        }
        fail("timed out waiting for callbridge state");
    }

    private static Path recordingsDir() {
        try {
            return Files.createTempDirectory("callbridge-test-recordings");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static final class HttpResult {
        private int status;
        private String body;
    }

    @ClientEndpoint
    public static class Grabber {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<String>();

        @OnMessage
        public void onMessage(String text) {
            messages.add(text);
        }
    }
}
