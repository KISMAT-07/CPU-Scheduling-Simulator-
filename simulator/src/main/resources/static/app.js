const CUSTOM_POLICY_STORAGE_KEY = "research-scheduler-custom-policies";

const state = {
  algorithms: [],
  customPolicies: [],
  customPolicyModes: [],
  customPolicyRules: {},
  presets: [],
  processes: [],
  selectedAlgorithms: ["fcfs", "srtf", "rr", "hrrn"],
  lastReport: null,
};

function $(id) {
  return document.getElementById(id);
}

function slugify(value) {
  return String(value)
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

function createShortLabel(name) {
  const initials = String(name)
    .trim()
    .split(/\s+/)
    .map((part) => part[0])
    .join("")
    .toUpperCase();

  if (initials.length >= 2 && initials.length <= 8) {
    return initials;
  }

  return String(name)
    .replace(/[^A-Za-z0-9]/g, "")
    .slice(0, 8)
    .toUpperCase();
}

function prettifyRule(rule) {
  const labels = {
    fifo: "FIFO Order",
    burst: "Shortest Burst",
    priority: "Highest Priority",
    deadline: "Earliest Deadline",
    "response-ratio": "Highest Response Ratio",
    remaining: "Shortest Remaining Time",
  };

  return labels[rule] || rule;
}

function buildCustomSummary(mode, rule, quantum) {
  if (mode === "round-robin") {
    return `Custom round-robin policy with quantum ${quantum}.`;
  }

  const modeLabel = mode === "preemptive" ? "preemptive" : "non-preemptive";
  return `Custom ${modeLabel} policy using ${prettifyRule(rule).toLowerCase()}.`;
}

function createCustomPolicyMetadata({ id, name, mode, rule, quantum }) {
  const resolvedId = slugify(id || name);
  const resolvedQuantum =
    mode === "round-robin" ? Number(quantum || 2) : null;

  return {
    id: resolvedId,
    shortLabel: createShortLabel(name),
    name,
    category: "Custom",
    summary: buildCustomSummary(mode, rule, resolvedQuantum),
    supportsQuantum: mode === "round-robin",
    supportsPriority: rule === "priority",
    isCustom: true,
    customConfig: {
      mode,
      rule,
      quantum: resolvedQuantum,
    },
  };
}

function serializeCustomPolicies() {
  return state.customPolicies.map((policy) => ({
    id: policy.id,
    name: policy.name,
    mode: policy.customConfig.mode,
    rule: policy.customConfig.rule,
    quantum: policy.customConfig.quantum,
  }));
}

function persistCustomPolicies() {
  localStorage.setItem(
    CUSTOM_POLICY_STORAGE_KEY,
    JSON.stringify(serializeCustomPolicies())
  );
}

function loadPersistedCustomPolicies() {
  try {
    const raw = localStorage.getItem(CUSTOM_POLICY_STORAGE_KEY);
    if (!raw) {
      return [];
    }

    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) {
      return [];
    }

    return parsed
      .filter((policy) => policy && policy.name && policy.mode && policy.rule)
      .map(createCustomPolicyMetadata);
  } catch (error) {
    return [];
  }
}

function getAllAlgorithms() {
  return [...state.algorithms, ...state.customPolicies];
}

function compareProcesses(a, b) {
  return a.arrival - b.arrival || a.pid - b.pid;
}

function cloneProcess(process) {
  return {
    pid: Number(process.pid),
    arrival: Number(process.arrival ?? process.at),
    burst: Number(process.burst ?? process.bt),
    priority: Number(process.priority ?? 3),
    deadline:
      process.deadline === null || process.deadline === undefined || process.deadline === ""
        ? null
        : Number(process.deadline),
  };
}

function setStatus(message, type = "") {
  const banner = $("statusBanner");
  banner.className = `status-banner ${type}`.trim();
  banner.textContent = message;
}

function updateHeroCounts() {
  $("algorithmCount").textContent = getAllAlgorithms().length;
  $("presetCount").textContent = state.presets.length;
  $("processCountHero").textContent = `${state.processes.length} proc`;
  $("processCountBadge").textContent = `${state.processes.length} process${state.processes.length === 1 ? "" : "es"}`;
}

