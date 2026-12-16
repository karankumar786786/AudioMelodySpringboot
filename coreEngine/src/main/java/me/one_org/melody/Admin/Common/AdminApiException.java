package me.one_org.melody.Admin.Common;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Admin API ka error: status + JSON body, bilkul Django jaisa ({"error": "..."} ya {"detail": "Not found."}),
 * taaki admin website ke error messages wahi rahein. AdminErrorAdvice isse response me badalta hai.
 */
public class AdminApiException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, Object> body;

    public AdminApiException(HttpStatus status, Map<String, Object> body) {
        super(String.valueOf(body));
        this.status = status;
        this.body = body;
    }

    public HttpStatus status() { return status; }
    public Map<String, Object> body() { return body; }

    /** 400 {"error": message} */
    public static AdminApiException badRequest(String message) {
        return new AdminApiException(HttpStatus.BAD_REQUEST, Map.of("error", message));
    }

    /** 404 {"detail": "Not found."} (DRF get_object_or_404 jaisa) */
    public static AdminApiException notFound() {
        return new AdminApiException(HttpStatus.NOT_FOUND, Map.of("detail", "Not found."));
    }

    /** 404 {"error": message} */
    public static AdminApiException notFound(String message) {
        return new AdminApiException(HttpStatus.NOT_FOUND, Map.of("error", message));
    }

    /** 403 (DRF permission message) */
    public static AdminApiException forbidden() {
        return new AdminApiException(HttpStatus.FORBIDDEN,
                Map.of("detail", "You do not have permission to perform this action."));
    }

    /** Sirf SUPER_ADMIN (Django IsSuperAdminUserPermission). */
    public static void requireSuperAdmin() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean ok = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority()));
        if (!ok) throw forbidden();
    }

    /** 409 {"error": message} */
    public static AdminApiException conflict(String message) {
        return new AdminApiException(HttpStatus.CONFLICT, Map.of("error", message));
    }

    /** 500 {"status": "error", "message": message} (Django reindex / sync views jaisa) */
    public static AdminApiException serverError(String message) {
        return new AdminApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                Map.of("status", "error", "message", message == null ? "error" : message));
    }
}
