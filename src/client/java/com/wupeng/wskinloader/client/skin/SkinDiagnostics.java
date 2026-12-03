package com.wupeng.wskinloader.client.skin;

import net.minecraft.network.chat.Component;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class SkinDiagnostics {
    public record Attempt(String source, String status) {
        public Component message() {
            return Component.translatable("wskinloader.inspect.attempt", source,
                    Component.translatable("wskinloader.inspect.status." + status));
        }
    }

    static final class Trace {
        private final List<Attempt> attempts = new ArrayList<>();

        synchronized void add(String source, String status) {
            if (attempts.size() == 6) attempts.removeFirst();
            attempts.add(new Attempt(source, status));
        }

        synchronized List<Attempt> snapshot() {
            return List.copyOf(attempts);
        }
    }

    private SkinDiagnostics() {}

    public static CompletableFuture<Attempt> testApi(String template, String playerName, boolean skin) {
        String url = CustomSkinLoader.buildUrl(template, playerName);
        if (url == null) return CompletableFuture.completedFuture(new Attempt("API", "invalid_url"));
        try {
            return SafeTextureDownloader.probe(url, skin).handle((found, error) ->
                    new Attempt("API", error != null ? failure(error) : found ? "downloaded" : "missing"));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return CompletableFuture.completedFuture(new Attempt("API", "busy"));
        }
    }

    static String failure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException) return "timeout";
            if (cause instanceof java.net.UnknownHostException) return "dns";
            if (cause instanceof java.util.concurrent.RejectedExecutionException) return "busy";
            String message = cause.getMessage();
            if (message == null) continue;
            if (message.contains("rate limited")) return "rate_limited";
            if (message.contains("Fake-IP requires HTTPS")) return "fake_ip_requires_https";
            if (message.contains("non-public addresses")) return "blocked_address";
            if (message.contains("image") || message.contains("dimensions")) return "invalid_image";
            if (message.contains("not allowed")) return "invalid_url";
        }
        return "unavailable";
    }
}