function updatePresetDescription() {
  const preset = state.presets.find((entry) => entry.id === $("presetSelect").value);
  $("presetDescription").textContent = preset
    ? preset.description
    : "Choose a preset to load a curated workload.";
}

function renderPresetOptions() {
  $("presetSelect").innerHTML = state.presets
    .map((preset) => `<option value="${preset.id}">${preset.label}</option>`)
    .join("");
  updatePresetDescription();
}

function getSelectedAlgorithms() {
  return Array.from(document.querySelectorAll('#algorithmGrid input[type="checkbox"]:checked')).map(
    (input) => input.value
  );
}

function syncAlgorithmCards() {
  document.querySelectorAll(".algorithm-option").forEach((card) => {
    const input = card.querySelector("input");
    card.classList.toggle("selected", input.checked);
  });
  state.selectedAlgorithms = getSelectedAlgorithms();
}

function renderAlgorithmOptions() {
  const selected = new Set(state.selectedAlgorithms);
  const allAlgorithms = getAllAlgorithms();

  $("algorithmGrid").innerHTML = allAlgorithms
    .map((algorithm) => {
      const tags = [
        algorithm.category,
        algorithm.supportsQuantum ? "Quantum" : null,
        algorithm.supportsPriority ? "Priority" : null,
        algorithm.isCustom ? "User Added" : null,
      ]
        .filter(Boolean)
        .map((tag) => `<span class="tag">${tag}</span>`)
        .join("");

      return `
        <div class="algorithm-option ${selected.has(algorithm.id) ? "selected" : ""}">
          <label for="algo-${algorithm.id}">
            <input
              id="algo-${algorithm.id}"
              type="checkbox"
              value="${algorithm.id}"
              ${selected.has(algorithm.id) ? "checked" : ""}
            >
            <strong>${algorithm.shortLabel} - ${algorithm.name}</strong>
            <small>${algorithm.summary}</small>
            <div class="tag-row">${tags}</div>
          </label>
        </div>
      `;
    })
    .join("");

  document
    .querySelectorAll('#algorithmGrid input[type="checkbox"]')
    .forEach((input) => input.addEventListener("change", syncAlgorithmCards));

  updateHeroCounts();
}

function renderCustomPolicyList() {
  const container = $("customPolicyList");

  if (state.customPolicies.length === 0) {
    container.innerHTML = '<div class="empty-state inline-empty">No custom policies added yet.</div>';
    updateHeroCounts();
    return;
  }

  container.innerHTML = state.customPolicies
    .map(
      (policy) => `
        <div class="custom-policy-item">
          <div class="panel-heading">
            <div>
              <strong>${policy.shortLabel} - ${policy.name}</strong>
              <div class="tag-row">
                <span class="tag">${policy.customConfig.mode}</span>
                <span class="tag">${prettifyRule(policy.customConfig.rule)}</span>
                ${
                  policy.customConfig.quantum
                    ? `<span class="tag">Quantum ${policy.customConfig.quantum}</span>`
                    : ""
                }
              </div>
            </div>
            <button type="button" class="link-button" data-policy-id="${policy.id}">Remove</button>
          </div>
          <p>${policy.summary}</p>
        </div>
      `
    )
    .join("");

  container.querySelectorAll("[data-policy-id]").forEach((button) => {
    button.addEventListener("click", () => removeCustomPolicy(button.dataset.policyId));
  });

  updateHeroCounts();
}

function renderProcessTable() {
  const body = $("processTableBody");

  if (state.processes.length === 0) {
    body.innerHTML = '<tr><td colspan="6" class="empty-state">Load a preset or add a process to begin.</td></tr>';
    updateHeroCounts();
    return;
  }

  body.innerHTML = state.processes
    .map(
      (process) => `
        <tr>
          <td>P${process.pid}</td>
          <td>${process.arrival}</td>
          <td>${process.burst}</td>
          <td>${process.priority}</td>
          <td>${process.deadline === null ? "None" : process.deadline}</td>
          <td><button type="button" class="link-button" data-pid="${process.pid}">Remove</button></td>
        </tr>
      `
    )
    .join("");

  body.querySelectorAll("[data-pid]").forEach((button) => {
    button.addEventListener("click", () => {
      const pid = Number(button.dataset.pid);
      state.processes = state.processes.filter((process) => process.pid !== pid);
      clearReport();
      renderProcessTable();
      setStatus(`Removed P${pid} from the workload.`);
    });
  });

  updateHeroCounts();
}

