# BloomCare — Evidence-Based Postpartum Recovery & Support Web App

BloomCare is a full-stack postpartum companion web application grounded in peer-reviewed maternal health literature and clinical guidelines (*The Lancet Global Health* 2023, ACOG, WHO, Cox et al. EPDS, and ABM Protocol #36).

- **Live Deployment (Cloudflare Workers + D1):** https://bloomcare-postpartum.bloomcare-amal.workers.dev/login
- **Demo Account:** `maya@bloomcare.demo` / `BloomDemo2026!` (or click **Try Demo Account** on `/login`)

---

## Clinical Research Foundation

BloomCare is designed around the major physical, psychological, endocrine, and social challenges identified in postpartum research:

1. **The "6-Week Myth" & Medium/Long-Term Morbidity (*Vogel et al., The Lancet Global Health, Dec 2023*):** Addresses chronic conditions that persist past 6 weeks—dyspareunia (35%), low back pain (32%), anal incontinence (19%), urinary incontinence (8–31%), anxiety (9–24%), depression (11–17%), and perineal pain (11%).
2. **Perinatal Mood & Anxiety Disorders (PMADs):** Implements the validated 10-item **Edinburgh Postnatal Depression Scale (EPDS)** (*Cox et al., 1987*) with exact direct/reverse scoring, the **EPDS-3A** anxiety subscale, and an immediate **Item 10 self-harm safety protocol** with crisis hotlines (`988`, PSI `1-800-944-4773`, `1-833-852-6262`).
3. **Urgent Maternal Warning Signs (ACOG / AIM / CDC):** Interactive red-flag triage and automated check-in alerts for postpartum preeclampsia (BP ≥ 140/90 and ≥ 160/110 mmHg, severe headache/vision changes), postpartum hemorrhage, pulmonary embolism/DVT, fever/endometritis, and surgical wound warnings.
4. **Continuous Fourth Trimester Timeline (ACOG & WHO):** Replaces a single 6-week checkup with structured milestones at `24–72 Hours`, `Days 7–14`, `Week 3`, `Week 6`, `Week 12`, and `Months 3–12`.
5. **Sleep Fragmentation, Lactation & Endocrine Support:** Tracks longest unbroken sleep stretch (flagging `<3.5h` fragmentation), incorporates updated **ABM Protocol #36** mastitis care, screens for **Postpartum Thyroiditis** signs (`TSH` / `Free T4`), and includes a **Partner & Support Circle Delegation Planner** with a shareable **Partner Briefing Card**.

---

## Project Structure

```text
├── src/com/bloomcare/        # Zero-dependency Java 17 HTTP server, PBKDF2 auth, ClinicalEngine, DataStore
│   └── tests/                # Automated unit & HTTP end-to-end test suite (AppTestRunner)
├── web/                      # Responsive SPA frontend (index.html, styles.css, app.js)
├── cloudflare/               # Cloudflare Workers + D1 deployment (worker.js, wrangler.jsonc)
├── Dockerfile                # Multi-stage Java 17 container image for Cloud Run / Render / Railway
├── render.yaml               # Render Docker Web Service blueprint
├── run.ps1 / run.bat         # One-command local Java 17 launchers
└── README.md
```

---

## Running Locally (Java 17+)

```powershell
.\run.ps1
```

Then open `http://127.0.0.1:8080/login`.

## Running Tests

```powershell
javac -d out (Get-ChildItem -Path src -Recurse -Filter *.java | ForEach-Object { $_.FullName })
java -cp out com.bloomcare.tests.AppTestRunner
```
