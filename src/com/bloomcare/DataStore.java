package com.bloomcare;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe JSON file persistence for users, sessions, and per-user postpartum records.
 */
public final class DataStore {

    private final Path dataDir;
    private final Path usersFile;
    private final Path sessionsFile;
    private final Path recordsFile;

    private final Map<String, Map<String, Object>> usersByEmail = new LinkedHashMap<>();
    private final Map<String, String> sessionsByToken = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> recordsByUserId = new LinkedHashMap<>();

    public DataStore(Path dataDir) {
        this.dataDir = dataDir;
        this.usersFile = dataDir.resolve("users.json");
        this.sessionsFile = dataDir.resolve("sessions.json");
        this.recordsFile = dataDir.resolve("records.json");
        loadAll();
        ensureDemoUser();
    }

    private synchronized void loadAll() {
        try {
            Files.createDirectories(dataDir);
            if (Files.exists(usersFile)) {
                Map<String, Object> loaded = Json.parseObject(Files.readString(usersFile, StandardCharsets.UTF_8));
                for (Map.Entry<String, Object> e : loaded.entrySet()) {
                    usersByEmail.put(e.getKey(), asMap(e.getValue()));
                }
            }
            if (Files.exists(sessionsFile)) {
                Map<String, Object> loaded = Json.parseObject(Files.readString(sessionsFile, StandardCharsets.UTF_8));
                for (Map.Entry<String, Object> e : loaded.entrySet()) {
                    sessionsByToken.put(e.getKey(), String.valueOf(e.getValue()));
                }
            }
            if (Files.exists(recordsFile)) {
                Map<String, Object> loaded = Json.parseObject(Files.readString(recordsFile, StandardCharsets.UTF_8));
                for (Map.Entry<String, Object> e : loaded.entrySet()) {
                    recordsByUserId.put(e.getKey(), asMap(e.getValue()));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to initialize data store in " + dataDir, e);
        }
    }

    private synchronized void saveUsers() {
        writeAtomic(usersFile, Json.stringifyPretty(usersByEmail));
    }

    private synchronized void saveSessions() {
        writeAtomic(sessionsFile, Json.stringifyPretty(sessionsByToken));
    }

    private synchronized void saveRecords() {
        writeAtomic(recordsFile, Json.stringifyPretty(recordsByUserId));
    }

    private void writeAtomic(Path target, String content) {
        try {
            Files.createDirectories(dataDir);
            Path tmp = dataDir.resolve(target.getFileName() + ".tmp");
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.writeString(target, content, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new IllegalStateException("Unable to persist " + target, ex);
            }
        }
    }

    public synchronized Map<String, Object> createUser(
            String name,
            String email,
            String password,
            Map<String, Object> initialProfile
    ) {
        String normEmail = AuthService.normalizeEmail(email);
        if (usersByEmail.containsKey(normEmail)) {
            return null;
        }
        String userId = AuthService.generateId("usr");
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", userId);
        user.put("name", name.trim());
        user.put("email", normEmail);
        user.put("passwordHash", AuthService.hashPassword(password));
        user.put("createdAt", Instant.now().toString());
        usersByEmail.put(normEmail, user);

        Map<String, Object> record = createDefaultRecord(name.trim(), initialProfile);
        recordsByUserId.put(userId, record);

        saveUsers();
        saveRecords();
        return sanitizeUser(user);
    }

    public synchronized Map<String, Object> authenticate(String email, String password) {
        String normEmail = AuthService.normalizeEmail(email);
        Map<String, Object> user = usersByEmail.get(normEmail);
        if (user == null) {
            return null;
        }
        String storedHash = Json.asString(user.get("passwordHash"), "");
        if (!AuthService.verifyPassword(password, storedHash)) {
            return null;
        }
        return sanitizeUser(user);
    }

    public synchronized String createSession(String userId) {
        String token = AuthService.generateSessionToken();
        sessionsByToken.put(token, userId);
        saveSessions();
        return token;
    }

    public synchronized Map<String, Object> getUserByToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String userId = sessionsByToken.get(token);
        if (userId == null) {
            return null;
        }
        for (Map<String, Object> u : usersByEmail.values()) {
            if (userId.equals(u.get("id"))) {
                return sanitizeUser(u);
            }
        }
        return null;
    }

    public synchronized void deleteSession(String token) {
        if (token != null && sessionsByToken.remove(token) != null) {
            saveSessions();
        }
    }

    public synchronized Map<String, Object> getUserRecord(String userId) {
        Map<String, Object> rec = recordsByUserId.computeIfAbsent(userId, k -> createDefaultRecord("Member", null));
        return deepCopyMap(rec);
    }

    public synchronized Map<String, Object> updateProfile(String userId, Map<String, Object> updates) {
        Map<String, Object> rec = recordsByUserId.computeIfAbsent(userId, k -> createDefaultRecord("Member", null));
        Map<String, Object> profile = asMap(rec.get("profile"));
        if (updates.containsKey("deliveryDate")) profile.put("deliveryDate", Json.asString(updates.get("deliveryDate"), ""));
        if (updates.containsKey("deliveryType")) profile.put("deliveryType", Json.asString(updates.get("deliveryType"), "vaginal"));
        if (updates.containsKey("feedingMethod")) profile.put("feedingMethod", Json.asString(updates.get("feedingMethod"), "breastfeeding"));
        if (updates.containsKey("babyName")) profile.put("babyName", Json.asString(updates.get("babyName"), ""));
        if (updates.containsKey("partnerName")) profile.put("partnerName", Json.asString(updates.get("partnerName"), ""));
        if (updates.containsKey("careProvider")) profile.put("careProvider", Json.asString(updates.get("careProvider"), ""));
        if (updates.containsKey("riskFactors")) profile.put("riskFactors", updates.get("riskFactors"));
        rec.put("profile", profile);
        saveRecords();
        return deepCopyMap(profile);
    }

    public synchronized Map<String, Object> addCheckin(String userId, Map<String, Object> checkinInput) {
        Map<String, Object> rec = recordsByUserId.computeIfAbsent(userId, k -> createDefaultRecord("Member", null));
        List<Object> checkins = asList(rec.get("checkins"));

        List<Map<String, Object>> alerts = ClinicalEngine.evaluateRedFlags(checkinInput);

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", AuthService.generateId("chk"));
        entry.put("date", Json.asString(checkinInput.get("date"), LocalDate.now().toString()));
        entry.put("createdAt", Instant.now().toString());
        entry.put("moodScore", clampInt(Json.asInt(checkinInput.get("moodScore")), 1, 10, 6));
        entry.put("anxietyScore", clampInt(Json.asInt(checkinInput.get("anxietyScore")), 1, 10, 4));
        entry.put("fatigueScore", clampInt(Json.asInt(checkinInput.get("fatigueScore")), 1, 10, 5));
        entry.put("painScore", clampInt(Json.asInt(checkinInput.get("painScore")), 0, 10, 2));
        entry.put("painLocation", Json.asString(checkinInput.get("painLocation"), "none"));
        entry.put("totalSleepHours", clampDouble(Json.asDouble(checkinInput.get("totalSleepHours")), 0, 24, 5.5));
        entry.put("longestSleepStretchHours", clampDouble(Json.asDouble(checkinInput.get("longestSleepStretchHours")), 0, 24, 3.5));
        entry.put("lochiaStage", Json.asString(checkinInput.get("lochiaStage"), "serosa"));
        entry.put("bpSystolic", Json.asInt(checkinInput.get("bpSystolic")));
        entry.put("bpDiastolic", Json.asInt(checkinInput.get("bpDiastolic")));
        entry.put("temperatureF", Json.asDouble(checkinInput.get("temperatureF")));
        entry.put("feedingSessions", clampInt(Json.asInt(checkinInput.get("feedingSessions")), 0, 30, 8));
        entry.put("breastMastitisSigns", Json.asBoolean(checkinInput.get("breastMastitisSigns"), false));
        entry.put("urinaryLeakage", Json.asBoolean(checkinInput.get("urinaryLeakage"), false));
        entry.put("analIncontinence", Json.asBoolean(checkinInput.get("analIncontinence"), false));
        entry.put("pelvicHeaviness", Json.asBoolean(checkinInput.get("pelvicHeaviness"), false));
        entry.put("painfulIntercourse", Json.asBoolean(checkinInput.get("painfulIntercourse"), false));
        entry.put("thyroidSigns", Json.asBoolean(checkinInput.get("thyroidSigns"), false));
        entry.put("heavyBleeding", Json.asBoolean(checkinInput.get("heavyBleeding"), false));
        entry.put("severeHeadacheOrVisionChanges", Json.asBoolean(checkinInput.get("severeHeadacheOrVisionChanges"), false));
        entry.put("chestPainOrShortnessOfBreath", Json.asBoolean(checkinInput.get("chestPainOrShortnessOfBreath"), false));
        entry.put("unilateralLegSwellingOrPain", Json.asBoolean(checkinInput.get("unilateralLegSwellingOrPain"), false));
        entry.put("woundRednessOrDrainage", Json.asBoolean(checkinInput.get("woundRednessOrDrainage"), false));
        entry.put("foulLochia", Json.asBoolean(checkinInput.get("foulLochia"), false));
        entry.put("brightRedReturn", Json.asBoolean(checkinInput.get("brightRedReturn"), false));
        entry.put("selfHarmOrPsychosisThoughts", Json.asBoolean(checkinInput.get("selfHarmOrPsychosisThoughts"), false));
        entry.put("notes", Json.asString(checkinInput.get("notes"), ""));
        entry.put("alerts", alerts);

        checkins.add(0, entry);
        rec.put("checkins", checkins);
        saveRecords();
        return deepCopyMap(entry);
    }

    public synchronized boolean deleteCheckin(String userId, String checkinId) {
        Map<String, Object> rec = recordsByUserId.get(userId);
        if (rec == null) return false;
        List<Object> checkins = asList(rec.get("checkins"));
        boolean removed = checkins.removeIf(item -> checkinId.equals(asMap(item).get("id")));
        if (removed) saveRecords();
        return removed;
    }

    public synchronized Map<String, Object> addEpds(String userId, List<Integer> optionIndices, String notes) {
        Map<String, Object> scored = ClinicalEngine.scoreEpds(optionIndices);
        Map<String, Object> entry = new LinkedHashMap<>(scored);
        entry.put("id", AuthService.generateId("epds"));
        entry.put("date", LocalDate.now().toString());
        entry.put("createdAt", Instant.now().toString());
        entry.put("notes", notes == null ? "" : notes);

        Map<String, Object> rec = recordsByUserId.computeIfAbsent(userId, k -> createDefaultRecord("Member", null));
        List<Object> epdsList = asList(rec.get("epdsHistory"));
        epdsList.add(0, entry);
        rec.put("epdsHistory", epdsList);
        saveRecords();
        return deepCopyMap(entry);
    }

    public synchronized Map<String, Object> addTask(String userId, String title, String owner, String category) {
        Map<String, Object> rec = recordsByUserId.computeIfAbsent(userId, k -> createDefaultRecord("Member", null));
        List<Object> tasks = asList(rec.get("tasks"));
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("id", AuthService.generateId("tsk"));
        task.put("title", title.trim());
        task.put("owner", owner == null || owner.isBlank() ? "Partner / Support" : owner.trim());
        task.put("category", category == null || category.isBlank() ? "instrumental" : category.trim());
        task.put("done", false);
        task.put("createdAt", Instant.now().toString());
        tasks.add(0, task);
        rec.put("tasks", tasks);
        saveRecords();
        return deepCopyMap(task);
    }

    public synchronized Map<String, Object> toggleTask(String userId, String taskId, Boolean doneOverride) {
        Map<String, Object> rec = recordsByUserId.get(userId);
        if (rec == null) return null;
        List<Object> tasks = asList(rec.get("tasks"));
        for (Object item : tasks) {
            Map<String, Object> task = asMap(item);
            if (taskId.equals(task.get("id"))) {
                boolean current = Json.asBoolean(task.get("done"), false);
                task.put("done", doneOverride != null ? doneOverride : !current);
                saveRecords();
                return deepCopyMap(task);
            }
        }
        return null;
    }

    public synchronized boolean deleteTask(String userId, String taskId) {
        Map<String, Object> rec = recordsByUserId.get(userId);
        if (rec == null) return false;
        List<Object> tasks = asList(rec.get("tasks"));
        boolean removed = tasks.removeIf(item -> taskId.equals(asMap(item).get("id")));
        if (removed) saveRecords();
        return removed;
    }

    private Map<String, Object> createDefaultRecord(String userName, Map<String, Object> initialProfile) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("deliveryDate", initialProfile != null ? Json.asString(initialProfile.get("deliveryDate"), "") : "");
        profile.put("deliveryType", initialProfile != null ? Json.asString(initialProfile.get("deliveryType"), "vaginal") : "vaginal");
        profile.put("feedingMethod", initialProfile != null ? Json.asString(initialProfile.get("feedingMethod"), "breastfeeding") : "breastfeeding");
        profile.put("babyName", initialProfile != null ? Json.asString(initialProfile.get("babyName"), "") : "");
        profile.put("partnerName", initialProfile != null ? Json.asString(initialProfile.get("partnerName"), "") : "");
        profile.put("careProvider", initialProfile != null ? Json.asString(initialProfile.get("careProvider"), "") : "");
        profile.put("riskFactors", initialProfile != null && initialProfile.get("riskFactors") != null ? initialProfile.get("riskFactors") : new ArrayList<>());

        List<Object> starterTasks = new ArrayList<>();
        starterTasks.add(makeTask("tsk_1", "Protect one uninterrupted 4-hour sleep block tonight (10 PM - 2 AM)", "Partner / Circle", "sleep", false));
        starterTasks.add(makeTask("tsk_2", "Handle all lifting > baby weight & grocery runs (protects core/incision)", "Partner / Circle", "instrumental", false));
        starterTasks.add(makeTask("tsk_3", "Prepare hydration station + warm protein snack beside feeding chair", "Partner / Circle", "nutrition", true));
        starterTasks.add(makeTask("tsk_4", "Confirm Week 3 ACOG postpartum check-in with OB/midwife", "Partner / Advocacy", "medical", false));

        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("profile", profile);
        rec.put("checkins", new ArrayList<>());
        rec.put("epdsHistory", new ArrayList<>());
        rec.put("tasks", starterTasks);
        return rec;
    }