function resetManualForm() {
  $("pidInput").value = "";
  $("arrivalInput").value = "";
  $("burstInput").value = "";
  $("priorityInput").value = "";
  $("deadlineInput").value = "";
}

function resetPolicyForm() {
  $("policyNameInput").value = "";
  $("policyQuantumInput").value = "2";
}

function renderSummaryCards(report) {
  if (!report) {
    $("summaryCards").innerHTML = `
      <div class="summary-card"><span>Workload Size</span><strong>-</strong></div>
      <div class="summary-card"><span>Composite Leader</span><strong>-</strong></div>
      <div class="summary-card"><span>Best Response</span><strong>-</strong></div>
      <div class="summary-card"><span>Best Fairness</span><strong>-</strong></div>
    `;
    $("headline").textContent = "Run one or more policies to generate a comparative report.";
    return;
  }

  const leader = report.comparative.ranking[0];

  $("summaryCards").innerHTML = `
    <div class="summary-card">
      <span>Workload Size</span>
      <strong>${report.workloadSummary.processCount} processes</strong>
    </div>
    <div class="summary-card">
      <span>Composite Leader</span>
      <strong>${leader.label} (${leader.score})</strong>
    </div>
    <div class="summary-card">
      <span>Best Response</span>
      <strong>${report.comparative.bestByMetric.response}</strong>
    </div>
    <div class="summary-card">
      <span>Best Fairness</span>
      <strong>${report.comparative.bestByMetric.fairness}</strong>
    </div>
  `;

  $("headline").textContent = report.comparative.headline;
}

function renderRankingTable(report) {
  const body = $("rankingTableBody");

  if (!report) {
    body.innerHTML = '<tr><td colspan="3" class="empty-state">Ranking will appear after simulation.</td></tr>';
    return;
  }

  body.innerHTML = report.comparative.ranking
    .map(
      (entry, index) => `
        <tr>
          <td>#${index + 1}</td>
          <td>${entry.label}</td>
          <td>${entry.score}</td>
        </tr>
      `
    )
    .join("");
}

function buildTimelineHtml(timeline) {
  return timeline
    .map(
      (segment) => `
        <div class="timeline-segment ${segment.type}" style="flex-grow:${Math.max(segment.duration, 1)};">
          <strong>${segment.label}</strong>
          <span>${segment.start}-${segment.end}</span>
        </div>
      `
    )
    .join("");
}

function buildResultsTableHtml(results) {
  return `
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>PID</th>
            <th>Wait</th>
            <th>Response</th>
            <th>Turnaround</th>
            <th>Completion</th>
            <th>Slack</th>
          </tr>
        </thead>
        <tbody>
          ${results
            .map(
              (process) => `
                <tr>
                  <td>P${process.pid}</td>
                  <td>${process.waiting}</td>
                  <td>${process.response}</td>
                  <td>${process.turnaround}</td>
                  <td>${process.completion}</td>
                  <td>${process.slack === null ? "N/A" : process.slack}</td>
                </tr>
              `
            )
            .join("")}
        </tbody>
      </table>
    </div>
  `;
}

