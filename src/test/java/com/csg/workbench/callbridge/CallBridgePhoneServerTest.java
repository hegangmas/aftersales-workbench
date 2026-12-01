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
import java.util.List;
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
        jdbc.update("DELETE FROM work_phone_draft WHERE device_id LIKE 'cb-it-%' OR device_id LIKE 'cb-list-%' OR phone LIKE '1390000%' OR phone LIKE '1370000%'");
        jdbc.update("DELETE FROM work_phone_call_record WHERE device_id LIKE 'cb-it-%' OR device_id LIKE 'cb-list-%' OR phone LIKE '1370000%'");
        jdbc.update("DELETE FROM work_phone_live_call WHERE device_id LIKE 'cb-it-%' OR device_id LIKE 'cb-list-%' OR phone LIKE '1370000%'");
        jdbc.update("DELETE FROM work_phone_binding WHERE device_id LIKE 'cb-it-%' OR device_id LIKE 'cb-list-%' "
            + "OR account_username IN ('cboperator', 'cbagent', 'cbdispatcher', 'cbquality', 'cbengineer', 'cbprovider')");
        jdbc.update("DELETE FROM work_phone_device WHERE device_id LIKE 'cb-it-%' OR device_id LIKE 'cb-list-%'");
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

    @Test
    void callListIsLimitedToOwnRowsAndKeepsFullNumbers() throws Exception {
        ensureRole("cbdispatcher", "dispatcher");
        ensureRole("cbquality", "quality");
        ensureRole("cbengineer", "engineer");
        ensureRole("cbprovider", "provider");

        jdbc.update("INSERT INTO work_phone_call_record (device_id, phone, call_type, duration_sec, file_name, file_path, file_size, created_at) "
            + "VALUES ('cb-list-a', '13700007777', 'incoming', 3, '13700007777-before.mp3', '', 4, DATE_SUB(NOW(6), INTERVAL 2 DAY))");

        MockHttpSession admin = login("cbadmin");
        MockHttpSession operator = login("cboperator");
        MockHttpSession agent = login("cbagent");
        MockHttpSession dispatcher = login("cbdispatcher");
        MockHttpSession quality = login("cbquality");
        MockHttpSession engineer = login("cbengineer");
        MockHttpSession provider = login("cbprovider");

        bind(admin, "cboperator", "cb-list-a").andExpect(status().isOk());
        bind(admin, "cbagent", "cb-list-b").andExpect(status().isOk());
        bind(admin, "cbquality", "cb-list-q").andExpect(status().isOk());
        bind(admin, "cbengineer", "cb-list-e").andExpect(status().isOk());

        long startedAt = 1_700_000_000_000L;
        HttpResult own = upload("cb-list-a", "13700001111", "incoming", "13700001111-own.mp3",
            "own".getBytes(StandardCharsets.UTF_8), "test-key", Long.valueOf(startedAt));
        assertEquals(200, own.status);
        Number ownId = JsonPath.read(own.body, "$.recordId");
        HttpResult other = upload("cb-list-b", "13700002222", "outgoing", "13700002222-other.mp3", "oth".getBytes(StandardCharsets.UTF_8), "test-key");
        assertEquals(200, other.status);
        Number otherId = JsonPath.read(other.body, "$.recordId");
        assertEquals(200, upload("cb-list-q", "13700003333", "missed", "13700003333-q.mp3", "qqq".getBytes(StandardCharsets.UTF_8), "test-key").status);
        assertEquals(200, upload("cb-list-e", "13700004444", "incoming", "13700004444-e.mp3", "eee".getBytes(StandardCharsets.UTF_8), "test-key").status);
        HttpResult outgoing = upload("cb-list-a", "13700006666", "outgoing", "13700006666-out.mp3", "out".getBytes(StandardCharsets.UTF_8), "test-key");
        assertEquals(200, outgoing.status);
        Number outgoingId = JsonPath.read(outgoing.body, "$.recordId");

        long histId = insertRecord("cb-list-hist", "13700008888", "incoming", "13700008888-hist.mp3");
        jdbc.update("INSERT INTO work_phone_draft (source_event_id, device_id, account_username, phone, call_type, title, description, status, call_record_id, activity_written, customer_name) "
            + "VALUES ('callbridge:list-hist', 'cb-list-hist', 'cboperator', '13700008888', 'incoming', '来电待确认', '来电待确认', 'pending', ?, 0, '')",
            Long.valueOf(histId));

        String operatorCalls = readOk(operator, "/api/callbridge/calls");
        String startPath = "$.items[?(@.phone == '13700001111')].callStartedAt";
        java.time.LocalDateTime expectedStart = java.time.LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(startedAt), java.time.ZoneId.systemDefault());
        assertEquals(java.util.Collections.singletonList(expectedStart.format(CallBridgeViews.ISO)),
            JsonPath.read(operatorCalls, startPath));
        assertEquals("own", JsonPath.read(operatorCalls, "$.scope"));
        assertEquals(2, numberAt(operatorCalls, "$.incoming"));
        assertEquals(1, numberAt(operatorCalls, "$.outgoing"));
        assertEquals(0, numberAt(operatorCalls, "$.missed"));
        List<String> operatorPhones = JsonPath.read(operatorCalls, "$.items[*].phone");
        assertTrue(operatorPhones.contains("13700001111"));
        assertTrue(operatorPhones.contains("13700006666"));
        assertTrue(operatorPhones.contains("13700008888"));
        assertFalse(operatorCalls.contains("13700002222"));
        assertFalse(operatorCalls.contains("13700003333"));
        assertFalse(operatorCalls.contains("13700004444"));
        assertFalse(operatorCalls.contains("13700007777"));

        String agentCalls = readOk(agent, "/api/callbridge/calls");
        assertEquals("own", JsonPath.read(agentCalls, "$.scope"));
        List<String> agentPhones = JsonPath.read(agentCalls, "$.items[*].phone");
        assertTrue(agentPhones.contains("13700002222"));
        assertFalse(agentCalls.contains("13700001111"));
        assertFalse(agentCalls.contains("13700006666"));
        assertFalse(agentCalls.contains("13700008888"));

        String qualityCalls = readOk(quality, "/api/callbridge/calls");
        assertEquals("own", JsonPath.read(qualityCalls, "$.scope"));
        assertTrue(JsonPath.<List<String>>read(qualityCalls, "$.items[*].phone").contains("13700003333"));
        assertFalse(qualityCalls.contains("13700001111"));
        assertFalse(qualityCalls.contains("13700002222"));

        String engineerCalls = readOk(engineer, "/api/callbridge/calls");
        assertEquals("own", JsonPath.read(engineerCalls, "$.scope"));
        assertTrue(JsonPath.<List<String>>read(engineerCalls, "$.items[*].phone").contains("13700004444"));
        assertFalse(engineerCalls.contains("13700001111"));
        assertFalse(engineerCalls.contains("13700002222"));

        String adminCalls = readOk(admin, "/api/callbridge/calls");
        assertEquals("all", JsonPath.read(adminCalls, "$.scope"));
        for (String phone : new String[] {
            "13700001111", "13700002222", "13700003333", "13700004444", "13700006666", "13700007777", "13700008888"
        }) {
            assertTrue(JsonPath.<List<String>>read(adminCalls, "$.items[*].phone").contains(phone), phone);
        }
        String dispatcherCalls = readOk(dispatcher, "/api/callbridge/calls");
        assertEquals("all", JsonPath.read(dispatcherCalls, "$.scope"));
        assertTrue(JsonPath.<List<String>>read(dispatcherCalls, "$.items[*].phone").contains("13700002222"));
        assertTrue(JsonPath.<List<String>>read(dispatcherCalls, "$.items[*].phone").contains("13700007777"));

        mvc.perform(get("/api/callbridge/calls").session(provider)).andExpect(status().isForbidden());
        mvc.perform(get("/api/callbridge/recordings/" + ownId.longValue() + "/audio").session(agent))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/callbridge/recordings/" + otherId.longValue() + "/audio").session(operator))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/callbridge/records/" + outgoingId.longValue() + "/draft").session(agent)
                .header("X-CSRF-TOKEN", csrf(agent)).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isForbidden());
        int problemsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM problem", Integer.class).intValue();
        mvc.perform(post("/api/callbridge/records/" + outgoingId.longValue() + "/draft").session(operator)
                .header("X-CSRF-TOKEN", csrf(operator)).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk());
        assertEquals(Integer.valueOf(problemsBefore), jdbc.queryForObject("SELECT COUNT(*) FROM problem", Integer.class));

        String drafts = readOk(operator, "/api/callbridge/drafts");
        assertTrue(drafts.contains("13700001111"));
        assertTrue(drafts.contains("13700006666"));
        String agentDrafts = readOk(agent, "/api/callbridge/drafts");
        assertFalse(agentDrafts.contains("13700001111"));
        assertFalse(agentDrafts.contains("13700006666"));

        jdbc.update("INSERT INTO work_phone_live_call (device_id, phone, phase, direction, started_at) "
            + "VALUES ('cb-list-a', '13700005555', 'ringing', 'incoming', NOW(6))");
        assertTrue(readOk(operator, "/api/callbridge/live").contains("13700005555"));
        assertFalse(readOk(agent, "/api/callbridge/live").contains("13700005555"));
    }

    private org.springframework.test.web.servlet.ResultActions bind(MockHttpSession session, String username, String deviceId) throws Exception {
        return mvc.perform(post("/api/callbridge/binding").session(session).header("X-CSRF-TOKEN", csrf(session))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"" + username + "\",\"deviceId\":\"" + deviceId + "\"}"));
    }

    private void ensureRole(String username, String role) {
        jdbc.update("INSERT INTO account (username, password_hash, role, enabled) "
            + "SELECT ?, password_hash, ?, 1 FROM account WHERE username = 'operator' "
            + "ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), role = VALUES(role), enabled = 1",
            username, role);
    }

    private long insertRecord(String deviceId, String phone, String callType, String fileName) {
        jdbc.update("INSERT INTO work_phone_call_record (device_id, phone, call_type, duration_sec, file_name, file_path, file_size) "
            + "VALUES (?, ?, ?, 4, ?, '', 1)", deviceId, phone, callType, fileName);
        return jdbc.queryForObject(
            "SELECT id FROM work_phone_call_record WHERE device_id = ? AND phone = ? AND file_name = ?",
            Long.class, deviceId, phone, fileName).longValue();
    }

    private static int numberAt(String json, String path) {
        return ((Number) JsonPath.read(json, path)).intValue();
    }

    private String readOk(MockHttpSession session, String path) throws Exception {
        return mvc.perform(get(path).session(session)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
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
        return upload(deviceId, phone, callType, fileName, body, apiKey, null);
    }

    private HttpResult upload(String deviceId, String phone, String callType, String fileName, byte[] body,
                              String apiKey, Long callTimestamp) throws Exception {
        String boundary = "----CallBridgeBoundary";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, boundary, "deviceId", deviceId);
        field(out, boundary, "phone", phone);
        field(out, boundary, "callType", callType);
        field(out, boundary, "durationSec", "12");
        if (callTimestamp != null) {
            field(out, boundary, "callTimestamp", callTimestamp.toString());
        }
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
