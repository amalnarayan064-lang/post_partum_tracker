package com.bloomcare.tests;

import com.bloomcare.ApiHandler;
import com.bloomcare.AuthService;
import com.bloomcare.ClinicalEngine;
import com.bloomcare.DataStore;
import com.bloomcare.Json;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Self-contained unit & HTTP integration tests for BloomCare.
 */
public final class AppTestRunner {

    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        testJsonRoundTrip();
        testAuthService();
        testEpdsScoring();
        testRedFlagEvaluation();
        testTimelineMilestones();
        testHttpEndToEnd();
        System.out.println("ALL TESTS PASSED (" + passed + " assertions)");
        System.exit(0);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Assertion failed: " + msg);
        }
        passed++;
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + " — expected <" + expected + "> but got <" + actual + ">");
        }
        passed++;
    }

    private static void testJsonRoundTrip() {
        Map<String, Object> src = new LinkedHashMap<>();
        src.put("name", "Maya \"Lin\"\nLine2");
        src.put("score", 14);
        src.put("flag", true);
        src.put("items", Arrays.asList(1, 2, 3));
        src.put("nothing", null);

        String encoded = Json.stringify(src);
        Map<String, Object> decoded = Json.parseObject(encoded);
        assertEquals("Maya \"Lin\"\nLine2", decoded.get("name"), "JSON string escape roundtrip");
        assertEquals(14, decoded.get("score"), "JSON int roundtrip");
        assertEquals(Boolean.TRUE, decoded.get("flag"), "JSON bool roundtrip");
        assertEquals(null, decoded.get("nothing"), "JSON null roundtrip");
    }

    private static void testAuthService() {
        assertTrue(AuthService.isValidEmail("user@example.com"), "Valid email");
        assertTrue(!AuthService.isValidEmail("not-an-email"), "Invalid email rejected");
        assertTrue(AuthService.validatePasswordStrength("short1") != null, "Short password rejected");
        assertTrue(AuthService.validatePasswordStrength("onlyletters") != null, "No digit rejected");
        assertEquals(null, AuthService.validatePasswordStrength("Bloom2026!"), "Valid password accepted");

        String hash = AuthService.hashPassword("Bloom2026!");
        assertTrue(AuthService.verifyPassword("Bloom2026!", hash), "Correct password verifies");
        assertTrue(!AuthService.verifyPassword("WrongPass1", hash), "Wrong password fails");
    }

    private static void testEpdsScoring() {
        // Best possible score = 0 (direct items 0, reverse items 3)
        Map<String, Object> zero = ClinicalEngine.scoreEpds(Arrays.asList(0, 0, 3, 0, 3, 3, 3, 3, 3, 3));
        assertEquals(0, zero.get("totalScore"), "Minimum EPDS total score");
        assertEquals("LOW", zero.get("riskLevel"), "Minimum EPDS risk level");
        assertEquals(Boolean.FALSE, zero.get("item10Alert"), "No self-harm flag");

        // Worst possible score = 30 (direct items 3, reverse items 0)
        Map<String, Object> max = ClinicalEngine.scoreEpds(Arrays.asList(3, 3, 0, 3, 0, 0, 0, 0, 0, 0));
        assertEquals(30, max.get("totalScore"), "Maximum EPDS total score");
        assertEquals("HIGH", max.get("riskLevel"), "Maximum EPDS risk level");
        assertEquals(9, max.get("anxietySubscale"), "Maximum EPDS-3A anxiety subscale");
        assertEquals(Boolean.TRUE, max.get("item10Alert"), "Item 10 positive flag");

        // Low total score BUT positive Item 10 (option index 2 => score 1) must still trigger item10Alert
        Map<String, Object> lowWithItem10 = ClinicalEngine.scoreEpds(Arrays.asList(0, 0, 3, 0, 3, 3, 3, 3, 3, 2));
        assertEquals(1, lowWithItem10.get("totalScore"), "Total score with only Item 10 = 1");
        assertEquals(Boolean.TRUE, lowWithItem10.get("item10Alert"), "Item 10 safety alert triggers on 1");
    }

    private static void testRedFlagEvaluation() {
        Map<String, Object> emergencyInput = new LinkedHashMap<>();
        emergencyInput.put("bpSystolic", 164);
        emergencyInput.put("bpDiastolic", 104);
        emergencyInput.put("heavyBleeding", true);
        emergencyInput.put("longestSleepStretchHours", 2.5);
        emergencyInput.put("urinaryLeakage", true);

        List<Map<String, Object>> alerts = ClinicalEngine.evaluateRedFlags(emergencyInput);
        assertTrue(alerts.stream().anyMatch(a -> "EMERGENCY".equals(a.get("severity")) && String.valueOf(a.get("title")).contains("Severe-Range Blood Pressure")), "Severe BP alert");
        assertTrue(alerts.stream().anyMatch(a -> "EMERGENCY".equals(a.get("severity")) && String.valueOf(a.get("title")).contains("Bleeding")), "PPH bleeding alert");
        assertTrue(alerts.stream().anyMatch(a -> "SUPPORT_INSIGHT".equals(a.get("severity")) && String.valueOf(a.get("title")).contains("Sleep")), "Sleep fragmentation insight");
        assertTrue(alerts.stream().anyMatch(a -> "SUPPORT_INSIGHT".equals(a.get("severity")) && String.valueOf(a.get("title")).contains("Pelvic Floor")), "Pelvic floor insight");
    }

    private static void testTimelineMilestones() {
        String eighteenDaysAgo = LocalDate.now().minusDays(18).toString();
        Map<String, Object> tl = ClinicalEngine.computeTimeline(eighteenDaysAgo, "cesarean");
        assertEquals(18L, tl.get("daysPostpartum"), "18 days postpartum");
        assertEquals("Early Fourth Trimester (Weeks 2-3)", tl.get("phase"), "Week 3 phase");
    }

    private static void testHttpEndToEnd() throws Exception {
        Path tempDir = Files.createTempDirectory("bloomcare_test_");
        HttpServer server = null;
        ExecutorService executor = null;
        try {
            DataStore store = new DataStore(tempDir);
            Path webDir = Paths.get("web").toAbsolutePath();
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", new ApiHandler(store, webDir));
            executor = Executors.newFixedThreadPool(4);
            server.setExecutor(executor);
            server.start();
            int port = server.getAddress().getPort();
            String base = "http://127.0.0.1:" + port;

            HttpClient client = HttpClient.newHttpClient();

            // 1. Login & Signup pages serve HTML
            HttpResponse<String> loginPage = client.send(HttpRequest.newBuilder(URI.create(base + "/login")).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, loginPage.statusCode(), "GET /login status");
            assertTrue(loginPage.body().contains("BloomCare"), "Login page renders app");

            // 2. Protected route rejects unauthenticated user
            HttpResponse<String> unauth = client.send(HttpRequest.newBuilder(URI.create(base + "/api/dashboard")).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(401, unauth.statusCode(), "Unauthenticated dashboard returns 401");

            // 3. Signup new user
            String signupBody = Json.stringify(Map.of(
                    "name", "Test Mother",
                    "email", "test.mom@example.com",
                    "password", "SafePass123",
                    "deliveryDate", LocalDate.now().minusDays(10).toString(),
                    "deliveryType", "vaginal",
                    "partnerName", "Sam"
            ));
            HttpResponse<String> signupRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/auth/signup"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(signupBody))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(201, signupRes.statusCode(), "Signup returns 201");
            Map<String, Object> signupJson = Json.parseObject(signupRes.body());
            String token = Json.asString(signupJson.get("token"), "");
            assertTrue(!token.isBlank(), "Signup returns session token");

            // 4. Duplicate signup rejected
            HttpResponse<String> dupRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/auth/signup"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(signupBody))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(409, dupRes.statusCode(), "Duplicate email returns 409");

            // 5. Submit daily check-in with elevated BP
            String chkBody = Json.stringify(Map.of(
                    "moodScore", 6,
                    "fatigueScore", 7,
                    "bpSystolic", 145,
                    "bpDiastolic", 94,
                    "longestSleepStretchHours", 3.0
            ));
            HttpResponse<String> chkRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/checkins"))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + token)
                            .POST(HttpRequest.BodyPublishers.ofString(chkBody))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(201, chkRes.statusCode(), "POST /api/checkins returns 201");

            // 6. Submit EPDS
            String epdsBody = Json.stringify(Map.of(
                    "optionIndices", Arrays.asList(1, 1, 2, 1, 2, 2, 2, 2, 2, 3),
                    "notes", "Test screen"
            ));
            HttpResponse<String> epdsRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/epds"))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + token)
                            .POST(HttpRequest.BodyPublishers.ofString(epdsBody))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(201, epdsRes.statusCode(), "POST /api/epds returns 201");

            // 7. Fetch dashboard
            HttpResponse<String> dashRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/dashboard"))
                            .header("Authorization", "Bearer " + token)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, dashRes.statusCode(), "GET /api/dashboard returns 200");
            Map<String, Object> dashJson = Json.parseObject(dashRes.body());
            assertEquals(1, ((List<?>) dashJson.get("checkins")).size(), "1 check-in persisted");
            assertEquals(1, ((List<?>) dashJson.get("epdsHistory")).size(), "1 EPDS persisted");

            // 8. Logout invalidates token
            HttpResponse<String> logoutRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/auth/logout"))
                            .header("Authorization", "Bearer " + token)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, logoutRes.statusCode(), "Logout returns 200");
            HttpResponse<String> afterLogout = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/dashboard"))
                            .header("Authorization", "Bearer " + token)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(401, afterLogout.statusCode(), "Token invalid after logout");

            // 9. Path traversal cannot read sensitive data files
            HttpResponse<String> traversal = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/../data/users.json")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertTrue(!traversal.body().contains("passwordHash"), "Static handler blocks data directory access");
        } finally {
            if (server != null) server.stop(0);
            if (executor != null) executor.shutdownNow();
            try (var walk = Files.walk(tempDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            }
        }
    }
}
