package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.csg.workbench.device.DeviceService;
import com.csg.workbench.problem.ProblemMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CallBridgeRecordingServiceTest {
    @TempDir
    Path tempDir;

    @Mock
    private CallBridgeMapper mapper;
    @Mock
    private ProblemMapper problems;
    @Mock
    private DeviceService devices;
    @Mock
    private CallBridgeEventHub events;

    private CallBridgeProperties properties;
    private CallBridgeRecordingStorage storage;
    private CallBridgeRecordingService service;

    @BeforeEach
    void setup() {
        properties = new CallBridgeProperties();
        properties.setRecordingsDir(tempDir.resolve("recordings").toString());
        storage = new CallBridgeRecordingStorage(properties);
        service = new CallBridgeRecordingService(mapper, problems, devices, events, storage);
    }

    @Test
    void ingestFileStoresAudioAndIsIdempotentOnNaturalKey() throws Exception {
        byte[] firstAudio = "mp3-audio-payload-1".getBytes(StandardCharsets.UTF_8);
        Path source1 = Files.write(tempDir.resolve("upload-1.tmp"), firstAudio);

        when(mapper.findRecordByNatural("agent_01", "13800138000", "outgoing", "call.mp3")).thenReturn(null);
        doAnswer(new Answer<Integer>() {
            @Override
            public Integer answer(InvocationOnMock invocation) {
                @SuppressWarnings("unchecked")
                Map<String, Object> row = invocation.getArgument(0);
                row.put("id", Long.valueOf(42L));
                return Integer.valueOf(1);
            }
        }).when(mapper).insertRecord(anyMap());

        CallBridgeRecordingService.IngestResult first = service.ingestFile(
            "agent_01", "138-0013-8000", "outgoing", 12, "call.mp3", source1, firstAudio.length, null);

        assertEquals(42L, first.recordId);
        assertEquals("call.mp3", first.savedName);
        Path expectedStored = tempDir.resolve("recordings").resolve("42_call.mp3");
        assertTrue(Files.isRegularFile(expectedStored));
        assertArrayEquals(firstAudio, Files.readAllBytes(expectedStored));
        verify(mapper).insertRecord(anyMap());
        verify(mapper).updateRecordFile(anyMap());
        verify(events).newRecord(eq(null), anyMap());

        byte[] retryAudio = "mp3-audio-payload-retry".getBytes(StandardCharsets.UTF_8);
        Path source2 = Files.write(tempDir.resolve("upload-2.tmp"), retryAudio);
        when(mapper.findRecordByNatural("agent_01", "13800138000", "outgoing", "call.mp3"))
            .thenReturn(Collections.<String, Object>singletonMap("id", Long.valueOf(42L)));

        CallBridgeRecordingService.IngestResult second = service.ingestFile(
            "agent_01", "13800138000", "outgoing", 15, "call.mp3", source2, retryAudio.length, null);

        assertEquals(42L, second.recordId);
        assertEquals("call.mp3", second.savedName);
        assertArrayEquals(retryAudio, Files.readAllBytes(expectedStored));
        verify(mapper, times(1)).insertRecord(anyMap());
        verify(mapper, times(2)).updateRecordFile(anyMap());
    }

    @Test
    void ingestAndIngestFileRejectDisallowedExtensionsWithBadRequest() throws Exception {
        Path maliciousSource = Files.write(tempDir.resolve("payload.tmp"), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException fileEx = assertThrows(ResponseStatusException.class, () ->
            service.ingestFile("agent_01", "13800138000", "incoming", 5, "evil.sh", maliciousSource, 10L, null));
        assertEquals(HttpStatus.BAD_REQUEST, fileEx.getStatus());

        ResponseStatusException htmlEx = assertThrows(ResponseStatusException.class, () ->
            service.ingest("agent_01", "13800138000", "incoming", 5, "page.html", "<script/>".getBytes(StandardCharsets.UTF_8), null));
        assertEquals(HttpStatus.BAD_REQUEST, htmlEx.getStatus());

        verify(mapper, never()).insertRecord(anyMap());
        verify(mapper, never()).ensureDevice(any(String.class));
    }

    @Test
    void ingestFileDeletesNewlyCreatedTargetOnTransactionRollback() throws Exception {
        byte[] audio = "rollback-audio".getBytes(StandardCharsets.UTF_8);
        Path source = Files.write(tempDir.resolve("rollback.tmp"), audio);

        when(mapper.findRecordByNatural("agent_01", "13800138000", "outgoing", "rollback.mp3")).thenReturn(null);
        doAnswer(new Answer<Integer>() {
            @Override
            public Integer answer(InvocationOnMock invocation) {
                @SuppressWarnings("unchecked")
                Map<String, Object> row = invocation.getArgument(0);
                row.put("id", Long.valueOf(99L));
                return Integer.valueOf(1);
            }
        }).when(mapper).insertRecord(anyMap());

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.ingestFile("agent_01", "13800138000", "outgoing", 8, "rollback.mp3", source, audio.length, null);
            Path stored = tempDir.resolve("recordings").resolve("99_rollback.mp3");
            assertTrue(Files.isRegularFile(stored));

            List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
            assertEquals(1, syncs.size());
            syncs.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertFalse(Files.exists(stored));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void servletWriteLimitedToTempFileStreamsValidPayloadAndRejectsOversized() throws Exception {
        byte[] payload = "streamed-audio-bytes".getBytes(StandardCharsets.UTF_8);
        Path written = CallBridgePhoneServlet.writeLimitedToTempFile(new ByteArrayInputStream(payload));
        try {
            assertTrue(Files.isRegularFile(written));
            assertArrayEquals(payload, Files.readAllBytes(written));
        } finally {
            Files.deleteIfExists(written);
        }

        final long limitPlusOne = CallBridgePhoneServlet.MAX_BYTES + 1L;
        InputStream oversizedStream = new InputStream() {
            private long remaining = limitPlusOne;

            @Override
            public int read() {
                if (remaining <= 0) {
                    return -1;
                }
                remaining--;
                return 0x41;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (remaining <= 0) {
                    return -1;
                }
                int chunk = (int) Math.min(len, remaining);
                for (int i = 0; i < chunk; i++) {
                    b[off + i] = 0x41;
                }
                remaining -= chunk;
                return chunk;
            }
        };

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> CallBridgePhoneServlet.writeLimitedToTempFile(oversizedStream));
        assertEquals("too large", ex.getMessage());
    }

    @Test
    void storageGuardsAgainstPathEscapeAndResolvesMimeTypes() throws Exception {
        IllegalStateException escapeEx = assertThrows(IllegalStateException.class,
            () -> storage.writeBytes(7L, "sub/../../escape.mp3", "bad".getBytes(StandardCharsets.UTF_8)));
        assertEquals("recording path escaped", escapeEx.getMessage());

        Path outside = tempDir.resolve("outside.mp3");
        Files.write(outside, "outside".getBytes(StandardCharsets.UTF_8));
        assertNull(storage.storedFile(Collections.<String, Object>singletonMap("filePath", outside.toString())));
        assertNull(storage.storedFile(Collections.<String, Object>singletonMap("filePath", tempDir.resolve("recordings").toString())));

        Path inside = storage.writeBytes(8L, "sample.mp3", "inside".getBytes(StandardCharsets.UTF_8));
        assertEquals(inside, storage.storedFile(Collections.<String, Object>singletonMap("filePath", inside.toString())));

        assertEquals("audio/mpeg", storage.mime("call.MP3"));
        assertEquals("audio/mp4", storage.mime("voice.m4a"));
        assertEquals("audio/aac", storage.mime("voice.aac"));
        assertEquals("audio/wav", storage.mime("voice.wav"));
        assertEquals("audio/ogg", storage.mime("voice.ogg"));
        assertEquals("audio/amr", storage.mime("voice.amr"));
        assertEquals("application/octet-stream", storage.mime("voice.bin"));
    }
}
