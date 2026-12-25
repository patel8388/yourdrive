package com.shreeji.yourdrive.core;

import java.net.URI;
import java.util.Objects;

/** Pure JVM, fail-closed capability boundary. No model may grant permissions. */
public final class Policy {
    public enum Action { ANSWER, DRAFT, OPEN_HTTPS, OPEN_APP, SET_TIMER, MCP_LIST, MCP_CALL, EXECUTE_SHELL, DEVICE_CONTROL, PAYMENT, AUTHENTICATION, DELETE }
    public enum Decision { ALLOW, APPROVE, DENY }
    public enum Mode { LOCAL, CLOUD, HYBRID }

    private Policy() {}

    public static Decision decide(Action action, boolean active, boolean inScope, Mode mode) {
        if (!active || !inScope || action == null || mode == null) return Decision.DENY;
        return switch (action) {
            case ANSWER, DRAFT -> Decision.ALLOW;
            case OPEN_HTTPS, OPEN_APP, SET_TIMER -> Decision.APPROVE;
            case MCP_LIST, MCP_CALL -> mode == Mode.LOCAL ? Decision.DENY : Decision.APPROVE;
            default -> Decision.DENY;
        };
    }

    public static boolean canSendToCloud(Mode mode, boolean consent) {
        return consent && (mode == Mode.CLOUD || mode == Mode.HYBRID);
    }

    public static boolean validHttpsUrl(String raw) {
        if (raw == null || raw.length() > 2048) return false;
        try {
            URI u = new URI(raw);
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null
                && !u.getHost().isBlank() && u.getUserInfo() == null
                && (u.getPort() == -1 || u.getPort() == 443);
        } catch (Exception e) { return false; }
    }

    public static boolean approved(String proposed, String reviewed, long expiresAt, long now, boolean active) {
        return active && proposed != null && !proposed.isBlank()
            && Objects.equals(proposed, reviewed) && expiresAt > now;
    }

    public static boolean allowedName(String name) {
        return name != null && name.matches("[a-zA-Z0-9_-]{1,48}");
    }
}
