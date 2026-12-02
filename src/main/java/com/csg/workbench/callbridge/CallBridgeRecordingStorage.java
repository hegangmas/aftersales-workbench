package com.csg.workbench.callbridge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 封装通话录音落盘、路径防逃逸校验、MIME 推断与事务回滚孤儿文件清理。
 */
@Component
public class CallBridgeRecordingStorage {
    private static final Logger log = LoggerFactory.getLogger(CallBridgeRecordingStorage.class);

    private final CallBridgeProperties properties;

    public CallBridgeRecordingStorage(CallBridgeProperties properties) {
        this.properties = properties;
    }

    public Path writeBytes(long recordId, String safeName, final byte[] bytes) {
        final byte[] payload = bytes == null ? new byte[0] : bytes;
        return writeTargetFile(recordId, safeName, new PathWriter() {
            @Override
            public void writeTo(Path target) throws IOException {
                Files.write(target, payload);
            }
        });
    }

    public Path moveOrCopy(long recordId, String safeName, final Path sourceFile) {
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

    public Path storedFile(Map<String, Object> record) {
        if (record == null) {
            return null;
        }
        try {
            Path root = recordingsRoot();
            String stored = CallBridgeViews.text(record.get("filePath"));
            if (stored.isEmpty()) {
                return null;
            }
            Path file = Paths.get(stored).toAbsolutePath().normalize();
            if (!file.startsWith(root) || file.equals(root)) {
                return null;
            }
            return file;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public String mime(String fileName) {
        if (fileName == null) {
            return "application/octet-stream";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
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

    public void registerRollbackCleanup(final Path target) {
        if (target == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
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

    private Path resolveTarget(long recordId, String safeName) {
        try {
            Path root = recordingsRoot();
            Files.createDirectories(root);
            String name = safeName == null ? "" : safeName;
            Path target = root.resolve(recordId + "_" + name).normalize();
            if (!target.startsWith(root) || !root.equals(target.getParent())) {
                throw new IllegalStateException("recording path escaped");
            }
            return target;
        } catch (IOException ex) {
            throw new IllegalStateException("recording write failed", ex);
        }
    }

    private Path recordingsRoot() {
        return Paths.get(properties.getRecordingsDir()).toAbsolutePath().normalize();
    }

    private Path writeTargetFile(long recordId, String safeName, PathWriter writer) {
        Path target = resolveTarget(recordId, safeName);
        boolean createdNew = !Files.exists(target);
        if (createdNew) {
            registerRollbackCleanup(target);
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

    private interface PathWriter {
        void writeTo(Path target) throws IOException;
    }
}
