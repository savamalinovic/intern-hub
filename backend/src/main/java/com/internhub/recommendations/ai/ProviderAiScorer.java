package com.internhub.recommendations.ai;

import com.internhub.recommendations.AiScorer;
import com.internhub.recommendations.RecommendationException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public final class ProviderAiScorer implements AiScorer {
    private final AiSettings settings;
    private final HttpClient client;
    public ProviderAiScorer(AiSettings settings) {
        this.settings = settings;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(settings.connectTimeoutSeconds()))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }
    @Override public boolean configured() { return settings.configured(); }
    @Override public String provider() { return settings.provider(); }
    @Override public String model() { return settings.model(); }

    @Override public List<Score> score(String cvText, List<InternshipInput> internships) {
        if (!configured()) throw new RecommendationException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED", "Preporuke trenutno nisu dostupne");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(settings.totalTimeoutSeconds());
        // Plan every request before any external call: no oversized record is silently omitted.
        var batches = AiProtocol.batches(settings, cvText, internships);
        List<Score> result = new ArrayList<>();
        for (var batch : batches) result.addAll(AiProtocol.parse(settings, request(batch.body(), deadline), batch.ids()));
        return List.copyOf(result);
    }
    private byte[] request(String body, long deadline) {
        URI target = URI.create(settings.baseUrl() + (settings.provider().equals("ollama") ? "/api/chat" : "/chat/completions"));
        for (int attempt = 0; ; attempt++) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw timeout();
            Duration timeout = Duration.ofNanos(Math.min(remaining, TimeUnit.SECONDS.toNanos(settings.timeoutSeconds())));
            var builder = HttpRequest.newBuilder(target).timeout(timeout).header("Content-Type", "application/json")
                    .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
            if (!settings.provider().equals("ollama")) builder.header("Authorization", "Bearer " + settings.apiKey());
            var future = client.sendAsync(builder.build(), ignored -> new LimitedBody(settings.maxResponseBytes()));
            HttpResponse<byte[]> response;
            try {
                // The future completes after the full body, so a stalled body cannot bypass the deadline.
                response = future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (TimeoutException exception) {
                future.cancel(true);
                if (attempt < settings.maxRetries() && pause(1, deadline)) continue;
                throw timeout();
            } catch (InterruptedException exception) {
                future.cancel(true); Thread.currentThread().interrupt();
                throw unavailable();
            } catch (ExecutionException exception) {
                future.cancel(true);
                Throwable cause = exception.getCause();
                if (cause instanceof HttpTimeoutException) {
                    if (attempt < settings.maxRetries() && pause(1, deadline)) continue;
                    throw timeout();
                }
                if (cause instanceof BodyLimitException) throw AiProtocol.invalidResponse();
                throw unavailable();
            } catch (CancellationException exception) { throw unavailable(); }
            int status = response.statusCode();
            if (status == 200) return response.body();
            if (status == 401 || status == 403)
                throw new RecommendationException(HttpStatus.SERVICE_UNAVAILABLE, "AI_AUTH_REQUIRED", "AI servis nije dostupan sa trenutnim podešavanjima");
            int wait = status == 429 ? retryAfter(response) : 1;
            if ((status == 429 || status == 502 || status == 503 || status == 504)
                    && attempt < settings.maxRetries() && wait <= settings.retryMaxWaitSeconds() && pause(wait, deadline)) continue;
            if (status == 429) throw new RecommendationException(HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED", "Dostignuto je ograničenje AI servisa. Pokušajte kasnije", wait);
            if (status == 413) throw new RecommendationException(HttpStatus.PAYLOAD_TOO_LARGE, "AI_INPUT_TOO_LARGE", "Tekst biografije ili prakse prelazi ograničenje izabranog AI servisa");
            if (status == 404) throw new RecommendationException(HttpStatus.SERVICE_UNAVAILABLE, "AI_MODEL_UNAVAILABLE", "Izabrani AI servis trenutno nije dostupan");
            if (status == 400 || (status >= 200 && status < 500)) throw AiProtocol.invalidResponse();
            throw unavailable();
        }
    }
    private boolean pause(int seconds, long deadline) {
        if (seconds > settings.retryMaxWaitSeconds()) return false;
        if (deadline - System.nanoTime() <= TimeUnit.SECONDS.toNanos(seconds)) throw timeout();
        try { if (seconds > 0) Thread.sleep(TimeUnit.SECONDS.toMillis(seconds)); return true; }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw unavailable(); }
    }
    private static int retryAfter(HttpResponse<?> response) {
        String supplied = response.headers().firstValue("Retry-After").orElse("2");
        try { return (int) Math.max(0, Math.min(3600, Long.parseLong(supplied))); }
        catch (NumberFormatException exception) {
            try {
                long seconds = Duration.between(Instant.now(), ZonedDateTime.parse(supplied, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).getSeconds();
                return (int) Math.max(0, Math.min(3600, seconds));
            } catch (RuntimeException ignored) { return 2; }
        }
    }
    private static RecommendationException unavailable() {
        return new RecommendationException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "AI servis trenutno nije dostupan");
    }
    private static RecommendationException timeout() {
        return new RecommendationException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT", "AI servis nije odgovorio na vrijeme. Pokušajte kasnije");
    }
    private static final class BodyLimitException extends IOException {}
    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int maximum;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> completion = new CompletableFuture<>();
        private Flow.Subscription subscription;
        LimitedBody(int maximum) { this.maximum = maximum; }
        @Override public CompletionStage<byte[]> getBody() { return completion; }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > maximum - bytes.size()) {
                    subscription.cancel(); completion.completeExceptionally(new BodyLimitException()); return;
                }
                byte[] part = new byte[buffer.remaining()]; buffer.get(part); bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable throwable) { completion.completeExceptionally(throwable); }
        @Override public void onComplete() { completion.complete(bytes.toByteArray()); }
    }
}