function renderSimulationCards(report) {
  const container = $("simulationCards");

  if (!report) {
    container.innerHTML = `
      <article class="panel panel-empty">
        <h2>No simulation results yet</h2>
        <p>Choose a workload, select one or more algorithms, and run the experiment.</p>
      </article>
    `;
    return;
  }

  const rankingMap = new Map(
    report.comparative.ranking.map((entry) => [entry.id, entry.score])
  );

  container.innerHTML = report.simulations
    .map((simulation) => {
      const badges = [
        report.comparative.bestByMetric.turnaround === simulation.shortLabel
          ? "Best Turnaround"
          : null,
        report.comparative.bestByMetric.response === simulation.shortLabel
          ? "Best Response"
          : null,
        report.comparative.bestByMetric.fairness === simulation.shortLabel
          ? "Best Fairness"
          : null,
        report.comparative.bestByMetric.deadlines === simulation.shortLabel
          ? "Best Deadline Record"
          : null,
      ]
        .filter(Boolean)
        .map((badge) => `<span class="tag">${badge}</span>`)
        .join("");

      return `
        <article class="panel simulation-card">
          <div class="simulation-header">
            <div class="simulation-title">
              <p class="kicker">${simulation.category}</p>
              <h2>${simulation.shortLabel} - ${simulation.label}</h2>
              <p class="subheading">${simulation.summary}</p>
            </div>
            <div class="score-pill">Composite Score ${rankingMap.get(simulation.id) ?? 100}</div>
          </div>
          <div class="tag-row">
            <span class="tag">Quantum ${simulation.settings.quantum}</span>
            <span class="tag">Context Cost ${simulation.settings.contextSwitch}</span>
            ${badges}
          </div>
          <div class="metric-grid">
            <div class="metric-card"><span>Avg Waiting</span><strong>${simulation.metrics.avgWaiting}</strong></div>
            <div class="metric-card"><span>Avg Turnaround</span><strong>${simulation.metrics.avgTurnaround}</strong></div>
            <div class="metric-card"><span>Avg Response</span><strong>${simulation.metrics.avgResponse}</strong></div>
            <div class="metric-card"><span>Fairness</span><strong>${simulation.metrics.fairnessIndex}</strong></div>
            <div class="metric-card"><span>CPU Utilization</span><strong>${simulation.metrics.cpuUtilization}%</strong></div>
            <div class="metric-card"><span>Throughput</span><strong>${simulation.metrics.throughput}</strong></div>
            <div class="metric-card"><span>Context Switches</span><strong>${simulation.metrics.contextSwitches}</strong></div>
            <div class="metric-card"><span>Deadline Misses</span><strong>${simulation.metrics.deadlineMisses}</strong></div>
          </div>
          <div>
            <p class="kicker">Timeline</p>
            <div class="timeline-track">${buildTimelineHtml(simulation.timeline)}</div>
          </div>
          <div>
            <p class="kicker">Per-Process Results</p>
            ${buildResultsTableHtml(simulation.results)}
          </div>
          <div>
            <p class="kicker">Research Notes</p>
            <ul class="insight-list">
              ${simulation.insights.map((insight) => `<li>${insight}</li>`).join("")}
            </ul>
          </div>
        </article>
      `;
    })
    .join("");
}

function renderReport(report) {
  renderSummaryCards(report);
  renderRankingTable(report);
  renderSimulationCards(report);
}

function clearReport() {
  state.lastReport = null;
  renderReport(null);
}

function loadProcesses(processes, sourceLabel) {
  state.processes = processes.map(cloneProcess).sort(compareProcesses);
  clearReport();
  renderProcessTable();
  setStatus(`${sourceLabel} loaded. Configure policies and run the experiment.`, "success");
}

function loadSelectedPreset() {
  const preset = state.presets.find((entry) => entry.id === $("presetSelect").value);
  if (!preset) {
    setStatus("Choose a preset before loading.", "error");
    return;
  }

  loadProcesses(preset.processes, preset.label);
}

