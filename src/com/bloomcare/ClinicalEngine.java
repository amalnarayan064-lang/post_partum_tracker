package com.bloomcare;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evidence-based clinical decision support engine grounded in:
 * - Cox, Holden & Sagovsky (1987) EPDS validated scoring + EPDS-3A subscale
 * - ACOG Committee Opinion No. 736 & AIM Urgent Maternal Warning Signs
 * - WHO (2022) Postnatal Care Guidelines
 * - Vogel et al., The Lancet Global Health (2023) medium/long-term postpartum morbidity
 */
public final class ClinicalEngine {

    // Items 3, 5, 6, 7, 8, 9, 10 (0-based indices: 2, 4, 5, 6, 7, 8, 9) are reverse scored (3..0).
    private static final boolean[] REVERSE_SCORED = {
            false, false, true, false, true, true, true, true, true, true
    };

    private ClinicalEngine() {}

    public static Map<String, Object> scoreEpds(List<Integer> optionIndices) {
        if (optionIndices == null || optionIndices.size() != 10) {
            throw new IllegalArgumentException("EPDS requires exactly 10 item responses (0-3).");
        }
        List<Integer> itemScores = new ArrayList<>(10);
        int total = 0;
        for (int i = 0; i < 10; i++) {
            Integer idx = optionIndices.get(i);
            if (idx == null || idx < 0 || idx > 3) {
                throw new IllegalArgumentException("EPDS item " + (i + 1) + " must be between 0 and 3.");
            }
            int score = REVERSE_SCORED[i] ? (3 - idx) : idx;
            itemScores.add(score);
            total += score;
        }

        // EPDS-3A validated anxiety subscale: items 3, 4, 5 (indices 2, 3, 4)
        int anxietySubscale = itemScores.get(2) + itemScores.get(3) + itemScores.get(4);
        int item10Score = itemScores.get(9);
        boolean item10Alert = item10Score > 0;

        String riskLevel;
        String summary;
        String recommendation;

        if (total >= 13) {
            riskLevel = "HIGH";
            summary = "Score " + total + "/30 meets the clinical screening threshold (>=13) for probable postpartum depression.";
            recommendation = "Please contact your OB/GYN, midwife, or primary care provider promptly for a full evaluation and evidence-based treatment options (such as CBT/IPT therapy or lactation-compatible medication).";
        } else if (total >= 10) {
            riskLevel = "MODERATE";
            summary = "Score " + total + "/30 indicates mild-to-moderate emotional distress (10-12 range).";
            recommendation = "Share these results with your provider or a perinatal mental health specialist, prioritize protected sleep blocks, and re-screen within 1-2 weeks.";
        } else {
            riskLevel = "LOW";
            summary = "Score " + total + "/30 is below the standard depression screening cutoff (<10).";
            recommendation = "Continue monitoring your mood regularly. Remember that postpartum distress can emerge anytime in the first 12 months.";
        }

        if (anxietySubscale >= 5 && "LOW".equals(riskLevel)) {
            recommendation += " Note: Your anxiety subscale (items 3-5) is elevated (" + anxietySubscale + "/9), which can reflect postpartum anxiety even with a lower overall score.";
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("optionIndices", optionIndices);
        result.put("itemScores", itemScores);
        result.put("totalScore", total);
        result.put("anxietySubscale", anxietySubscale);
        result.put("item10Score", item10Score);
        result.put("item10Alert", item10Alert);
        result.put("riskLevel", riskLevel);
        result.put("summary", summary);
        result.put("recommendation", recommendation);
        return result;
    }

    public static List<Map<String, Object>> evaluateRedFlags(Map<String, Object> input) {
        List<Map<String, Object>> alerts = new ArrayList<>();

        Integer sys = Json.asInt(input.get("bpSystolic"));
        Integer dia = Json.asInt(input.get("bpDiastolic"));
        if (sys != null || dia != null) {
            int s = sys != null ? sys : 0;
            int d = dia != null ? dia : 0;
            if (s >= 160 || d >= 110) {
                alerts.add(alert(
                        "EMERGENCY",
                        "Severe-Range Blood Pressure (" + s + "/" + d + " mmHg)",
                        "Readings >=160 systolic or >=110 diastolic are an obstetric emergency (postpartum preeclampsia/eclampsia risk). Seek emergency care immediately.",
                        "ACOG Hypertension Guidelines"
                ));
            } else if (s >= 140 || d >= 90) {
                alerts.add(alert(
                        "CALL_PROVIDER",
                        "Elevated Blood Pressure (" + s + "/" + d + " mmHg)",
                        "Readings >=140/90 mmHg require prompt medical assessment for delayed postpartum preeclampsia. Contact your OB/midwife today.",
                        "ACOG Hypertension Guidelines"
                ));
            }
        }

        if (Json.asBoolean(input.get("chestPainOrShortnessOfBreath"), false)) {
            alerts.add(alert(
                    "EMERGENCY",
                    "Chest Pain or Shortness of Breath",
                    "Sudden breathlessness, chest pain, or rapid heart rate can indicate pulmonary embolism or cardiac strain. Call emergency services immediately.",
                    "ACOG / AIM Urgent Maternal Warning Signs"
            ));
        }
        if (Json.asBoolean(input.get("heavyBleeding"), false)) {
            alerts.add(alert(
                    "EMERGENCY",
                    "Heavy Vaginal Bleeding",
                    "Soaking more than one pad per hour or passing clots larger than a golf ball signals possible postpartum hemorrhage. Seek immediate emergency care.",
                    "ACOG / AIM Urgent Maternal Warning Signs"
            ));
        }
        if (Json.asBoolean(input.get("severeHeadacheOrVisionChanges"), false)) {
            alerts.add(alert(
                    "EMERGENCY",
                    "Severe Headache or Vision Changes",
                    "A persistent worsening headache, blurry vision, spots, or light sensitivity may indicate postpartum preeclampsia. Seek urgent medical evaluation.",
                    "ACOG / AIM Urgent Maternal Warning Signs"
            ));
        }
        if (Json.asBoolean(input.get("unilateralLegSwellingOrPain"), false)) {
            alerts.add(alert(
                    "EMERGENCY",
                    "One-Sided Leg Pain or Swelling",
                    "Pain, tenderness, warmth, or swelling in one calf/leg can indicate Deep Vein Thrombosis (DVT). Seek urgent medical evaluation today.",
                    "ACOG / AIM Urgent Maternal Warning Signs"
            ));
        }
        if (Json.asBoolean(input.get("selfHarmOrPsychosisThoughts"), false)) {
            alerts.add(alert(
                    "EMERGENCY",
                    "Urgent Mental Health Support Needed",
                    "Thoughts of harming yourself or your baby, or feeling detached from reality, require immediate support. Call 988 (US/Canada), Postpartum Support International (1-800-944-4773), or go to the nearest emergency room.",
                    "ACOG Clinical Practice Guideline No. 4"
            ));
        }

        Double tempF = Json.asDouble(input.get("temperatureF"));
        boolean feverFlag = Json.asBoolean(input.get("fever"), false) || (tempF != null && tempF >= 100.4);
        if (feverFlag) {
            alerts.add(alert(
                    "CALL_PROVIDER",
                    "Fever >= 100.4 F (38.0 C)",
                    "Postpartum fever can signal uterine infection (endometritis), mastitis, UTI, or sepsis. Contact your healthcare provider promptly.",
                    "WHO / ACOG Postnatal Guidelines"
            ));
        }

        if (Json.asBoolean(input.get("woundRednessOrDrainage"), false)) {
            alerts.add(alert(
                    "CALL_PROVIDER",
                    "Incision or Perineal Wound Warning",
                    "Spreading redness, warmth, increasing pain, or pus/drainage at a C-section incision or perineal repair may indicate surgical site infection. Call your provider today.",
                    "Postpartum Surgical Care Literature"
            ));
        }

        String lochiaColor = Json.asString(input.get("lochiaStage"), "");
        boolean foulLochia = Json.asBoolean(input.get("foulLochia"), false);
        boolean brightRedReturn = Json.asBoolean(input.get("brightRedReturn"), false);
        if (foulLochia || brightRedReturn || "foul_or_sudden_red".equals(lochiaColor)) {
            alerts.add(alert(
                    "CALL_PROVIDER",
                    "Abnormal Lochia Warning",
                    "Foul-smelling discharge or a sudden return to bright heavy red bleeding after transitioning to pink/white can indicate endometritis or retained placental tissue. Contact your provider.",
                    "Postpartum Uterine Involution Guidelines"
            ));
        }

        if (Json.asBoolean(input.get("breastMastitisSigns"), false)) {
            alerts.add(alert(
                    "CALL_PROVIDER",
                    "Possible Mastitis / Breast Inflammation",
                    "A red, hot, painful breast wedge with flu-like aches needs provider evaluation. Current ABM guidance recommends cold packs, safe NSAIDs, and gentle physiological feeding (avoid aggressive deep massage).",
                    "Academy of Breastfeeding Medicine Protocol #36"
            ));
        }

        Double longestSleep = Json.asDouble(input.get("longestSleepStretchHours"));
        if (longestSleep != null && longestSleep > 0 && longestSleep < 3.5) {
            alerts.add(alert(
                    "SUPPORT_INSIGHT",
                    "Severe Sleep Fragmentation (< 3.5h Longest Stretch)",
                    "Research shows continuous sleep stretches under 3.5-4 hours strongly amplify postpartum fatigue and mood vulnerability. Ask your partner/support circle to cover one protected 4-5 hour block tonight.",
                    "Frontiers Postpartum Fatigue Review"
            ));
        }

        boolean pelvicSymptoms = Json.asBoolean(input.get("urinaryLeakage"), false)
                || Json.asBoolean(input.get("analIncontinence"), false)
                || Json.asBoolean(input.get("pelvicHeaviness"), false)
                || Json.asBoolean(input.get("painfulIntercourse"), false);
        if (pelvicSymptoms) {
            alerts.add(alert(
                    "SUPPORT_INSIGHT",
                    "Pelvic Floor Symptoms Logged",
                    "Urinary/anal leakage, pelvic heaviness, or pain with intimacy affect 8-35% of postpartum women (Lancet 2023) and are treatable - not something you simply have to live with. Ask for a Pelvic Floor Physical Therapy referral.",
                    "Vogel et al., The Lancet Global Health (2023)"
            ));
        }

        if (Json.asBoolean(input.get("thyroidSigns"), false)) {
            alerts.add(alert(
                    "SUPPORT_INSIGHT",
                    "Possible Thyroid Dysfunction Signs",
                    "Heart palpitations, sudden heat/cold intolerance, or unexplained mood swings alongside deep exhaustion can reflect Postpartum Thyroiditis. Ask your clinician about a simple TSH & Free T4 blood test.",
                    "Endocrine Postpartum Thyroiditis Literature"
            ));
        }

        return alerts;
    }

    public static Map<String, Object> computeTimeline(String deliveryDateStr, String deliveryType) {
        Map<String, Object> timeline = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        long days = 0;
        boolean hasDate = false;
        if (deliveryDateStr != null && !deliveryDateStr.isBlank()) {
            try {
                LocalDate delivery = LocalDate.parse(deliveryDateStr.trim());
                days = Math.max(0, ChronoUnit.DAYS.between(delivery, today));
                hasDate = true;
            } catch (Exception ignored) {
            }
        }
        int weeks = (int) (days / 7);
        String phase;
        String focusTip;
        if (!hasDate) {
            phase = "Postpartum Recovery";
            focusTip = "Add your delivery date in Profile to unlock personalized WHO & ACOG timeline milestones.";
        } else if (days <= 7) {
            phase = "Acute Recovery (Week 1)";
            focusTip = "WHO priority window: monitor bleeding/lochia, blood pressure (72h check), early feeding latch, and rest. Avoid lifting heavier than your baby.";
        } else if (days <= 21) {
            phase = "Early Fourth Trimester (Weeks 2-3)";
            focusTip = "ACOG recommends an initial clinical check-in by Week 3. Watch whether 'baby blues' settle after Day 14 or persist into PPD/anxiety.";
        } else if (days <= 42) {
            phase = "Mid Fourth Trimester (Weeks 4-6)";
            focusTip = "Prepare for your 6-week check, knowing it is a milestone—not the finish line. Bring up pelvic floor, sleep, mood, and thyroid symptoms.";
        } else if (days <= 84) {
            phase = "Extended Fourth Trimester (Weeks 7-12)";
            focusTip = "ACOG recommends a comprehensive final fourth-trimester visit by Week 12. Focus on safe core/pelvic floor rehab and sustainable sleep.";
        } else {
            phase = "Long-Term Recovery (Months 3-12)";
            focusTip = "The Lancet (2023) highlights persistent issues past 6 weeks (back pain, pelvic floor, dyspareunia, mood, thyroiditis). Ongoing care matters.";
        }

        List<Map<String, Object>> milestones = new ArrayList<>();
        milestones.add(milestone("24-72 Hours", "WHO & ACOG Early Check",
                "Blood pressure check (critical if hypertensive), lochia/bleeding baseline, feeding latch support.",
                days, 0, 3));
        milestones.add(milestone("Days 7-14", "WHO Week 1-2 Contact",
                "Baby blues resolution check (if mood symptoms persist past Day 14, take EPDS), wound healing, lochia rubra -> serosa transition.",
                days, 7, 14));
        milestones.add(milestone("Week 3", "ACOG Early Postpartum Touchpoint",
                "First structured provider contact (virtual or in-person): blood pressure, mood/EPDS, sleep & feeding adjustment.",
                days, 15, 24));
        milestones.add(milestone("Week 6", "WHO & Clinical Mid-Point Visit",
                "Physical recovery check, pelvic floor PT screening, birth spacing, and thyroid/iron check if fatigued.",
                days, 38, 49));
        milestones.add(milestone("Week 12", "ACOG Comprehensive Transition Visit",
                "Full physical + mental wellness closure of the Fourth Trimester and transition to ongoing primary care.",
                days, 77, 90));
        milestones.add(milestone("Months 3-12", "Lancet Long-Term Morbidity Check",
                "Proactive check for low back pain, pelvic floor symptoms, dyspareunia, postpartum thyroiditis, and delayed PMADs.",
                days, 91, 365));

        timeline.put("hasDeliveryDate", hasDate);
        timeline.put("daysPostpartum", days);
        timeline.put("weeksPostpartum", weeks);
        timeline.put("phase", phase);
        timeline.put("focusTip", focusTip);
        timeline.put("deliveryType", deliveryType == null ? "unspecified" : deliveryType);
        timeline.put("milestones", milestones);
        return timeline;
    }

    private static Map<String, Object> milestone(String window, String title, String detail, long currentDays, int startDay, int endDay) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("window", window);
        m.put("title", title);
        m.put("detail", detail);
        String status;
        if (currentDays > endDay) {
            status = "completed";
        } else if (currentDays >= startDay) {
            status = "current";
        } else {
            status = "upcoming";
        }
        m.put("status", status);
        return m;
    }

    private static Map<String, Object> alert(String severity, String title, String message, String source) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("severity", severity);
        m.put("title", title);
        m.put("message", message);
        m.put("source", source);
        return m;
    }
}