    private void ensureDemoUser() {
        String demoEmail = "maya@bloomcare.demo";
        if (usersByEmail.containsKey(demoEmail)) {
            return;
        }
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("deliveryDate", LocalDate.now().minusDays(18).toString());
        profile.put("deliveryType", "cesarean");
        profile.put("feedingMethod", "combo");
        profile.put("babyName", "Leo");
        profile.put("partnerName", "Arjun");
        profile.put("careProvider", "Dr. Elena Vance (OB/GYN)");
        profile.put("riskFactors", Arrays.asList("cesarean_recovery", "sleep_fragmentation"));

        Map<String, Object> user = createUser("Maya Lin", demoEmail, "BloomDemo2026!", profile);
        if (user == null) return;
        String userId = Json.asString(user.get("id"), "");

        // Seed 6 days of realistic recovery progression (chronological oldest -> newest via addCheckin)
        seedCheckin(userId, 5, 5, 7, 8, 5, "incision", 4.5, 2.5, "serosa", 126, 80, false, "Wound feels tight when getting out of bed. Very broken sleep.");
        seedCheckin(userId, 4, 5, 6, 7, 4, "incision", 5.0, 3.0, "serosa", 122, 78, true, "Noticed mild urinary leakage when coughing. Asked Arjun to take 10pm-2am shift.");
        seedCheckin(userId, 3, 6, 5, 6, 3, "low_back", 5.8, 3.8, "serosa", 120, 76, false, "First 3.8h unbroken sleep stretch helped mood noticeably.");
        seedCheckin(userId, 2, 7, 4, 5, 3, "low_back", 6.2, 4.2, "alba", 118, 76, false, "Lochia lightening to creamy yellow/white. Gentle diaphragmatic breathing felt soothing.");
        seedCheckin(userId, 1, 7, 4, 4, 2, "none", 6.5, 4.5, "alba", 118, 74, false, "Prepared questions for Week 3 ACOG virtual check-in.");

        // Seed 2 EPDS screenings showing improvement with protected sleep & support
        addEpds(userId, Arrays.asList(1, 1, 1, 2, 1, 1, 1, 1, 1, 3), "Week 2 screening during high sleep deprivation.");
        addEpds(userId, Arrays.asList(1, 0, 2, 1, 2, 2, 2, 2, 2, 3), "Week 3 follow-up after starting 4h protected sleep block.");
    }

