# BloomCare — Evidence-Based Postpartum Recovery & Support App

BloomCare is a full-stack postpartum companion web application grounded in peer-reviewed maternal health literature (*The Lancet Global Health* 2023, ACOG, WHO, Cox et al. EPDS, and ABM Protocol #36).

## Key Features
- **Login & Sign Up System**: Salted `PBKDF2WithHmacSHA256` password hashing, `HttpOnly` session cookies, onboarding postpartum profile, and an instant Demo Account (`maya@bloomcare.demo` / `BloomDemo2026!`).
- **WHO / ACOG / Lancet Timeline**: Tracks postpartum day/week from 24–72h through Months 3–12, moving beyond the outdated "6-week only" checkup model.
- **Validated 10-Item EPDS Screener**: Implements exact Cox et al. (1987) direct/reverse scoring, EPDS-3A anxiety subscale, and immediate Item 10 self-harm safety banner & crisis hotlines.
- **Daily Holistic Check-In & Urgent Maternal Warning Triage**: Screens blood pressure (postpartum preeclampsia thresholds), lochia, fever, C-section/perineal wounds, DVT, pelvic floor symptoms, mastitis, and sleep fragmentation (`<3.5h` unbroken stretch).
- **Guided Recovery Playbooks**: Actionable guides for PMADs (with a 4-7-8 breathing timer), sleep protection, pelvic floor/DRA, updated mastitis care (ABM #36), and postpartum thyroiditis.
- **Partner & Support Circle Delegation + Printable Provider Summary**: Task planner, shareable Partner Briefing card, and printable OB/midwife/PT visit report.

## Running the App
Requires **Java 17+** (`javac` and `java`).

```powershell
.\run.ps1
```
Then open `http://127.0.0.1:8080/login`.

## Running Tests
```powershell
javac -d out (Get-ChildItem -Path src -Recurse -Filter *.java | ForEach-Object { $_.FullName })
java -cp out com.bloomcare.tests.AppTestRunner
```
