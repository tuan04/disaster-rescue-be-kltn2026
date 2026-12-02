package iuh.fit.common.logging;

/** Limits untrusted identifiers to a single bounded token in text logs. */
public final class LogValue {
    private LogValue() {
    }

    public static String id(String value) {
        if (value == null) return "null";
        String bounded = value.substring(0, Math.min(value.length(), 128));
        return bounded.replaceAll("[^a-zA-Z0-9_.:-]", "_");
    }
}
