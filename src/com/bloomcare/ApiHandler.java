package com.bloomcare;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP REST API & static SPA handler for BloomCare Postpartum Companion.
 */
public final class ApiHandler implements HttpHandler {

    private static final String SESSION_COOKIE = "bloom_session";
    private final DataStore store;
    private final Path webRoot;

    public ApiHandler(DataStore store, Path webRoot) {
        this.store = store;
        this.webRoot = webRoot.toAbsolutePath().normalize();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();

        try {
            if ("OPTIONS".equals(method)) {
                sendEmpty(exchange, 204);
                return;
            }
            if (path.startsWith("/api/")) {
                handleApi(exchange, method, path);
            } else {
                handleStatic(exchange, method, path);
            }
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, errorMap(e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(exchange, 500, errorMap("Internal server error: " + e.getMessage()));
        }
    }

    private void handleApi(HttpExchange exchange, String method, String path) throws IOException {
        if ("/api/health".equals(path) && "GET".equals(method)) {
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("status", "ok");
            res.put("service", "BloomCare Postpartum API");
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/auth/signup".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            String name = Json.asString(body.get("name"), "").trim();
            String email = Json.asString(body.get("email"), "").trim();
            String password = Json.asString(body.get("password"), "");

            if (name.length() < 2) {
                sendJson(exchange, 400, errorMap("Please enter your full name (at least 2 characters)."));
                return;
            }
            if (!AuthService.isValidEmail(email)) {
                sendJson(exchange, 400, errorMap("Please enter a valid email address."));
                return;
            }
            String pwErr = AuthService.validatePasswordStrength(password);
            if (pwErr != null) {
                sendJson(exchange, 400, errorMap(pwErr));
                return;
            }

            Map<String, Object> initialProfile = new LinkedHashMap<>();
            if (body.containsKey("deliveryDate")) initialProfile.put("deliveryDate", body.get("deliveryDate"));
            if (body.containsKey("deliveryType")) initialProfile.put("deliveryType", body.get("deliveryType"));
            if (body.containsKey("feedingMethod")) initialProfile.put("feedingMethod", body.get("feedingMethod"));
            if (body.containsKey("partnerName")) initialProfile.put("partnerName", body.get("partnerName"));
            if (body.containsKey("babyName")) initialProfile.put("babyName", body.get("babyName"));

            Map<String, Object> user = store.createUser(name, email, password, initialProfile);
            if (user == null) {
                sendJson(exchange, 409, errorMap("An account with this email already exists. Please log in."));
                return;
            }

            String token = store.createSession(Json.asString(user.get("id"), ""));
            setSessionCookie(exchange, token);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("user", user);
            res.put("token", token);
            sendJson(exchange, 201, res);
            return;
        }

        if ("/api/auth/login".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            String email = Json.asString(body.get("email"), "");
            String password = Json.asString(body.get("password"), "");

            Map<String, Object> user = store.authenticate(email, password);
            if (user == null) {
                sendJson(exchange, 401, errorMap("Invalid email or password."));
                return;
            }

            String token = store.createSession(Json.asString(user.get("id"), ""));
            setSessionCookie(exchange, token);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("user", user);
            res.put("token", token);
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/auth/logout".equals(path) && "POST".equals(method)) {
            String token = extractSessionToken(exchange);
            store.deleteSession(token);
            clearSessionCookie(exchange);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("loggedOut", true);
            sendJson(exchange, 200, res);
            return;
        }

        // Public triage preview if desired, or authenticated routes below
        Map<String, Object> user = requireAuth(exchange);
        if (user == null) {
            return;
        }
        String userId = Json.asString(user.get("id"), "");

        if ("/api/auth/me".equals(path) && "GET".equals(method)) {
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("user", user);
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/dashboard".equals(path) && "GET".equals(method)) {
            Map<String, Object> rec = store.getUserRecord(userId);
            @SuppressWarnings("unchecked")
            Map<String, Object> profile = (Map<String, Object>) rec.get("profile");
            String deliveryDate = Json.asString(profile.get("deliveryDate"), "");
            String deliveryType = Json.asString(profile.get("deliveryType"), "vaginal");
            Map<String, Object> timeline = ClinicalEngine.computeTimeline(deliveryDate, deliveryType);

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("user", user);
            res.put("profile", profile);
            res.put("timeline", timeline);
            res.put("checkins", rec.get("checkins"));
            res.put("epdsHistory", rec.get("epdsHistory"));
            res.put("tasks", rec.get("tasks"));
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/profile".equals(path) && "PUT".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            Map<String, Object> updated = store.updateProfile(userId, body);
            Map<String, Object> timeline = ClinicalEngine.computeTimeline(
                    Json.asString(updated.get("deliveryDate"), ""),
                    Json.asString(updated.get("deliveryType"), "vaginal")
            );
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("profile", updated);
            res.put("timeline", timeline);
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/checkins".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            Map<String, Object> saved = store.addCheckin(userId, body);
            sendJson(exchange, 201, saved);
            return;
        }

        if (path.startsWith("/api/checkins/") && "DELETE".equals(method)) {
            String id = path.substring("/api/checkins/".length());
            boolean ok = store.deleteCheckin(userId, id);
            if (!ok) {
                sendJson(exchange, 404, errorMap("Check-in not found."));
                return;
            }
            sendJson(exchange, 200, Map.of("deleted", true, "id", id));
            return;
        }

        if ("/api/epds".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            Object rawAnswers = body.get("optionIndices");
            if (!(rawAnswers instanceof List<?> rawList)) {
                sendJson(exchange, 400, errorMap("optionIndices must be an array of 10 numbers (0-3)."));
                return;
            }
            List<Integer> optionIndices = new ArrayList<>();
            for (Object item : rawList) {
                Integer val = Json.asInt(item);
                if (val == null) {
                    sendJson(exchange, 400, errorMap("All 10 EPDS questions must be answered."));
                    return;
                }
                optionIndices.add(val);
            }
            String notes = Json.asString(body.get("notes"), "");
            Map<String, Object> saved = store.addEpds(userId, optionIndices, notes);
            sendJson(exchange, 201, saved);
            return;
        }

        if ("/api/triage".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            List<Map<String, Object>> alerts = ClinicalEngine.evaluateRedFlags(body);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("alerts", alerts);
            res.put("hasEmergency", alerts.stream().anyMatch(a -> "EMERGENCY".equals(a.get("severity"))));
            res.put("hasProviderCall", alerts.stream().anyMatch(a -> "CALL_PROVIDER".equals(a.get("severity"))));
            sendJson(exchange, 200, res);
            return;
        }

        if ("/api/tasks".equals(path) && "POST".equals(method)) {
            Map<String, Object> body = readJsonBody(exchange);
            String title = Json.asString(body.get("title"), "").trim();
            if (title.isEmpty()) {
                sendJson(exchange, 400, errorMap("Task title cannot be empty."));
                return;
            }
            String owner = Json.asString(body.get("owner"), "Partner / Support");
            String category = Json.asString(body.get("category"), "instrumental");
            Map<String, Object> task = store.addTask(userId, title, owner, category);
            sendJson(exchange, 201, task);
            return;
        }

        if (path.startsWith("/api/tasks/") && "PATCH".equals(method)) {
            String id = path.substring("/api/tasks/".length());
            Map<String, Object> body = readJsonBody(exchange);
            Boolean done = body.containsKey("done") ? Json.asBoolean(body.get("done"), false) : null;
            Map<String, Object> updated = store.toggleTask(userId, id, done);
            if (updated == null) {
                sendJson(exchange, 404, errorMap("Task not found."));
                return;
            }
            sendJson(exchange, 200, updated);
            return;
        }

        if (path.startsWith("/api/tasks/") && "DELETE".equals(method)) {
            String id = path.substring("/api/tasks/".length());
            boolean ok = store.deleteTask(userId, id);
            if (!ok) {
                sendJson(exchange, 404, errorMap("Task not found."));
                return;
            }
            sendJson(exchange, 200, Map.of("deleted", true, "id", id));
            return;
        }

        sendJson(exchange, 404, errorMap("API endpoint not found."));
    }

    private void handleStatic(HttpExchange exchange, String method, String path) throws IOException {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            sendEmpty(exchange, 405);
            return;
        }

        String rel = path.equals("/") || path.equals("/login") || path.equals("/signup") || path.equals("/app")
                ? "index.html"
                : path.replaceFirst("^/+", "");

        Path resolved = webRoot.resolve(rel).normalize();
        if (!resolved.startsWith(webRoot) || !Files.exists(resolved) || Files.isDirectory(resolved)) {
            // SPA fallback for client routes without file extensions
            if (!rel.contains(".")) {
                resolved = webRoot.resolve("index.html");
            } else {
                sendEmpty(exchange, 404);
                return;
            }
        }

        byte[] bytes = Files.readAllBytes(resolved);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType(resolved.getFileName().toString()));
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, "HEAD".equals(method) ? -1 : bytes.length);
        if (!"HEAD".equals(method)) {
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    private Map<String, Object> requireAuth(HttpExchange exchange) throws IOException {
        String token = extractSessionToken(exchange);
        Map<String, Object> user = store.getUserByToken(token);
        if (user == null) {
            sendJson(exchange, 401, errorMap("Authentication required. Please log in."));
            return null;
        }
        return user;
    }

    private String extractSessionToken(HttpExchange exchange) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        List<String> cookies = exchange.getRequestHeaders().get("Cookie");
        if (cookies != null) {
            for (String header : cookies) {
                for (String part : header.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2 && SESSION_COOKIE.equals(kv[0].trim())) {
                        return kv[1].trim();
                    }
                }
            }
        }
        return null;
    }

    private static void setSessionCookie(HttpExchange exchange, String token) {
        exchange.getResponseHeaders().add(
                "Set-Cookie",
                SESSION_COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=604800"
        );
    }

    private static void clearSessionCookie(HttpExchange exchange) {
        exchange.getResponseHeaders().add(
                "Set-Cookie",
                SESSION_COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0"
        );
    }

    private static Map<String, Object> readJsonBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) {
                return new LinkedHashMap<>();
            }
            return Json.parseObject(raw);
        }
    }

    private static Map<String, Object> errorMap(String message) {
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("error", message);
        return err;
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = Json.stringify(payload).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendEmpty(HttpExchange exchange, int status) throws IOException {
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }

    private static String contentType(String filename) {
        if (filename.endsWith(".html")) return "text/html; charset=utf-8";
        if (filename.endsWith(".css")) return "text/css; charset=utf-8";
        if (filename.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (filename.endsWith(".svg")) return "image/svg+xml";
        if (filename.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }
}
