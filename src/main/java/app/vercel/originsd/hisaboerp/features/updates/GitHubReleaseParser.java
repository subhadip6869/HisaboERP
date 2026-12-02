package app.vercel.originsd.hisaboerp.features.updates;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo.ReleaseAsset;

/**
 * Lightweight, dependency-free JSON parser for GitHub Releases API responses.
 */
public final class GitHubReleaseParser {

    private GitHubReleaseParser() {
    }

    @SuppressWarnings("unchecked")
    public static ReleaseInfo parseLatestRelease(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Empty release JSON response");
        }
        Object parsed = new JsonScanner(json).parseValue();
        if (!(parsed instanceof Map<?, ?> rootRaw)) {
            throw new IllegalArgumentException("Expected JSON object for GitHub release");
        }
        Map<String, Object> root = (Map<String, Object>) rootRaw;
        String tagName = stringVal(root, "tag_name");
        if (tagName.isBlank()) {
            throw new IllegalArgumentException("GitHub release JSON missing tag_name");
        }
        String releaseName = stringVal(root, "name");
        if (releaseName.isBlank()) {
            releaseName = tagName;
        }
        String releaseNotes = stringVal(root, "body");
        String htmlUrl = stringVal(root, "html_url");
        boolean draft = boolVal(root, "draft");
        boolean prerelease = boolVal(root, "prerelease");

        List<ReleaseAsset> assets = new ArrayList<>();
        Object rawAssets = root.get("assets");
        if (rawAssets instanceof List<?> assetList) {
            for (Object item : assetList) {
                if (item instanceof Map<?, ?> assetMapRaw) {
                    Map<String, Object> assetMap = (Map<String, Object>) assetMapRaw;
                    String name = stringVal(assetMap, "name");
                    String url = stringVal(assetMap, "browser_download_url");
                    long size = longVal(assetMap, "size");
                    if (!name.isBlank() && !url.isBlank()) {
                        assets.add(new ReleaseAsset(name, url, size));
                    }
                }
            }
        }

        return new ReleaseInfo(
                tagName,
                SemanticVersion.normalize(tagName),
                releaseName,
                releaseNotes,
                htmlUrl,
                draft,
                prerelease,
                List.copyOf(assets)
        );
    }

    private static String stringVal(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val instanceof String s ? s : "";
    }

    private static boolean boolVal(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val instanceof Boolean b && b;
    }

    private static long longVal(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val instanceof Number n ? n.longValue() : -1L;
    }

    private static final class JsonScanner {

        private final String src;
        private int pos;

        private JsonScanner(String src) {
            this.src = src;
        }

        private Object parseValue() {
            skipWhitespace();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Unexpected end of JSON");
            }
            char c = src.charAt(pos);
            return switch (c) {
                case '{' ->
                    parseObject();
                case '[' ->
                    parseArray();
                case '"' ->
                    parseString();
                case 't', 'f' ->
                    parseBoolean();
                case 'n' ->
                    parseNull();
                default ->
                    parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else if (peek('}')) {
                    pos++;
                    return map;
                } else {
                    throw new IllegalArgumentException("Expected ',' or '}' at position " + pos);
                }
            }
        }

        private List<Object> parseArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else if (peek(']')) {
                    pos++;
                    return list;
                } else {
                    throw new IllegalArgumentException("Expected ',' or ']' at position " + pos);
                }
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= src.length()) {
                        throw new IllegalArgumentException("Unterminated escape at end of JSON");
                    }
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' ->
                            sb.append(esc);
                        case 'b' ->
                            sb.append('\b');
                        case 'f' ->
                            sb.append('\f');
                        case 'n' ->
                            sb.append('\n');
                        case 'r' ->
                            sb.append('\r');
                        case 't' ->
                            sb.append('\t');
                        case 'u' -> {
                            String hex = src.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default ->
                            sb.append(esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        private Boolean parseBoolean() {
            if (src.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (src.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("Invalid boolean at position " + pos);
        }

        private Object parseNull() {
            if (src.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new IllegalArgumentException("Invalid null at position " + pos);
        }

        private Number parseNumber() {
            int start = pos;
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++;
                } else {
                    break;
                }
            }
            String num = src.substring(start, pos);
            if (num.contains(".") || num.contains("e") || num.contains("E")) {
                return Double.parseDouble(num);
            }
            return Long.parseLong(num);
        }

        private void skipWhitespace() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private boolean peek(char expected) {
            return pos < src.length() && src.charAt(pos) == expected;
        }

        private void expect(char expected) {
            if (pos >= src.length() || src.charAt(pos) != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' at position " + pos);
            }
            pos++;
        }
    }
}
