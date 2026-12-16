package me.one_org.melody.Admin.Common;

import java.util.Map;

/** Request body / query params padhne ke chhote helpers (Django request.data.get(...) jaisa, string ya number dono chalein). */
public final class Body {

    private Body() {}

    /** Value string me (null -> null). */
    public static String str(Map<String, Object> data, String key) {
        Object v = data == null ? null : data.get(key);
        return v == null ? null : String.valueOf(v);
    }

    /** Trim ki hui string; null / khaali -> "". */
    public static String trimmed(Map<String, Object> data, String key) {
        String s = str(data, key);
        return s == null ? "" : s.trim();
    }

    /** Trim ki hui string; khaali -> null. */
    public static String trimmedOrNull(Map<String, Object> data, String key) {
        String s = trimmed(data, key);
        return s.isEmpty() ? null : s;
    }

    /** Number (int ya "12"); na ho / khaali -> null; galat -> NumberFormatException (400). */
    public static Integer intOrNull(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        return (int) Double.parseDouble(s);
    }

    /** <prefix>Min aur <prefix>Sec jod ke seconds (clipStartMin=1, clipStartSec=5 -> 65); dono na hon to null. */
    public static Integer minSec(Map<String, Object> data, String prefix) {
        Object m = data == null ? null : data.get(prefix + "Min");
        Object s = data == null ? null : data.get(prefix + "Sec");
        if (m == null && s == null) return null;
        Integer mi = intOrNull(m);
        Integer si = intOrNull(s);
        return (mi == null ? 0 : mi) * 60 + (si == null ? 0 : si);
    }

    /** Python bool(x): null / false / 0 / "" -> false. */
    public static boolean truthy(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.doubleValue() != 0;
        return !String.valueOf(v).isEmpty();
    }

    /** "true" / "1" (query params). */
    public static boolean isTrue(String v) {
        return v != null && (v.equalsIgnoreCase("true") || v.equals("1"));
    }

    /** ILIKE ke liye %q% (%, _ aur \ escape). */
    public static String like(String q) {
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /** Query param int, default ke saath. */
    public static int intParam(String v, int def) {
        if (v == null || v.isBlank()) return def;
        return Integer.parseInt(v.trim());
    }
}
