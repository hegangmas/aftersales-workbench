package com.csg.workbench.callbridge;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class CallBridgePhones {
    private static final Set<String> ALLOWED_AUDIO_EXTENSIONS = Collections.unmodifiableSet(
        new HashSet<String>(Arrays.asList(
            ".mp3", ".m4a", ".amr", ".aac", ".wav", ".ogg",
            ".3gp", ".flac", ".opus", ".wma", ".m4r", ".bin"
        ))
    );

    private CallBridgePhones() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder digits = new StringBuilder();
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char current = trimmed.charAt(i);
            if (current >= '0' && current <= '9') {
                digits.append(current);
            } else if (current == '+' && digits.length() == 0) {
                digits.append(current);
            }
        }
        if (digits.length() > 30) {
            return digits.substring(0, 30);
        }
        return digits.toString();
    }

    public static String callType(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase();
        if ("outgoing".equals(value) || "missed".equals(value) || "incoming".equals(value)) {
            return value;
        }
        return "incoming";
    }

    public static int duration(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return 0;
        }
        try {
            int value = (int) Double.parseDouble(raw.trim());
            return value < 0 ? 0 : value;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public static boolean isDeviceId(String raw) {
        return raw != null && raw.matches("[A-Za-z0-9_.:-]{1,64}");
    }

    public static String safeFileName(String raw) {
        String name = raw == null ? "" : raw.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length() && out.length() < 80; i++) {
            char current = name.charAt(i);
            boolean ok = (current >= 'a' && current <= 'z') || (current >= 'A' && current <= 'Z')
                || (current >= '0' && current <= '9') || current == '.' || current == '_' || current == '-';
            out.append(ok ? current : '_');
        }
        String cleaned = out.toString();
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            return "recording.bin";
        }
        return cleaned;
    }

    public static boolean isAllowedAudioFileName(String safeName) {
        if (safeName == null) {
            return false;
        }
        String trimmed = safeName.trim();
        if (trimmed.isEmpty() || trimmed.indexOf('/') >= 0 || trimmed.indexOf('\\') >= 0) {
            return false;
        }
        int dot = trimmed.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        String ext = trimmed.substring(dot).toLowerCase(Locale.ROOT);
        return ALLOWED_AUDIO_EXTENSIONS.contains(ext);
    }
}
