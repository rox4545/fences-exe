import java.util.*;

/** A very small JSON reader and writer, so no external library is needed. */
public class Json {
    private final String text;
    private int at;

    private Json(String text) { this.text = text; }

    static Object parse(String text) {
        Json j = new Json(text);
        Object v = j.value(0);
        j.space();
        if (j.at != text.length()) throw j.error();
        return v;
    }

    private IllegalArgumentException error() { return new IllegalArgumentException("Invalid JSON at position " + at); }

    private void space() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }

    private boolean eat(char c) {
        space();
        if (at < text.length() && text.charAt(at) == c) { at++; return true; }
        return false;
    }

    private Object value(int depth) {
        if (depth > 8) throw error();
        if (eat('{')) {
            Map<String, Object> map = new LinkedHashMap<>();
            if (eat('}')) return map;
            do {
                space();
                String key = string();
                if (!eat(':')) throw error();
                map.put(key, value(depth + 1));
            } while (eat(','));
            if (!eat('}')) throw error();
            return map;
        }
        if (eat('[')) {
            List<Object> list = new ArrayList<>();
            if (eat(']')) return list;
            do list.add(value(depth + 1)); while (eat(','));
            if (!eat(']')) throw error();
            return list;
        }
        space();
        if (at >= text.length()) throw error();
        if (text.charAt(at) == '"') return string();
        for (String word : new String[] {"true", "false", "null"})
            if (text.startsWith(word, at)) {
                at += word.length();
                return word.equals("null") ? null : Boolean.valueOf(word);
            }
        int from = at;
        while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) at++;
        if (from == at) throw error();
        return Double.valueOf(text.substring(from, at));
    }

    private String string() {
        if (at >= text.length() || text.charAt(at) != '"') throw error();
        StringBuilder out = new StringBuilder();
        for (at++; at < text.length(); at++) {
            char c = text.charAt(at);
            if (c == '"') { at++; return out.toString(); }
            if (c == '\\' && at + 1 < text.length()) c = text.charAt(++at);
            out.append(c);
        }
        throw error();
    }

    static String write(Object v) {
        StringBuilder out = new StringBuilder();
        write(v, out);
        return out.toString();
    }

    private static void write(Object v, StringBuilder out) {
        if (v == null) out.append("null");
        else if (v instanceof String) quote((String) v, out);
        else if (v instanceof Number || v instanceof Boolean) out.append(v);
        else if (v instanceof Map) {
            out.append('{');
            String sep = "";
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                out.append(sep);
                sep = ",";
                quote(String.valueOf(e.getKey()), out);
                out.append(':');
                write(e.getValue(), out);
            }
            out.append('}');
        } else if (v instanceof Iterable) {
            out.append('[');
            String sep = "";
            for (Object x : (Iterable<?>) v) { out.append(sep); sep = ","; write(x, out); }
            out.append(']');
        } else if (v.getClass().isArray()) {
            out.append('[');
            int n = java.lang.reflect.Array.getLength(v);
            for (int i = 0; i < n; i++) { if (i > 0) out.append(','); write(java.lang.reflect.Array.get(v, i), out); }
            out.append(']');
        } else quote(v.toString(), out);
    }

    private static void quote(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        out.append('"');
    }
}
