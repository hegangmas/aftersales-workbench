package com.csg.workbench.problem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class SampleDataServiceTest {
    @Test
    void statusReportsFlaggedRowsAndDoesNotDelete() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(Integer.valueOf(4), Integer.valueOf(2));
        SampleDataService service = new SampleDataService(jdbc);

        Map<String, Object> status = service.status();

        assertEquals(Boolean.TRUE, status.get("present"));
        assertEquals(Integer.valueOf(4), status.get("problemCount"));
        assertEquals(Integer.valueOf(2), status.get("customerCount"));
        verify(jdbc, org.mockito.Mockito.never()).update(anyString());
    }

    @Test
    void clearOnlyTouchesSampleFlaggedRowsAndLeavesWorkPhoneTablesAlone() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(Integer.valueOf(1), Integer.valueOf(1));
        when(jdbc.update(anyString())).thenReturn(1);
        SampleDataService service = new SampleDataService(jdbc);

        Map<String, Object> cleared = service.clear();

        assertEquals(Boolean.TRUE, cleared.get("cleared"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, atLeastOnce()).update(sql.capture());
        assertFalse(sql.getAllValues().isEmpty());
        for (String statement : sql.getAllValues()) {
            assertTrue(statement.contains("sample_flag = 1"), statement);
            assertFalse(statement.toLowerCase().contains("work_phone"), statement);
        }
    }
}
