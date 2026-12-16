package me.one_org.melody.Admin.Auth;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** Admin auth ki galti: HTTP status + message (+ extra fields jaise initialSetupRequired) - Django jaisa body. */
public class AdminAuthException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, Object> extra;
    private final boolean clearCookies;

    public AdminAuthException(HttpStatus status, String message) {
        this(status, message, Map.of(), false);
    }

    public AdminAuthException(HttpStatus status, String message, Map<String, Object> extra, boolean clearCookies) {
        super(message);
        this.status = status;
        this.extra = extra;
        this.clearCookies = clearCookies;
    }

    public HttpStatus status() { return status; }
    public Map<String, Object> extra() { return extra; }
    public boolean clearCookies() { return clearCookies; }
}