function randInt(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

function buildDeadline(arrival, burst, mode) {
  if (mode === "none") {
    return null;
  }

  if (mode === "tight") {
    return arrival + burst + randInt(1, 3);
  }

  return arrival + burst + randInt(4, 9);
}

function generateSyntheticWorkload() {
  const count = Number($("syntheticCount").value);
  const spread = Number($("syntheticSpread").value);
  const pattern = $("syntheticPattern").value;
  const deadlineMode = $("deadlineMode").value;

  if (!Number.isFinite(count) || count < 3 || count > 20) {
    setStatus("Synthetic generation needs a process count between 3 and 20.", "error");
    return;
  }

  if (!Number.isFinite(spread) || spread < 2) {
    setStatus("Arrival spread must be at least 2.", "error");
    return;
  }

  const workload = [];

  for (let pid = 1; pid <= count; pid += 1) {
    let arrival;
    let burst;

    if (pattern === "bursty") {
      const centers = [0, Math.floor(spread * 0.3), Math.floor(spread * 0.65)];
      const center = centers[randInt(0, centers.length - 1)];
      arrival = Math.max(0, Math.min(spread, center + randInt(-1, 2)));
      burst = randInt(1, 8);
    } else if (pattern === "heavy-tail") {
      arrival = randInt(0, spread);
      burst = Math.random() < 0.72 ? randInt(1, 4) : randInt(8, 15);
    } else {
      arrival = randInt(0, spread);
      burst = randInt(1, 9);
    }

    const priority = randInt(1, 5);
    const deadline = buildDeadline(arrival, burst, deadlineMode);

    workload.push({
      pid,
      arrival,
      burst,
      priority,
      deadline,
    });
  }

  loadProcesses(workload, `Synthetic ${pattern} workload`);
}

function addProcess() {
  const pid = Number($("pidInput").value);
  const arrival = Number($("arrivalInput").value);
  const burst = Number($("burstInput").value);
  const priority = Number($("priorityInput").value || 3);
  const deadlineRaw = $("deadlineInput").value.trim();
  const deadline = deadlineRaw === "" ? null : Number(deadlineRaw);

  if (!Number.isInteger(pid) || pid <= 0) {
    setStatus("PID must be a positive integer.", "error");
    return;
  }

  if (state.processes.some((process) => process.pid === pid)) {
    setStatus(`P${pid} already exists. Use a unique PID.`, "error");
    return;
  }

  if (!Number.isFinite(arrival) || arrival < 0) {
    setStatus("Arrival time must be 0 or greater.", "error");
    return;
  }

  if (!Number.isFinite(burst) || burst <= 0) {
    setStatus("Burst time must be greater than 0.", "error");
    return;
  }

  if (!Number.isFinite(priority) || priority <= 0) {
    setStatus("Priority must be a positive value.", "error");
    return;
  }

  if (deadline !== null && (!Number.isFinite(deadline) || deadline < arrival)) {
    setStatus("Deadline must be blank or greater than or equal to arrival time.", "error");
    return;
  }

  state.processes.push({ pid, arrival, burst, priority, deadline });
  state.processes.sort(compareProcesses);
  clearReport();
  renderProcessTable();
  resetManualForm();
  setStatus(`P${pid} added to the workload.`, "success");
}

function renderPolicyModeOptions() {
  $("policyModeInput").innerHTML = state.customPolicyModes
    .map((mode) => `<option value="${mode.id}">${mode.label}</option>`)
    .join("");
}

function updatePolicyRuleOptions() {
  const mode = $("policyModeInput").value || "non-preemptive";
  const rules = state.customPolicyRules[mode] || [];

  $("policyRuleInput").innerHTML = rules
    .map((rule) => `<option value="${rule.id}">${prettifyRule(rule.id)}</option>`)
    .join("");

  const showQuantum = mode === "round-robin";
  $("policyQuantumWrap").classList.toggle("hidden", !showQuantum);

  const descriptions = {
    "non-preemptive": "Runs a chosen job to completion before selecting the next one.",
    preemptive: "Re-evaluates the ready queue continuously and can interrupt the running job.",
    "round-robin": "Cycles through ready jobs using a user-defined time quantum.",
  };

  $("policyHelpText").textContent = descriptions[mode];
}

function addCustomPolicy() {
  const name = $("policyNameInput").value.trim();
  const mode = $("policyModeInput").value;
  const rule = $("policyRuleInput").value;
  const quantum = Number($("policyQuantumInput").value || 2);

  if (!name) {
    setStatus("Custom policies need a name.", "error");
    return;
  }

  const id = slugify(name);
  const existingIds = new Set(getAllAlgorithms().map((algorithm) => algorithm.id));
  if (existingIds.has(id)) {
    setStatus("A policy with that name already exists. Choose a different name.", "error");
    return;
  }

  if (mode === "round-robin" && (!Number.isFinite(quantum) || quantum <= 0)) {
    setStatus("Custom round-robin policies need a quantum greater than 0.", "error");
    return;
  }

  const policy = createCustomPolicyMetadata({
    id,
    name,
    mode,
    rule,
    quantum,
  });

  state.customPolicies.push(policy);
  state.selectedAlgorithms = [...new Set([...state.selectedAlgorithms, policy.id])];
  persistCustomPolicies();
  renderCustomPolicyList();
  renderAlgorithmOptions();
  clearReport();
  resetPolicyForm();
  updatePolicyRuleOptions();
  setStatus(`${policy.name} added to the policy library.`, "success");
}

function removeCustomPolicy(policyId) {
  const policy = state.customPolicies.find((entry) => entry.id === policyId);
  state.customPolicies = state.customPolicies.filter((entry) => entry.id !== policyId);
  state.selectedAlgorithms = state.selectedAlgorithms.filter((id) => id !== policyId);
  persistCustomPolicies();
  renderCustomPolicyList();
  renderAlgorithmOptions();
  clearReport();
  setStatus(`${policy ? policy.name : "Custom policy"} removed.`);
}

async function runSimulation() {
  const selectedAlgorithms = getSelectedAlgorithms();
  const quantum = Number($("quantumInput").value);
  const contextSwitch = Number($("contextSwitchInput").value);

  if (state.processes.length === 0) {
    setStatus("Add or generate a workload before running the experiment.", "error");
    return;
  }

  if (selectedAlgorithms.length === 0) {
    setStatus("Select at least one scheduling policy.", "error");
    return;
  }

  if (!Number.isFinite(quantum) || quantum <= 0) {
    setStatus("Quantum must be greater than 0.", "error");
    return;
  }

  if (!Number.isFinite(contextSwitch) || contextSwitch < 0) {
    setStatus("Context switch cost must be 0 or greater.", "error");
    return;
  }

  setStatus("Running simulation across the selected policies...");

  try {
    const response = await fetch("/api/simulate", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        processes: state.processes,
        algorithms: selectedAlgorithms,
        customPolicies: serializeCustomPolicies(),
        settings: {
          quantum,
          contextSwitch,
        },
      }),
    });

    const report = await response.json();
    if (!response.ok) {
      throw new Error(report.error || "Simulation failed.");
    }

    state.lastReport = report;
    renderReport(report);
    setStatus(
      `Completed ${report.simulations.length} simulation run(s). Composite leader: ${report.comparative.ranking[0].label}.`,
      "success"
    );
  } catch (error) {
    setStatus(error.message || "Unable to run the simulation.", "error");
  }
}

