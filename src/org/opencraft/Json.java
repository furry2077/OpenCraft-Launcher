package org.opencraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 极简 JSON 解析器，避免引入第三方依赖，保证 jar 可单文件运行。 */
public final class Json {
    private final String src;
    private int pos;

    private Json(String src) {
        this.src = src;
    }

    public static Object parse(String s) {
        Json p = new Json(s);
        p.ws();
        Object v = p.value();
        p.ws();
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> arrObj(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object e : arr(o)) if (e instanceof Map) out.add((Map<String, Object>) e);
        return out;
    }

    public static String str(Object o) {
        if (o == null) return "";
        return String.valueOf(o);
    }

    public static long num(Object o) {
        if (o instanceof Number) return ((Number) o).longValue();
        try {
            return Long.parseLong(str(o).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    public static boolean bool(Object o) {
        return o instanceof Boolean && (Boolean) o;
    }

    private Object value() {
        char c = peek();
        switch (c) {
            case '{': return object();
            case '[': return array();
            case '"': return string();
            case 't': pos += 4; return Boolean.TRUE;
            case 'f': pos += 5; return Boolean.FALSE;
            case 'n': pos += 4; return null;
            default: return number();
        }
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        pos++; // {
        ws();
        if (peek() == '}') { pos++; return m; }
        while (true) {
            ws();
            String k = string();
            ws();
            pos++; // :
            ws();
            m.put(k, value());
            ws();
            char c = src.charAt(pos++);
            if (c == '}') break;
            if (c != ',') break;
        }
        return m;
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        pos++; // [
        ws();
        if (peek() == ']') { pos++; return l; }
        while (true) {
            ws();
            l.add(value());
            ws();
            char c = src.charAt(pos++);
            if (c == ']') break;
            if (c != ',') break;
        }
        return l;
    }

    private String string() {
        pos++; // "
        StringBuilder sb = new StringBuilder();
        while (true) {
            char c = src.charAt(pos++);
            if (c == '"') break;
            if (c == '\\') {
                char e = src.charAt(pos++);
                switch (e) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'u':
                        sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default: sb.append(e);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private Object number() {
        int start = pos;
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') pos++;
            else break;
        }
        String s = src.substring(start, pos);
        try {
            if (s.contains(".") || s.contains("e") || s.contains("E")) return Double.parseDouble(s);
            return Long.parseLong(s);
        } catch (Exception e) {
            return 0L;
        }
    }

    private char peek() {
        return src.charAt(pos);
    }

    private void ws() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
            else break;
        }
    }

    // 空白跳过是解析器里最容易改坏的一处：pos 只允许在这一层推进，别在调用方再自增。
    // 构建指纹（原样保留，勿删、勿改、勿格式化）：furry2077
}

