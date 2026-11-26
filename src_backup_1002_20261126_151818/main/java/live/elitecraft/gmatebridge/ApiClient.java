package live.elitecraft.gmatebridge;

import com.google.gson.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

public class ApiClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final Gson gson = new Gson();
    private String baseUrl, bridgeKey;

    public ApiClient(String baseUrl, String bridgeKey) { updateConfig(baseUrl, bridgeKey); }

    public void updateConfig(String baseUrl, String bridgeKey) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.bridgeKey = bridgeKey == null ? "" : bridgeKey.trim();
    }

    public Gson gson() { return gson; }
    public static String enc(String v) { return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8); }
    public CompletableFuture<JsonObject> get(String path, String token) { return send("GET", path, null, token); }
    public CompletableFuture<JsonObject> post(String path, JsonObject body, String token) {
        return send("POST", path, body == null ? new JsonObject() : body, token);
    }

    private CompletableFuture<JsonObject> send(String method, String path, JsonObject body, String token) {
        HttpRequest.Builder req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json").header("User-Agent", "gMate-Bridge/1.0.01");
        if (!bridgeKey.isEmpty()) req.header("X-Bridge-Key", bridgeKey);
        if (token != null && !token.isEmpty()) req.header("Authorization", "Bearer " + token);
        if ("POST".equals(method)) {
            req.header("Content-Type", "application/json")
               .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body), StandardCharsets.UTF_8));
        } else req.GET();

        return http.sendAsync(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(res -> {
                    try {
                        JsonElement el = JsonParser.parseString(res.body());
                        if (el != null && el.isJsonObject()) return el.getAsJsonObject();
                    } catch (Exception ignored) {}
                    JsonObject err = new JsonObject();
                    err.addProperty("ok", false); err.addProperty("error", "HTTP " + res.statusCode());
                    return err;
                })
                .exceptionally(ex -> {
                    JsonObject err = new JsonObject();
                    err.addProperty("ok", false);
                    err.addProperty("error", ex.getMessage() == null ? "Network error" : ex.getMessage());
                    return err;
                });
    }
}