function exportReport() {
  if (!state.lastReport) {
    setStatus("Run a simulation before exporting a report.", "error");
    return;
  }

  const blob = new Blob([JSON.stringify(state.lastReport, null, 2)], {
    type: "application/json",
  });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = "research-scheduling-report.json";
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);

  setStatus("Research report exported as JSON.", "success");
}

function clearWorkload() {
  state.processes = [];
  clearReport();
  renderProcessTable();
  setStatus("Workload cleared.");
}

async function init() {
  try {
    const response = await fetch("/api/config");
    const config = await response.json();

    state.algorithms = config.algorithms;
    state.customPolicyModes = config.customPolicyModes || [];
    state.customPolicyRules = config.customPolicyRules || {};
    state.customPolicies = loadPersistedCustomPolicies();
    state.presets = config.presets;

    renderPresetOptions();
    renderPolicyModeOptions();
    updatePolicyRuleOptions();
    renderCustomPolicyList();
    renderAlgorithmOptions();
    renderProcessTable();
    updateHeroCounts();
    renderReport(null);

    if (state.presets.length > 0) {
      $("presetSelect").value = state.presets[0].id;
      updatePresetDescription();
      loadSelectedPreset();
    }
  } catch (error) {
    setStatus("Unable to load application configuration.", "error");
  }

  $("presetSelect").addEventListener("change", updatePresetDescription);
  $("loadPresetButton").addEventListener("click", loadSelectedPreset);
  $("generateButton").addEventListener("click", generateSyntheticWorkload);
  $("addProcessButton").addEventListener("click", addProcess);
  $("policyModeInput").addEventListener("change", updatePolicyRuleOptions);
  $("addPolicyButton").addEventListener("click", addCustomPolicy);
  $("runButton").addEventListener("click", runSimulation);
  $("exportButton").addEventListener("click", exportReport);
  $("clearWorkloadButton").addEventListener("click", clearWorkload);
  $("selectAllButton").addEventListener("click", () => {
    state.selectedAlgorithms = getAllAlgorithms().map((algorithm) => algorithm.id);
    renderAlgorithmOptions();
    syncAlgorithmCards();
    setStatus("All algorithms selected.");
  });
}

document.addEventListener("DOMContentLoaded", init);
