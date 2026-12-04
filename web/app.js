(() => {
  "use strict";

  const EPDS_ITEMS = [
    {
      q: "1. I have been able to laugh and see the funny side of things:",
      options: ["As much as I always could", "Not quite so much now", "Definitely not so much now", "Not at all"]
    },
    {
      q: "2. I have looked forward with enjoyment to things:",
      options: ["As much as I ever did", "Rather less than I used to", "Definitely less than I used to", "Hardly at all"]
    },
    {
      q: "3. I have blamed myself unnecessarily when things went wrong:",
      options: ["Yes, most of the time", "Yes, some of the time", "Not very often", "No, never"]
    },
    {
      q: "4. I have been anxious or worried for no good reason:",
      options: ["No, not at all", "Hardly ever", "Yes, sometimes", "Yes, very often"]
    },
    {
      q: "5. I have felt scared or panicky for no very good reason:",
      options: ["Yes, quite a lot", "Yes, sometimes", "No, not much", "No, not at all"]
    },
    {
      q: "6. Things have been getting on top of me:",
      options: [
        "Yes, most of the time I haven't been able to cope at all",
        "Yes, sometimes I haven't been coping as well as usual",
        "No, most of the time I have coped quite well",
        "No, I have been coping as well as ever"
      ]
    },
    {
      q: "7. I have been so unhappy that I have had difficulty sleeping:",
      options: ["Yes, most of the time", "Yes, sometimes", "Not very often", "No, not at all"]
    },
    {
      q: "8. I have felt sad or miserable:",
      options: ["Yes, most of the time", "Yes, quite often", "Not very often", "No, not at all"]
    },
    {
      q: "9. I have been so unhappy that I have been crying:",
      options: ["Yes, most of the time", "Yes, quite often", "Only occasionally", "No, never"]
    },
    {
      q: "10. The thought of harming myself has occurred to me:",
      options: ["Yes, quite often", "Sometimes", "Hardly ever", "Never"],
      safety: true
    }
  ];

  const RESEARCH_PAPERS = [
    {
      title: "Neglected medium-term and long-term consequences of labour and childbirth",
      cite: "Vogel JP, Oladapo OT, et al. — The Lancet Global Health (Dec 2023)",
      finding: "Over 40 million women yearly experience chronic postpartum conditions past 6 weeks: dyspareunia (35%), low back pain (32%), anal incontinence (19%), urinary incontinence (8–31%), anxiety (9–24%), depression (11–17%), perineal pain (11%). Calls for abandoning the '6-week myth' and destigmatizing pelvic/mental care."
    },
    {
      title: "Optimizing Postpartum Care & Perinatal Mental Health Guidelines",
      cite: "ACOG Committee Opinion No. 736 & Clinical Practice Guidelines No. 4 & 5",
      finding: "Replaces the single 6-week check with ongoing fourth-trimester care: contact within 3 weeks (48–72h for hypertensive disorders), comprehensive assessment by 12 weeks, universal EPDS depression/anxiety screening, and AIM Urgent Maternal Warning Signs."
    },
    {
      title: "WHO Recommendations on Maternal & Newborn Care for a Positive Postnatal Experience",
      cite: "World Health Organization (2022)",
      finding: "Mandates structured contacts at 24h, 48–72h, 7–14 days, and 6 weeks, assessing physical recovery, infant feeding, emotional coping, and partner/domestic support."
    },
    {
      title: "Detection of Postnatal Depression: Development of the 10-item EPDS",
      cite: "Cox JL, Holden JM, Sagovsky R — British Journal of Psychiatry (1987) & IPD Meta-analyses",
      finding: "Excludes somatic symptoms (fatigue/appetite/sleep) that naturally occur in newborn care to avoid false positives; uses >=10 (mild/moderate) and >=13 (probable PPD) cutoffs plus Item 10 safety screening."
    },
    {
      title: "Postpartum Fatigue, Sleep Fragmentation & Lactation Mental Health",
      cite: "Frontiers in Global Women's Health & European Journal of Midwifery Reviews",
      finding: "Moderate-to-severe fatigue affects 30–60%+ of postpartum women. Sleep fragmentation (<3.5–4h unbroken stretch) and painful breastfeeding/mastitis directly escalate depression and anxiety risk."
    },
    {
      title: "Postpartum Thyroiditis & Updated Mastitis Clinical Protocol #36",
      cite: "Endocrine Reviews & Academy of Breastfeeding Medicine (ABM)",
      finding: "Postpartum thyroiditis (5–10% incidence) mimics PPD via biphasic hyper/hypothyroid symptoms; requires TSH + Free T4 testing. ABM Protocol #36 shifts mastitis care to cold packs, NSAIDs, and gentle feeding—avoiding deep painful massage."
    }
  ];

  const state = {
    user: null,
    dashboard: null,
    activeTab: "overview",
    breathTimer: null,
    breathPhaseIdx: 0
  };

  const $ = (sel) => document.querySelector(sel);
  const $$ = (sel) => Array.from(document.querySelectorAll(sel));

  function esc(str) {
    return String(str ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  async function api(url, options = {}) {
    const res = await fetch(url, {
      credentials: "same-origin",
      headers: { "Content-Type": "application/json", ...(options.headers || {}) },
      ...options
    });
    const text = await res.text();
    let data = {};
    try {
      data = text ? JSON.parse(text) : {};
    } catch {
      data = { error: text };
    }
    if (!res.ok) {
      const err = new Error(data.error || `Request failed (${res.status})`);
      err.status = res.status;
      throw err;
    }
    return data;
  }

  function showToast(msg) {
    const el = $("#global-toast");
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => el.classList.add("hidden"), 4200);
  }

  function showAuthAlert(msg) {
    const el = $("#auth-alert");
    if (!msg) {
      el.classList.add("hidden");
      el.textContent = "";
    } else {
      el.textContent = msg;
      el.classList.remove("hidden");
    }
  }

  function switchAuthMode(mode) {
    showAuthAlert("");
    const isSignup = mode === "signup";
    $$(".auth-tab").forEach((t) => {
      const active = t.dataset.authTab === mode;
      t.classList.toggle("active", active);
      t.setAttribute("aria-selected", String(active));
    });
    $("#login-form").classList.toggle("hidden", isSignup);
    $("#signup-form").classList.toggle("hidden", !isSignup);
    const targetPath = isSignup ? "/signup" : "/login";
    if (window.location.pathname !== targetPath) {
      history.replaceState(null, "", targetPath);
    }
  }

  function switchAppTab(tab) {
    state.activeTab = tab;
    $$(".nav-item").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
    $$(".tab-panel").forEach((p) => p.classList.toggle("active", p.id === `tab-${tab}`));
    $(".sidebar").classList.remove("open");
  }

  async function init() {
    bindEvents();
    renderEpdsForm();
    renderResearchLibrary();
    $("#chk-date").value = new Date().toISOString().slice(0, 10);

    if (window.location.pathname === "/signup") {
      switchAuthMode("signup");
    } else if (window.location.pathname === "/login") {
      switchAuthMode("login");
    }

    try {
      const me = await api("/api/auth/me");
      if (me && me.user) {
        await enterApp();
        return;
      }
    } catch {
      // Not logged in
    }
    showAuthScreen();
  }

  function showAuthScreen() {
    $("#auth-view").classList.remove("hidden");
    $("#app-view").classList.add("hidden");
  }

  async function enterApp() {
    const data = await api("/api/dashboard");
    state.dashboard = data;
    state.user = data.user;
    $("#auth-view").classList.add("hidden");
    $("#app-view").classList.remove("hidden");
    if (window.location.pathname === "/login" || window.location.pathname === "/signup") {
      history.replaceState(null, "", "/");
    }
    renderAll();
  }

  function renderAll() {
    const { user, profile, timeline, checkins, epdsHistory, tasks } = state.dashboard;

    $("#sidebar-user-name").textContent = user.name;
    $("#sidebar-user-email").textContent = user.email;
    $("#header-phase-pill").textContent = timeline.phase;
    const babyPart = profile.babyName ? ` • Caring for ${profile.babyName}` : "";
    $("#header-greeting").textContent = `Hi ${user.name.split(" ")[0]}${babyPart}`;

    // KPIs
    if (timeline.hasDeliveryDate) {
      $("#kpi-day").textContent = `Day ${timeline.daysPostpartum}`;
      $("#kpi-phase").textContent = `Week ${timeline.weeksPostpartum} • ${formatDeliveryType(profile.deliveryType)}`;
    } else {
      $("#kpi-day").textContent = "Setup";
      $("#kpi-phase").textContent = "Add delivery date in Profile";
    }

    if (epdsHistory.length > 0) {
      const latestEpds = epdsHistory[0];
      $("#kpi-epds").textContent = `${latestEpds.totalScore} / 30`;
      $("#kpi-epds-sub").textContent = `${latestEpds.riskLevel} risk (${latestEpds.date})`;
    } else {
      $("#kpi-epds").textContent = "--";
      $("#kpi-epds-sub").textContent = "Take 10-item EPDS screen";
    }

    if (checkins.length > 0) {
      const latest = checkins[0];
      $("#kpi-sleep").textContent = `${latest.longestSleepStretchHours}h`;
      $("#kpi-sleep-sub").textContent = `Total ${latest.totalSleepHours}h • Goal >= 4h block`;
      if (latest.bpSystolic && latest.bpDiastolic) {
        $("#kpi-bp").textContent = `${latest.bpSystolic}/${latest.bpDiastolic}`;
        $("#kpi-bp-sub").textContent = latest.bpSystolic >= 140 || latest.bpDiastolic >= 90 ? "Elevated — follow up" : "Within typical range";
      } else {
        $("#kpi-bp").textContent = "--";
        $("#kpi-bp-sub").textContent = "Log BP in Daily Check-In";
      }
    } else {
      $("#kpi-sleep").textContent = "--";
      $("#kpi-bp").textContent = "--";
    }

    renderOverviewAlerts();
    renderTrendChart();
    renderMilestones();
    renderCheckinHistory();
    renderEpdsHistory();
    renderTasks();
    renderPartnerBriefing();
    renderProviderReport();
  }

  function renderOverviewAlerts() {
    const container = $("#overview-alerts");
    const alerts = [];
    const { checkins, epdsHistory } = state.dashboard;

    if (epdsHistory.length > 0) {
      const e = epdsHistory[0];
      if (e.item10Alert) {
        alerts.push({
          severity: "EMERGENCY",
          title: "EPDS Safety Alert (Item 10 Positive)",
          message: "Your latest screening noted thoughts of self-harm. Please reach out right now: Call/Text 988 or Postpartum Support International (1-800-944-4773).",
          source: "EPDS Clinical Safety Protocol"
        });
      } else if (e.riskLevel === "HIGH" || e.riskLevel === "MODERATE") {
        alerts.push({
          severity: "CALL_PROVIDER",
          title: `Latest EPDS Screen: ${e.totalScore}/30 (${e.riskLevel})`,
          message: e.recommendation,
          source: "Cox et al. EPDS / ACOG Guideline No. 4"
        });
      }
    }

    if (checkins.length > 0 && Array.isArray(checkins[0].alerts)) {
      for (const a of checkins[0].alerts) {
        alerts.push(a);
      }
    }

    container.innerHTML = alerts.map(renderAlertHtml).join("");
  }

  function renderAlertHtml(a) {
    return `
      <div class="alert-banner ${esc(a.severity)}">
        <strong>${esc(a.title)}</strong>
        <div>${esc(a.message)}</div>
        <span class="alert-source">Source: ${esc(a.source)}</span>
      </div>
    `;
  }

  function renderTrendChart() {
    const wrap = $("#trend-chart-wrap");
    const checkins = [...state.dashboard.checkins].slice(0, 10).reverse();
    if (checkins.length < 2) {
      wrap.innerHTML = `<p class="card-sub">Log at least 2 daily check-ins to visualize Mood, Fatigue, and Longest Sleep Stretch trends.</p>`;
      return;
    }

    const w = 560;
    const h = 210;
    const padL = 34;
    const padR = 16;
    const padT = 18;
    const padB = 34;
    const innerW = w - padL - padR;
    const innerH = h - padT - padB;

    const xFor = (i) => padL + (i * innerW) / (checkins.length - 1);
    const yFor = (val, max = 10) => padT + innerH - (Math.min(max, Math.max(0, val)) / max) * innerH;

    const linePath = (getter, max) =>
      checkins
        .map((c, i) => `${i === 0 ? "M" : "L"}${xFor(i).toFixed(1)},${yFor(getter(c), max).toFixed(1)}`)
        .join(" ");

    const moodPath = linePath((c) => c.moodScore || 5, 10);
    const fatiguePath = linePath((c) => c.fatigueScore || 5, 10);
    const sleepPath = linePath((c) => c.longestSleepStretchHours || 0, 10);

    const labels = checkins
      .map((c, i) => `<text x="${xFor(i).toFixed(1)}" y="${h - 10}" text-anchor="middle" font-size="10" fill="#5b6770">${esc((c.date || "").slice(5))}</text>`)
      .join("");

    wrap.innerHTML = `
      <svg viewBox="0 0 ${w} ${h}" width="100%" aria-label="Postpartum recovery trends">
        <line x1="${padL}" y1="${padT}" x2="${padL}" y2="${padT + innerH}" stroke="#d5cec4" />
        <line x1="${padL}" y1="${padT + innerH}" x2="${w - padR}" y2="${padT + innerH}" stroke="#d5cec4" />
        <line x1="${padL}" y1="${yFor(4, 10)}" x2="${w - padR}" y2="${yFor(4, 10)}" stroke="#e3ddd4" stroke-dasharray="4 4" />
        <path d="${moodPath}" fill="none" stroke="#2f5d50" stroke-width="2.6" />
        <path d="${fatiguePath}" fill="none" stroke="#c86d51" stroke-width="2.4" />
        <path d="${sleepPath}" fill="none" stroke="#3b82f6" stroke-width="2.2" stroke-dasharray="5 3" />
        ${checkins.map((c, i) => `<circle cx="${xFor(i).toFixed(1)}" cy="${yFor(c.moodScore, 10).toFixed(1)}" r="3.5" fill="#2f5d50" />`).join("")}
        ${labels}
      </svg>
      <div class="metric-chips">
        <span class="chip" style="border-color:#2f5d50;color:#2f5d50;">&#9679; Mood (1-10)</span>
        <span class="chip" style="border-color:#c86d51;color:#c86d51;">&#9679; Fatigue (1-10)</span>
        <span class="chip" style="border-color:#3b82f6;color:#2563eb;">--- Longest Sleep Block (hrs)</span>
      </div>
    `;
  }

  function renderMilestones() {
    const { timeline } = state.dashboard;
    $("#timeline-focus-tip").textContent = timeline.focusTip;
    $("#milestone-list").innerHTML = timeline.milestones
      .map(
        (m) => `
      <div class="milestone-item ${esc(m.status)}">
        <div class="milestone-top">
          <strong>${esc(m.window)} &mdash; ${esc(m.title)}</strong>
          <span class="status-tag ${esc(m.status)}">${esc(m.status)}</span>
        </div>
        <div style="font-size:0.83rem;color:#5b6770;">${esc(m.detail)}</div>
      </div>`
      )
      .join("");
  }

  function renderCheckinHistory() {
    const list = $("#checkin-history");
    const items = state.dashboard.checkins;
    if (items.length === 0) {
      list.innerHTML = `<p class="card-sub">No check-ins logged yet. Complete your first daily check-in on the left.</p>`;
      return;
    }
    list.innerHTML = items
      .map((c) => {
        const bp = c.bpSystolic && c.bpDiastolic ? `${c.bpSystolic}/${c.bpDiastolic} mmHg` : "BP not logged";
        const alertsHtml = (c.alerts || []).map(renderAlertHtml).join("");
        return `
        <article class="history-card">
          <div class="history-head">
            <strong>${esc(c.date)}</strong>
            <button type="button" class="btn-outline-sm" data-del-checkin="${esc(c.id)}">Remove</button>
          </div>
          <div class="metric-chips">
            <span class="chip">Mood ${esc(c.moodScore)}/10</span>
            <span class="chip">Anxiety ${esc(c.anxietyScore)}/10</span>
            <span class="chip">Fatigue ${esc(c.fatigueScore)}/10</span>
            <span class="chip">Pain ${esc(c.painScore)}/10 (${esc(c.painLocation)})</span>
            <span class="chip">Sleep ${esc(c.totalSleepHours)}h (max ${esc(c.longestSleepStretchHours)}h)</span>
            <span class="chip">Lochia: ${esc(c.lochiaStage)}</span>
            <span class="chip">${esc(bp)}</span>
          </div>
          ${c.notes ? `<p style="font-size:0.86rem;margin:0.35rem 0;">${esc(c.notes)}</p>` : ""}
          ${alertsHtml}
        </article>`;
      })
      .join("");
  }

  function renderEpdsForm() {
    const container = $("#epds-questions");
    container.innerHTML = EPDS_ITEMS.map((item, idx) => {
      const opts = item.options
        .map(
          (optText, optIdx) => `
        <label class="epds-opt">
          <input type="radio" name="epds_q_${idx}" value="${optIdx}" required />
          <span>${esc(optText)}</span>
        </label>`
        )
        .join("");
      return `
        <div class="epds-question ${item.safety ? "safety-item" : ""}">
          <div class="epds-q-title">${esc(item.q)}</div>
          <div class="epds-options">${opts}</div>
        </div>`;
    }).join("");
  }

  function updateEpdsProgress() {
    let answered = 0;
    for (let i = 0; i < 10; i++) {
      if (document.querySelector(`input[name="epds_q_${i}"]:checked`)) {
        answered++;
      }
    }
    $("#epds-progress").textContent = `${answered} / 10 answered`;
  }

  function renderEpdsHistory() {
    const latestEl = $("#epds-latest-result");
    const listEl = $("#epds-history-list");
    const items = state.dashboard.epdsHistory;
    if (items.length === 0) {
      latestEl.innerHTML = `<p class="card-sub">No EPDS screens saved yet. Complete the 10 questions on the left to calculate your score.</p>`;
      listEl.innerHTML = "";
      return;
    }

    const latest = items[0];
    const sev = latest.item10Alert ? "EMERGENCY" : latest.riskLevel === "HIGH" || latest.riskLevel === "MODERATE" ? "CALL_PROVIDER" : "SUPPORT_INSIGHT";
    latestEl.innerHTML = `
      <div class="alert-banner ${sev}">
        <strong>Latest Score: ${esc(latest.totalScore)} / 30 (${esc(latest.riskLevel)} RISK) &bull; Anxiety Subscale (EPDS-3A): ${esc(latest.anxietySubscale)} / 9</strong>
        <div>${esc(latest.summary)}</div>
        <div style="margin-top:0.4rem;">${esc(latest.recommendation)}</div>
        ${latest.item10Alert ? `<div style="margin-top:0.5rem;font-weight:700;">IMMEDIATE SUPPORT: Call/Text 988 or Postpartum Support International at 1-800-944-4773.</div>` : ""}
      </div>
    `;

    listEl.innerHTML = items
      .map(
        (e) => `
      <div class="history-card">
        <div class="history-head">
          <strong>${esc(e.date)} &mdash; Score ${esc(e.totalScore)}/30 (${esc(e.riskLevel)})</strong>
          <span class="chip">Anxiety 3A: ${esc(e.anxietySubscale)}/9</span>
        </div>
        ${e.notes ? `<p style="font-size:0.84rem;margin:0;">${esc(e.notes)}</p>` : ""}
      </div>`
      )
      .join("");
  }

  function renderTasks() {
    const list = $("#task-list");
    const tasks = state.dashboard.tasks;
    if (tasks.length === 0) {
      list.innerHTML = `<p class="card-sub">No support tasks yet. Add one above to share the load.</p>`;
      return;
    }
    list.innerHTML = tasks
      .map(
        (t) => `
      <div class="task-item ${t.done ? "done" : ""}">
        <label class="task-left">
          <input type="checkbox" data-toggle-task="${esc(t.id)}" ${t.done ? "checked" : ""} />
          <div>
            <div class="task-title"><strong>${esc(t.title)}</strong></div>
            <div class="task-meta">Owner: ${esc(t.owner)} &bull; ${esc(t.category)}</div>
          </div>
        </label>
        <button type="button" class="btn-outline-sm" data-del-task="${esc(t.id)}">Delete</button>
      </div>`
      )
      .join("");
  }

  function renderPartnerBriefing() {
    const { user, profile, timeline, tasks } = state.dashboard;
    const partner = profile.partnerName || "Support Partner";
    const openTasks = tasks.filter((t) => !t.done).slice(0, 4).map((t) => `- [ ] ${t.title}`).join("\n") || "- Check in on sleep & hydration";
    const liftingNote =
      profile.deliveryType === "cesarean"
        ? "Because this is C-section recovery, please handle ALL lifting heavier than the baby and watch the incision for spreading redness or drainage."
        : "Protect pelvic floor & core healing: handle heavy chores/lifting so rest is actually possible.";

    $("#partner-briefing").textContent =
`Hi ${partner} — here is how you can support ${user.name} right now (${timeline.phase}${timeline.hasDeliveryDate ? `, Day ${timeline.daysPostpartum}` : ""}):

1. PROTECT SLEEP (Highest Impact):
   Research shows continuous stretches under 3.5 hours drive postpartum depression and exhaustion. Covering one uninterrupted 4-5 hour block tonight is the #1 mood protector.

2. PHYSICAL RECOVERY SUPPORT:
   ${liftingNote}

3. CURRENT PRIORITY TASKS:
${openTasks}

4. RED FLAGS TO CALL A DOCTOR / 911 IMMEDIATELY:
   - Severe headache or vision changes (postpartum preeclampsia)
   - Chest pain or sudden shortness of breath
   - Soaking >1 pad/hour or golf-ball clots
   - Fever >= 100.4 F (38 C) or one-sided leg swelling/pain
   - Severe despair, panic, or thoughts of self-harm (Call/Text 988 or PSI 1-800-944-4773)`;
  }

  function renderResearchLibrary() {
    $("#research-library").innerHTML = RESEARCH_PAPERS.map(
      (p) => `
      <article class="research-item">
        <strong>${esc(p.title)}</strong>
        <div class="research-cite">${esc(p.cite)}</div>
        <p style="font-size:0.86rem;margin:0;">${esc(p.finding)}</p>
      </article>`
    ).join("");
  }

  function renderProviderReport() {
    const { user, profile, timeline, checkins, epdsHistory } = state.dashboard;
    const latestChk = checkins[0];
    const latestEpds = epdsHistory[0];
    const flaggedIssues = [];
    for (const c of checkins.slice(0, 7)) {
      if (c.urinaryLeakage) flaggedIssues.push("Urinary leakage");
      if (c.analIncontinence) flaggedIssues.push("Bowel/anal control difficulty");
      if (c.pelvicHeaviness) flaggedIssues.push("Pelvic heaviness");
      if (c.painfulIntercourse) flaggedIssues.push("Pain with intimacy");
      if (c.thyroidSigns) flaggedIssues.push("Possible thyroid signs (palpitations/temp shifts)");
      if (c.breastMastitisSigns) flaggedIssues.push("Breast redness/mastitis concern");
    }
    const uniqueIssues = [...new Set(flaggedIssues)];

    $("#provider-report").innerHTML = `
      <p><strong>Patient:</strong> ${esc(user.name)} &bull; <strong>Generated:</strong> ${new Date().toLocaleDateString()}</p>
      <p><strong>Stage:</strong> ${esc(timeline.phase)}${timeline.hasDeliveryDate ? ` (Day ${timeline.daysPostpartum}, Week ${timeline.weeksPostpartum})` : ""} &bull; <strong>Delivery:</strong> ${esc(formatDeliveryType(profile.deliveryType))} &bull; <strong>Feeding:</strong> ${esc(profile.feedingMethod || "unspecified")}</p>
      <hr style="border:0;border-top:1px solid var(--border);margin:0.75rem 0;" />
      <p><strong>Latest EPDS Mental Health Screen:</strong> ${latestEpds ? `${esc(latestEpds.totalScore)}/30 (${esc(latestEpds.riskLevel)}), EPDS-3A Anxiety: ${esc(latestEpds.anxietySubscale)}/9 on ${esc(latestEpds.date)}` : "Not yet completed"}</p>
      <p><strong>Latest Vitals &amp; Sleep:</strong> ${latestChk ? `BP ${latestChk.bpSystolic || "--"}/${latestChk.bpDiastolic || "--"} mmHg, Mood ${latestChk.moodScore}/10, Fatigue ${latestChk.fatigueScore}/10, Longest Sleep ${latestChk.longestSleepStretchHours}h, Lochia: ${esc(latestChk.lochiaStage)}` : "No check-ins yet"}</p>
      <p><strong>Symptoms Logged in Past 7 Check-Ins:</strong> ${uniqueIssues.length ? esc(uniqueIssues.join(", ")) : "None flagged"}</p>
      <p style="margin-top:0.7rem;"><strong>Suggested Questions for My Visit:</strong></p>
      <ul class="clean-list">
        <li>Based on my recovery and symptoms, would a Pelvic Floor Physical Therapy referral be helpful?</li>
        <li>Given my fatigue/mood pattern, should we check Ferritin/Iron, Vitamin D, or TSH/Free T4 (postpartum thyroiditis)?</li>
        <li>What is my follow-up schedule through Week 12 and beyond (per ACOG Fourth Trimester guidelines)?</li>
      </ul>
    `;
  }

  function formatDeliveryType(t) {
    return (
      {
        vaginal: "Vaginal",
        vaginal_tear: "Vaginal w/ Tear",
        cesarean: "Cesarean (C-section)",
        expecting: "Expecting / Prep"
      }[t] || t || "Unspecified"
    );
  }

  function toggleBreathing() {
    const btn = $("#breath-toggle-btn");
    const orb = $("#breath-orb");
    const status = $("#breath-status");
    if (state.breathTimer) {
      clearInterval(state.breathTimer);
      state.breathTimer = null;
      orb.className = "breath-orb";
      orb.textContent = "Breathe";
      status.textContent = "Paused. Resume anytime you need a reset.";
      btn.textContent = "Start Grounding Timer";
      return;
    }
    const phases = [
      { cls: "inhale", label: "Inhale", sec: 4, msg: "Inhale gently through your nose (4s)" },
      { cls: "hold", label: "Hold", sec: 7, msg: "Soften your shoulders & hold (7s)" },
      { cls: "exhale", label: "Exhale", sec: 8, msg: "Long, slow exhale through mouth (8s)" }
    ];
    let phaseIdx = 0;
    let remaining = phases[0].sec;
    const tick = () => {
      const p = phases[phaseIdx];
      orb.className = `breath-orb ${p.cls}`;
      orb.textContent = `${p.label} ${remaining}`;
      status.textContent = p.msg;
      remaining--;
      if (remaining < 0) {
        phaseIdx = (phaseIdx + 1) % phases.length;
        remaining = phases[phaseIdx].sec;
      }
    };
    tick();
    state.breathTimer = setInterval(tick, 1000);
    btn.textContent = "Stop Timer";
  }

  function bindEvents() {
    $$(".auth-tab").forEach((t) => t.addEventListener("click", () => switchAuthMode(t.dataset.authTab)));
    $$("[data-switch-auth]").forEach((b) => b.addEventListener("click", () => switchAuthMode(b.dataset.switchAuth)));

    $$(".toggle-pw").forEach((btn) => {
      btn.addEventListener("click", () => {
        const input = document.getElementById(btn.dataset.target);
        const show = input.type === "password";
        input.type = show ? "text" : "password";
        btn.textContent = show ? "Hide" : "Show";
      });
    });

    $("#signup-password").addEventListener("input", (e) => {
      const val = e.target.value;
      const el = $("#pw-strength");
      const ok = val.length >= 8 && /[A-Za-z]/.test(val) && /\d/.test(val);
      el.textContent = ok
        ? "Password strength: Strong (meets 8+ chars, letter + number)"
        : "Password strength: enter 8+ characters with a letter and number";
      el.classList.toggle("good", ok);
    });

    $("#login-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      showAuthAlert("");
      try {
        await api("/api/auth/login", {
          method: "POST",
          body: JSON.stringify({
            email: $("#login-email").value.trim(),
            password: $("#login-password").value
          })
        });
        await enterApp();
      } catch (err) {
        showAuthAlert(err.message);
      }
    });

    $("#demo-login-btn").addEventListener("click", async () => {
      showAuthAlert("");
      try {
        await api("/api/auth/login", {
          method: "POST",
          body: JSON.stringify({
            email: "maya@bloomcare.demo",
            password: "BloomDemo2026!"
          })
        });
        await enterApp();
      } catch (err) {
        showAuthAlert(err.message);
      }
    });

    $("#signup-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      showAuthAlert("");
      const pw = $("#signup-password").value;
      const confirm = $("#signup-confirm").value;
      if (pw !== confirm) {
        showAuthAlert("Passwords do not match.");
        return;
      }
      try {
        await api("/api/auth/signup", {
          method: "POST",
          body: JSON.stringify({
            name: $("#signup-name").value.trim(),
            email: $("#signup-email").value.trim(),
            password: pw,
            deliveryDate: $("#signup-delivery-date").value,
            deliveryType: $("#signup-delivery-type").value,
            feedingMethod: $("#signup-feeding").value,
            partnerName: $("#signup-partner").value.trim()
          })
        });
        await enterApp();
        showToast("Welcome to BloomCare! Your personalized postpartum space is ready.");
      } catch (err) {
        showAuthAlert(err.message);
      }
    });

    $("#logout-btn").addEventListener("click", async () => {
      await api("/api/auth/logout", { method: "POST" });
      state.user = null;
      state.dashboard = null;
      showAuthScreen();
      switchAuthMode("login");
    });

    $$(".nav-item").forEach((b) => b.addEventListener("click", () => switchAppTab(b.dataset.tab)));
    $$("[data-jump-tab]").forEach((b) => b.addEventListener("click", () => switchAppTab(b.dataset.jumpTab)));
    $("#mobile-menu-btn").addEventListener("click", () => $(".sidebar").classList.toggle("open"));

    $("#auth-urgent-btn").addEventListener("click", () => $("#urgent-modal").classList.remove("hidden"));
    $("#close-urgent-modal").addEventListener("click", () => $("#urgent-modal").classList.add("hidden"));

    $("#edit-profile-btn").addEventListener("click", () => {
      const p = state.dashboard.profile;
      $("#prof-delivery-date").value = p.deliveryDate || "";
      $("#prof-delivery-type").value = p.deliveryType || "vaginal";
      $("#prof-feeding").value = p.feedingMethod || "breastfeeding";
      $("#prof-baby").value = p.babyName || "";
      $("#prof-partner").value = p.partnerName || "";
      $("#prof-provider").value = p.careProvider || "";
      $("#profile-modal").classList.remove("hidden");
    });
    $("#close-profile-modal").addEventListener("click", () => $("#profile-modal").classList.add("hidden"));

    $("#profile-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      await api("/api/profile", {
        method: "PUT",
        body: JSON.stringify({
          deliveryDate: $("#prof-delivery-date").value,
          deliveryType: $("#prof-delivery-type").value,
          feedingMethod: $("#prof-feeding").value,
          babyName: $("#prof-baby").value.trim(),
          partnerName: $("#prof-partner").value.trim(),
          careProvider: $("#prof-provider").value.trim()
        })
      });
      $("#profile-modal").classList.add("hidden");
      await enterApp();
      showToast("Profile & WHO/ACOG timeline updated.");
    });

    // Range sliders live values
    ["mood", "anxiety", "fatigue", "pain"].forEach((k) => {
      $(`#chk-${k}`).addEventListener("input", (e) => {
        $(`#val-${k}`).textContent = e.target.value;
      });
    });

    $("#checkin-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const payload = {
        date: $("#chk-date").value,
        lochiaStage: $("#chk-lochia").value,
        moodScore: Number($("#chk-mood").value),
        anxietyScore: Number($("#chk-anxiety").value),
        fatigueScore: Number($("#chk-fatigue").value),
        painScore: Number($("#chk-pain").value),
        painLocation: $("#chk-pain-loc").value,
        totalSleepHours: Number($("#chk-sleep-total").value),
        longestSleepStretchHours: Number($("#chk-sleep-stretch").value),
        bpSystolic: $("#chk-bp-sys").value ? Number($("#chk-bp-sys").value) : null,
        bpDiastolic: $("#chk-bp-dia").value ? Number($("#chk-bp-dia").value) : null,
        temperatureF: $("#chk-temp").value ? Number($("#chk-temp").value) : null,
        urinaryLeakage: $("#chk-urinary").checked,
        analIncontinence: $("#chk-anal").checked,
        pelvicHeaviness: $("#chk-pelvic-heavy").checked,
        painfulIntercourse: $("#chk-dyspareunia").checked,
        breastMastitisSigns: $("#chk-mastitis").checked,
        thyroidSigns: $("#chk-thyroid").checked,
        heavyBleeding: $("#chk-bleeding").checked,
        severeHeadacheOrVisionChanges: $("#chk-headache").checked,
        chestPainOrShortnessOfBreath: $("#chk-chest").checked,
        unilateralLegSwellingOrPain: $("#chk-leg").checked,
        woundRednessOrDrainage: $("#chk-wound").checked,
        selfHarmOrPsychosisThoughts: $("#chk-selfharm").checked,
        notes: $("#chk-notes").value.trim()
      };
      const saved = await api("/api/checkins", { method: "POST", body: JSON.stringify(payload) });
      await enterApp();
      const alertCount = (saved.alerts || []).length;
      showToast(alertCount ? `Check-in saved with ${alertCount} clinical alert(s) to review.` : "Daily check-in saved!");
    });

    $("#checkin-history").addEventListener("click", async (e) => {
      const id = e.target.dataset.delCheckin;
      if (!id) return;
      await api(`/api/checkins/${encodeURIComponent(id)}`, { method: "DELETE" });
      await enterApp();
      showToast("Check-in removed.");
    });

    $("#epds-questions").addEventListener("change", updateEpdsProgress);
    $("#epds-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const optionIndices = [];
      for (let i = 0; i < 10; i++) {
        const checked = document.querySelector(`input[name="epds_q_${i}"]:checked`);
        if (!checked) {
          showToast(`Please answer question ${i + 1} before submitting.`);
          return;
        }
        optionIndices.push(Number(checked.value));
      }
      await api("/api/epds", {
        method: "POST",
        body: JSON.stringify({ optionIndices, notes: $("#epds-notes").value.trim() })
      });
      $("#epds-form").reset();
      updateEpdsProgress();
      await enterApp();
      showToast("EPDS screening calculated and saved.");
    });

    $("#triage-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const payload = {
        bpSystolic: $("#tri-sys").value ? Number($("#tri-sys").value) : null,
        bpDiastolic: $("#tri-dia").value ? Number($("#tri-dia").value) : null,
        temperatureF: $("#tri-temp").value ? Number($("#tri-temp").value) : null,
        chestPainOrShortnessOfBreath: $("#tri-chest").checked,
        heavyBleeding: $("#tri-bleeding").checked,
        severeHeadacheOrVisionChanges: $("#tri-headache").checked,
        unilateralLegSwellingOrPain: $("#tri-leg").checked,
        woundRednessOrDrainage: $("#tri-wound").checked,
        foulLochia: $("#tri-lochia").checked,
        breastMastitisSigns: $("#tri-mastitis").checked,
        selfHarmOrPsychosisThoughts: $("#tri-selfharm").checked
      };
      const res = await api("/api/triage", { method: "POST", body: JSON.stringify(payload) });
      const box = $("#triage-results");
      if (!res.alerts || res.alerts.length === 0) {
        box.innerHTML = `<div class="alert-banner SUPPORT_INSIGHT"><strong>No urgent ACOG warning flags triggered</strong><div>Continue routine monitoring and contact your care team anytime something feels off.</div></div>`;
      } else {
        box.innerHTML = res.alerts.map(renderAlertHtml).join("");
      }
    });

    $("#breath-toggle-btn").addEventListener("click", toggleBreathing);

    $("#task-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      await api("/api/tasks", {
        method: "POST",
        body: JSON.stringify({
          title: $("#task-title").value.trim(),
          owner: $("#task-owner").value.trim() || "Partner / Circle",
          category: $("#task-category").value
        })
      });
      $("#task-title").value = "";
      await enterApp();
      showToast("Support task added.");
    });

    $("#task-list").addEventListener("change", async (e) => {
      const id = e.target.dataset.toggleTask;
      if (!id) return;
      await api(`/api/tasks/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify({ done: e.target.checked })
      });
      await enterApp();
    });

    $("#task-list").addEventListener("click", async (e) => {
      const id = e.target.dataset.delTask;
      if (!id) return;
      await api(`/api/tasks/${encodeURIComponent(id)}`, { method: "DELETE" });
      await enterApp();
    });

    $("#copy-partner-btn").addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText($("#partner-briefing").textContent);
        showToast("Partner briefing copied to clipboard!");
      } catch {
        showToast("Select and copy the briefing text below.");
      }
    });

    $("#print-report-btn").addEventListener("click", () => window.print());
  }

  document.addEventListener("DOMContentLoaded", init);
})();
