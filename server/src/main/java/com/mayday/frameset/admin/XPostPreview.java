package com.mayday.frameset.admin;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class XPostPreview {
    private static final Set<String> POST_HOSTS = Set.of("x.com", "www.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com");
    private static final Pattern POST_PATH = Pattern.compile("/(?:[a-zA-Z0-9_]{1,15}/status|i/web/status)/([0-9]{1,20})(?:/photo/[1-4])?/?");
    private static final Pattern PROMPT_LABEL = Pattern.compile(
            "(?im)^\\h*(?:[-#>]+\\h*)?(?:\\*\\*)?(?:prompt|(?:正向)?提示词(?:原文)?)(?:\\*\\*)?\\h*(?:[:：]\\h*(?:\\*\\*)?|$)");
    private static final String LANGUAGE = "[a-zA-Z]{2,8}(?:-[a-zA-Z0-9]{1,8})*";
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private final ObjectMapper json;

    XPostPreview(ObjectMapper json) {
        this.json = json;
    }

    Preview read(String link) {
        String id = postId(link);
        // Only send the numeric post ID to the fixed public metadata provider.
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create("https://api.fxtwitter.com/2/status/" + id).toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4_000);
            connection.setReadTimeout(8_000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "FrameSet/1.0");
            checkStatus(connection.getResponseCode());
            try (var body = connection.getInputStream()) {
                byte[] bytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) throw unavailable();
                JsonNode result = json.readTree(bytes);
                if (result == null) throw unavailable();
                checkStatus(result.path("code").asInt());
                return parse(result.path("status"), id);
            }
        } catch (IOException error) {
            throw unavailable();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String postId(String link) {
        URI uri = parseUri(link.strip());
        if (uri != null && uri.getHost() != null && POST_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))
                && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                && uri.getRawUserInfo() == null && uri.getPort() == -1) {
            var match = POST_PATH.matcher(uri.getRawPath());
            if (match.matches()) return match.group(1);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请粘贴 X 或 Twitter 的帖子链接。");
    }

    static Preview parse(JsonNode post, String id) {
        String author = post.path("author").path("screen_name").asText();
        if (!id.equals(post.path("id").asText()) || !author.matches("[a-zA-Z0-9_]{1,15}")) throw unavailable();
        String text = post.path("text").asText().strip();
        var label = PROMPT_LABEL.matcher(text);
        boolean promptMarked = label.find() && !text.substring(label.end()).isBlank();
        String prompt = promptMarked ? text.substring(label.end()).strip() : text;
        String title = XPostTitle.suggest(text, prompt, author);
        String language = post.path("lang").asText("");

        var images = new LinkedHashSet<String>();
        for (JsonNode photo : post.path("media").path("photos")) {
            String url = photo.path("url").asText();
            URI image = parseUri(url);
            if (image != null && "https".equals(image.getScheme()) && "pbs.twimg.com".equals(image.getHost())
                    && image.getRawUserInfo() == null && image.getPort() == -1
                    && image.getRawPath().matches("/media/[a-zA-Z0-9_-]+(?:\\.[a-zA-Z0-9]+)?")) {
                images.add(url);
                if (images.size() == 8) break;
            }
        }
        return new Preview(title, "@" + author, "https://x.com/" + author + "/status/" + id,
                prompt, language.matches(LANGUAGE) ? language : "und", promptMarked, List.copyOf(images));
    }

    private static URI parseUri(String text) {
        try {
            return URI.create(text);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    private static void checkStatus(int status) {
        if (status >= 200 && status < 300) return;
        if (status == 401 || status == 403 || status == 404 || status == 410) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "这条帖子暂时无法公开读取。");
        }
        if (status == 429) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "抓取请求过多，请稍后再试。");
        throw unavailable();
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "暂时无法读取 X 帖子，请稍后重试。");
    }

    record Preview(String title, String author, String sourceUrl, String prompt, String language,
                   boolean promptMarked, List<String> images) {}
}
