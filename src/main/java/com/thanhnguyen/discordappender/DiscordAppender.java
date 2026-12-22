package com.thanhnguyen.discordappender;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

public class DiscordAppender extends AppenderBase<ILoggingEvent> {

    private static final int DISCORD_RED = 0xED4245; // 15548997
    private static final int MAX_FIELD_CHARS = 1000;

    private final AtomicBoolean sending = new AtomicBoolean(false);
    private HttpClient httpClient;

    private String webhookUrl;
    private String serviceName = "app";

    @Override
    public void start() {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            addWarn("Discord webhookUrl is blank; DiscordAppender will skip sending alerts.");
        }
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        super.start();
    }

    @Override
    protected void append(ILoggingEvent eventObject) {
        if (!isStarted() || eventObject == null) {
            return;
        }
        if (eventObject.getLevel().levelInt < Level.ERROR_INT) {
            return;
        }
        if (webhookUrl == null || webhookUrl.isBlank()) {
            return;
        }
        if (!sending.compareAndSet(false, true)) {
            return;
        }

        try {
            String payload = buildDiscordEmbedJson(eventObject);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                addWarn("Discord webhook returned HTTP " + response.statusCode() + ": " + response.body());
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            addError("Interrupted while sending Discord alert", ie);
        } catch (Exception e) {
            // Dùng addError của AppenderBase, KHÔNG gọi log.error()
            addError("Failed to send Discord alert", e);
        } finally {
            sending.set(false);
        }
    }

    private String buildDiscordEmbedJson(ILoggingEvent event) {
        String message = truncate(event.getFormattedMessage(), MAX_FIELD_CHARS);
        String loggerName = truncate(event.getLoggerName(), 256);
        String threadName = truncate(event.getThreadName(), 128);
        String timestamp = Instant.ofEpochMilli(event.getTimeStamp()).toString();

        String stacktrace = extractStacktrace(event.getThrowableProxy());
        StringBuilder fields = new StringBuilder();
        fields.append("{\"name\":\"Service\",\"value\":\"").append(escapeJson(serviceName)).append("\",\"inline\":true},");
        fields.append("{\"name\":\"Logger\",\"value\":\"").append(escapeJson(loggerName)).append("\",\"inline\":true},");
        fields.append("{\"name\":\"Thread\",\"value\":\"").append(escapeJson(threadName)).append("\",\"inline\":true}");

        if (!stacktrace.isBlank()) {
            fields.append(",{\"name\":\"Stacktrace\",\"value\":\"```\\n")
                    .append(escapeJson(truncate(stacktrace, MAX_FIELD_CHARS)))
                    .append("\\n```\",\"inline\":false}");
        }

        return "{"
                + "\"embeds\":[{"
                + "\"title\":\"ERROR Alert\","
                + "\"description\":\"" + escapeJson(message) + "\","
                + "\"color\":" + DISCORD_RED + ","
                + "\"timestamp\":\"" + timestamp + "\","
                + "\"fields\":[" + fields + "]"
                + "}]"
                + "}";
    }

    private String extractStacktrace(IThrowableProxy proxy) {
        if (proxy == null) {
            return "";
        }
        String raw = ThrowableProxyUtil.asString(proxy);
        String[] lines = raw.split("\\R");
        int limit = Math.min(lines.length, 12);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            sb.append(lines[i]).append('\n');
        }
        return sb.toString();
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    public void setWebhookUrl(String webhookUrl) {
        this.webhookUrl = webhookUrl;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }
}