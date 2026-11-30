package com.csg.workbench.callbridge;

public final class AudioByteRanges {
    private AudioByteRanges() {
    }

    public static final class Slice {
        public final int status;
        public final long start;
        public final long end;
        public final long total;

        public Slice(int status, long start, long end, long total) {
            this.status = status;
            this.start = start;
            this.end = end;
            this.total = total;
        }

        public long length() {
            return this.status == 206 ? (this.end - this.start + 1) : this.total;
        }
    }

    public static Slice resolve(String header, long size) {
        if (size < 0) {
            return new Slice(416, 0, 0, 0);
        }
        if (header == null || header.trim().isEmpty()) {
            return new Slice(200, 0, size == 0 ? 0 : size - 1, size);
        }
        String spec = header.trim();
        int eq = spec.indexOf('=');
        if (eq < 0 || !"bytes".equalsIgnoreCase(spec.substring(0, eq).trim())) {
            return new Slice(416, 0, 0, size);
        }
        String range = spec.substring(eq + 1).trim();
        int dash = range.indexOf('-');
        if (dash < 0 || range.indexOf(',') >= 0) {
            return new Slice(416, 0, 0, size);
        }
        if (size == 0) {
            return new Slice(416, 0, 0, 0);
        }
        try {
            String startText = range.substring(0, dash).trim();
            String endText = range.substring(dash + 1).trim();
            long start = startText.isEmpty() ? 0 : Long.parseLong(startText);
            long end = endText.isEmpty() ? size - 1 : Long.parseLong(endText);
            if (start < 0 || end < 0 || start > end || start >= size || end >= size) {
                return new Slice(416, 0, 0, size);
            }
            return new Slice(206, start, end, size);
        } catch (NumberFormatException ex) {
            return new Slice(416, 0, 0, size);
        }
    }
}