    private void seedCheckin(
            String userId, int daysAgo, int mood, int anxiety, int fatigue, int pain,
            String painLoc, double totalSleep, double stretch, String lochia, int sys, int dia,
            boolean urinaryLeakage, String notes
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", LocalDate.now().minusDays(daysAgo).toString());
        m.put("moodScore", mood);
        m.put("anxietyScore", anxiety);
        m.put("fatigueScore", fatigue);
        m.put("painScore", pain);
        m.put("painLocation", painLoc);
        m.put("totalSleepHours", totalSleep);
        m.put("longestSleepStretchHours", stretch);
        m.put("lochiaStage", lochia);
        m.put("bpSystolic", sys);
        m.put("bpDiastolic", dia);
        m.put("feedingSessions", 8);
        m.put("urinaryLeakage", urinaryLeakage);
        m.put("notes", notes);
        addCheckin(userId, m);
    }

    private static Map<String, Object> makeTask(String id, String title, String owner, String category, boolean done) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("id", id);
        t.put("title", title);
        t.put("owner", owner);
        t.put("category", category);
        t.put("done", done);
        t.put("createdAt", Instant.now().toString());
        return t;
    }

    private static Map<String, Object> sanitizeUser(Map<String, Object> user) {
        Map<String, Object> safe = new LinkedHashMap<>();
        safe.put("id", user.get("id"));
        safe.put("name", user.get("name"));
        safe.put("email", user.get("email"));
        safe.put("createdAt", user.get("createdAt"));
        return safe;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        if (obj instanceof Map<?, ?>) {
            return (Map<String, Object>) obj;
        }
        return new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object obj) {
        if (obj instanceof List<?>) {
            return (List<Object>) obj;
        }
        return new ArrayList<>();
    }

    private static Map<String, Object> deepCopyMap(Map<String, Object> src) {
        Object parsed = Json.parse(Json.stringify(src));
        return asMap(parsed);
    }

    private static int clampInt(Integer val, int min, int max, int fallback) {
        if (val == null) return fallback;
        return Math.max(min, Math.min(max, val));
    }

    private static double clampDouble(Double val, double min, double max, double fallback) {
        if (val == null) return fallback;
        return Math.max(min, Math.min(max, val));
    }
}
