package com.csg.workbench.problem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.csg.workbench.account.AccountMapper;
import com.csg.workbench.device.DeviceService;
import com.csg.workbench.sop.SopMapper;
import com.csg.workbench.sop.SopService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ProblemV11ServiceTest {
    private static final String ID = "22222222-2222-2222-2222-222222222222";
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Mock private ProblemMapper mapper;
    @Mock private DeviceService devices;
    @Mock private AccountMapper accounts;
    @Mock private SopMapper sopMapper;
    private ProblemV11Service service;

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            "dispatcher", "unused", AuthorityUtils.createAuthorityList("ROLE_DISPATCHER", "ROLE_OPERATOR")));
        service = new ProblemV11Service(mapper, devices, accounts, new ObjectMapper());
        lenient().when(mapper.insertCommandIfAbsent(anyString(), anyString(), anyString())).thenReturn(1);
    }

    @AfterEach
    void teardown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void stateMachineBlocksIllegalJumpToClosed() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> ProblemStateMachine.requireTransition(ProblemStateMachine.PENDING_ASSIGN, ProblemStateMachine.CLOSED));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
    }

    @Test
    void devicePendingBlocksDispatchUntilBound() {
        when(mapper.lockProblem(ID)).thenReturn(row(ProblemStateMachine.PROCESSING, 2, "agent"));
        Map<String, Object> full = new LinkedHashMap<String, Object>();
        full.put("devicePending", Integer.valueOf(1));
        when(mapper.findProblem(ID)).thenReturn(full);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.dispatchToLezhuang(ID, true, false, "PRJ-01",
                LocalDateTime.now(SHANGHAI).plusHours(2), "", 2, "dispatch-key-01"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("设备信息待补，未补齐前不得派单至智享乐装", error.getReason());
    }

    @Test
    void replaceTicketCannotCloseWithoutOldPartRegistration() {
        when(mapper.lockProblem(ID)).thenReturn(row(ProblemStateMachine.PENDING_ACCEPT, 5, "agent"));
        Map<String, Object> full = new LinkedHashMap<String, Object>();
        full.put("disposalType", "replace");
        full.put("oldPartRegistered", Integer.valueOf(0));
        when(mapper.findProblem(ID)).thenReturn(full);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.acceptOrReject(ID, true, "验收通过", "", 5, "accept-key-01"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("换装或换件工单旧件未登记，不得闭环", error.getReason());
    }

    @Test
    void rollbackLezhuangCallbackLogsAnomalyInsteadOfReverting() {
        when(mapper.lockProblem(ID)).thenReturn(row(ProblemStateMachine.PENDING_CALLBACK, 3, "agent"));
        Map<String, Object> order = new LinkedHashMap<String, Object>();
        order.put("state", "arrived");
        when(mapper.findFieldOrder(ID, "LZ-001")).thenReturn(order);
        service.handleLezhuangCallback(ID, "LZ-001", "accepted", "乱序回调", null, null, null, null, null, 3, "cb-key-01");
        verify(mapper).recordFieldRollbackAnomaly(eq(ID), eq("LZ-001"), anyString());
    }

    @Test
    void knowledgeReadOnlyStripsThresholdsAndApprovalRules() {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", Long.valueOf(1L));
        row.put("category", "无法充电");
        row.put("title", "无法充电 · SOP步骤");
        row.put("version", "V2.3");
        row.put("customerStepsJson", "[\"步骤1\"]");
        row.put("onsiteStepsJson", "[\"步骤4\"]");
        row.put("requiredEvidenceJson", "[\"photo\"]");
        row.put("gradeThresholdsJson", "{\"A\":\"secret threshold\"}");
        row.put("autoApprovalRulesJson", "[{\"id\":\"r1\"}]");
        when(sopMapper.listPublishedForKnowledge()).thenReturn(Collections.singletonList(row));

        SopService sopService = new SopService(sopMapper, new ObjectMapper());
        List<Map<String, Object>> list = sopService.listKnowledgeReadOnly();
        assertEquals(1, list.size());
        assertFalse(list.get(0).containsKey("gradeThresholds"));
        assertFalse(list.get(0).containsKey("autoApprovalRules"));
    }

    @Test
    void createV11DefaultsUrgencyToNoneAndLeavesSlaNullUntilAccept() {
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("customerId", "CUST-1");
        profile.put("slaMinutes", Integer.valueOf(120));
        when(devices.findBySn("SIM-AC-001")).thenReturn(profile);
        when(mapper.currentSequence(anyString())).thenReturn(1);

        service.createV11("SIM-AC-001", false, "无法启动", "插枪无响应", "400",
            "", null, LocalDateTime.now(SHANGHAI).minusMinutes(5), "create-key-01");

        verify(mapper).insertProblemV11(anyString(), anyString(), eq("无法启动"),
            eq("无法充电·桩体"), eq("400"), eq("插枪无响应"),
            eq(ProblemStateMachine.PENDING_ASSIGN), eq("early"), eq("SIM-AC-001"),
            eq("CUST-1"), eq(0), eq("none"), eq("dispatcher"),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull(),
            anyString(), org.mockito.ArgumentMatchers.isNull(), eq("new"), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void operatorCannotDispatchOrUseEvidenceExemption() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            "agent", "unused", AuthorityUtils.createAuthorityList("ROLE_OPERATOR")));

        ResponseStatusException dispErr = assertThrows(ResponseStatusException.class,
            () -> service.dispatchToLezhuang(ID, false, false, "PRJ-01",
                LocalDateTime.now(SHANGHAI).plusHours(2), "", 2, "op-disp-1"));
        assertEquals(HttpStatus.FORBIDDEN, dispErr.getStatus());

        ResponseStatusException exemptErr = assertThrows(ResponseStatusException.class,
            () -> service.quickCloseV11(ID, "完成", "platform", "日志恢复", "客户拒拍照片", 2, "op-qc-1"));
        assertEquals(HttpStatus.FORBIDDEN, exemptErr.getStatus());
    }

    @Test
    void updateFieldsV11UpdatesCategoryAndUrgencyWithAuditActivity() {
        when(mapper.lockProblem(ID)).thenReturn(row(ProblemStateMachine.PROCESSING, 4, "dispatcher"));
        Map<String, Object> full = new LinkedHashMap<String, Object>();
        full.put("category", "无法充电·桩体");
        full.put("urgency", "none");
        full.put("description", "原描述");
        when(mapper.findProblem(ID)).thenReturn(full);
        when(mapper.updateEditableFieldsV11(ID, "枪锁卡滞·枪头", "urgent", "原描述", 4)).thenReturn(1);

        service.updateFieldsV11(ID, "枪锁卡滞·枪头", "urgent", null, 4, "fields-key-01");
        verify(mapper).insertActivity(eq(ID), eq("dispatcher"), eq("edit_field"), anyString());
    }

    @Test
    void reopenIsIdempotentAndRejectsConflictingPayloadOnSameRequestId() {
        Map<String, Object> closedTicket = new LinkedHashMap<String, Object>();
        closedTicket.put("state", ProblemStateMachine.CLOSED);
        closedTicket.put("ticketNo", "GD202612020001");
        closedTicket.put("title", "无法充电");
        closedTicket.put("category", "无法充电·桩体");
        closedTicket.put("channel", "400");
        closedTicket.put("description", "插枪无响应");
        closedTicket.put("device", "SIM-AC-001");
        closedTicket.put("customerId", "CUST-1");
        closedTicket.put("devicePending", Integer.valueOf(0));
        closedTicket.put("urgency", "medium");
        closedTicket.put("snapshotJson", "{}");
        when(mapper.findProblem(ID)).thenReturn(closedTicket);
        when(mapper.currentSequence(anyString())).thenReturn(2);
        when(mapper.commandProblem("reopen-key-01")).thenReturn(null);

        Map<String, String> first = service.reopen(ID, " 客户二次进线 ", "reopen-key-01");
        String newId = first.get("id");
        String newTicketNo = first.get("ticketNo");
        String expectedDigest = ProblemService.digest("v11-reopen", ID, "客户二次进线");

        verify(mapper, times(1)).insertProblemV11(eq(newId), eq(newTicketNo), anyString(), anyString(), anyString(),
            anyString(), eq(ProblemStateMachine.PENDING_ASSIGN), eq("early"), eq("SIM-AC-001"), eq("CUST-1"),
            eq(0), eq("medium"), eq("dispatcher"), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.isNull(), eq("{}"), eq(ID), eq("second_call"), eq("GD202612020001"));
        verify(mapper).insertCommandIfAbsent("reopen-key-01", expectedDigest, newId);

        Map<String, Object> reopenedRow = new LinkedHashMap<String, Object>();
        reopenedRow.put("id", newId);
        reopenedRow.put("ticketNo", newTicketNo);
        when(mapper.commandProblem("reopen-key-01")).thenReturn(newId);
        when(mapper.commandDigest("reopen-key-01")).thenReturn(expectedDigest);
        when(mapper.findProblem(newId)).thenReturn(reopenedRow);

        Map<String, String> replayed = service.reopen(ID, "客户二次进线", "reopen-key-01");
        assertEquals(newId, replayed.get("id"));
        assertEquals(newTicketNo, replayed.get("ticketNo"));
        verify(mapper, times(1)).insertProblemV11(anyString(), anyString(), anyString(), anyString(), anyString(),
            anyString(), anyString(), anyString(), anyString(), anyString(), anyInt(), anyString(), anyString(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull(), anyString(),
            anyString(), anyString(), anyString());

        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
            () -> service.reopen(ID, "改成了不同的重开原因", "reopen-key-01"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
    }

    private static Map<String, Object> row(String state, int version, String owner) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("state", state);
        m.put("version", Integer.valueOf(version));
        m.put("owner", owner);
        return m;
    }
}
