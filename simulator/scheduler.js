const ALGORITHMS = [
  {
    id: "fcfs",
    shortLabel: "FCFS",
    name: "First Come, First Served",
    category: "Baseline",
    summary: "A low-overhead FIFO baseline that exposes convoy effects on mixed workloads.",
    supportsQuantum: false,
    supportsPriority: false,
  },
  {
    id: "sjf",
    shortLabel: "SJF",
    name: "Shortest Job First",
    category: "Batch",
    summary: "A non-preemptive shortest-burst policy that minimizes average turnaround on burst-aware jobs.",
    supportsQuantum: false,
    supportsPriority: false,
  },
  {
    id: "srtf",
    shortLabel: "SRTF",
    name: "Shortest Remaining Time First",
    category: "Preemptive",
    summary: "A preemptive shortest-remaining-time policy optimized for responsiveness under burst imbalance.",
    supportsQuantum: false,
    supportsPriority: false,
  },
  {
    id: "rr",
    shortLabel: "RR",
    name: "Round Robin",
    category: "Interactive",
    summary: "A time-sliced policy that improves fairness and response time for interactive workloads.",
    supportsQuantum: true,
    supportsPriority: false,
  },
  {
    id: "priority",
    shortLabel: "Priority-NP",
    name: "Priority Scheduling (Non-Preemptive)",
    category: "Priority",
    summary: "A non-preemptive priority policy for service differentiation and soft real-time experiments.",
    supportsQuantum: false,
    supportsPriority: true,
  },
  {
    id: "priority-preemptive",
    shortLabel: "Priority-P",
    name: "Priority Scheduling (Preemptive)",
    category: "Priority",
    summary: "A preemptive priority policy that favors urgent work but can increase starvation pressure.",
    supportsQuantum: false,
    supportsPriority: true,
  },
  {
    id: "hrrn",
    shortLabel: "HRRN",
    name: "Highest Response Ratio Next",
    category: "Adaptive",
    summary: "A response-ratio policy that balances short-job preference with starvation resistance.",
    supportsQuantum: false,
    supportsPriority: false,
  },
];

const PRESETS = [
  {
    id: "interactive-mix",
    label: "Interactive Mix",
    description: "Short UI-like requests mixed with medium CPU work and soft deadlines.",
    processes: [
      { pid: 1, arrival: 0, burst: 4, priority: 2, deadline: 9 },
      { pid: 2, arrival: 1, burst: 2, priority: 1, deadline: 6 },
      { pid: 3, arrival: 2, burst: 6, priority: 3, deadline: 14 },
      { pid: 4, arrival: 4, burst: 3, priority: 2, deadline: 11 },
      { pid: 5, arrival: 6, burst: 2, priority: 1, deadline: 10 },
    ],
  },
  {
    id: "batch-wave",
    label: "Batch Wave",
    description: "Longer analytics-style jobs with staggered arrivals and fewer deadline constraints.",
    processes: [
      { pid: 1, arrival: 0, burst: 9, priority: 3, deadline: 20 },
      { pid: 2, arrival: 1, burst: 4, priority: 2, deadline: 13 },
      { pid: 3, arrival: 3, burst: 7, priority: 4, deadline: 18 },
      { pid: 4, arrival: 5, burst: 5, priority: 2, deadline: 16 },
      { pid: 5, arrival: 6, burst: 3, priority: 1, deadline: 12 },
    ],
  },
  {
    id: "starvation-stress",
    label: "Starvation Stress",
    description: "One long job arrives early while many short jobs stream in later.",
    processes: [
      { pid: 1, arrival: 0, burst: 14, priority: 4, deadline: 28 },
      { pid: 2, arrival: 1, burst: 2, priority: 1, deadline: 6 },
      { pid: 3, arrival: 2, burst: 1, priority: 1, deadline: 5 },
      { pid: 4, arrival: 3, burst: 2, priority: 2, deadline: 8 },
      { pid: 5, arrival: 4, burst: 1, priority: 1, deadline: 7 },
      { pid: 6, arrival: 6, burst: 3, priority: 2, deadline: 12 },
    ],
  },
  {
    id: "priority-pressure",
    label: "Priority Pressure",
    description: "A priority-heavy workload designed to highlight urgency, preemption, and deadline behavior.",
    processes: [
      { pid: 1, arrival: 0, burst: 7, priority: 4, deadline: 18 },
      { pid: 2, arrival: 1, burst: 5, priority: 3, deadline: 14 },
      { pid: 3, arrival: 2, burst: 2, priority: 1, deadline: 7 },
      { pid: 4, arrival: 3, burst: 4, priority: 2, deadline: 11 },
      { pid: 5, arrival: 5, burst: 1, priority: 1, deadline: 8 },
    ],
  },
];

const CUSTOM_RULES = {
  "non-preemptive": ["fifo", "burst", "priority", "deadline", "response-ratio"],
  preemptive: ["remaining", "priority", "deadline"],
  "round-robin": ["fifo"],
};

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

function formatRuleLabel(rule) {
  const labels = {
    fifo: "FIFO order",
    burst: "shortest burst",
    priority: "highest priority",
    deadline: "earliest deadline",
    "response-ratio": "highest response ratio",
    remaining: "shortest remaining time",
  };

  return labels[rule] || rule;
}

function buildCustomSummary(mode, rule, quantum) {
  if (mode === "round-robin") {
    return `A custom round-robin policy with quantum ${quantum} for user-defined time slicing experiments.`;
  }

  const modeLabel =
    mode === "preemptive" ? "preemptive" : "non-preemptive";
  return `A custom ${modeLabel} policy that selects work using ${formatRuleLabel(rule)}.`;
}

function normalizeCustomPolicies(rawPolicies) {
  if (!Array.isArray(rawPolicies) || rawPolicies.length === 0) {
    return [];
  }

  const seenIds = new Set();

  return rawPolicies.map((rawPolicy, index) => {
    const name = String(rawPolicy.name || rawPolicy.label || "").trim();
    const mode = String(rawPolicy.mode || "").toLowerCase();
    const rule = String(rawPolicy.rule || "").toLowerCase();
    const id = slugify(rawPolicy.id || name) || `custom-policy-${index + 1}`;
    const quantum = Number(rawPolicy.quantum ?? 2);

    if (!name) {
      throw new Error("Each custom policy needs a name.");
    }

    if (!CUSTOM_RULES[mode]) {
      throw new Error(`Custom policy "${name}" has an unsupported mode.`);
    }

    if (!CUSTOM_RULES[mode].includes(rule)) {
      throw new Error(`Custom policy "${name}" has an unsupported selection rule.`);
    }

    if (mode === "round-robin" && (!Number.isFinite(quantum) || quantum <= 0)) {
      throw new Error(`Custom round-robin policy "${name}" needs a quantum greater than 0.`);
    }

    if (seenIds.has(id)) {
      throw new Error(`Custom policy ID "${id}" is duplicated.`);
    }
    seenIds.add(id);

    return {
      id,
      shortLabel: createShortLabel(name),
      name,
      category: "Custom",
      summary: buildCustomSummary(mode, rule, quantum),
      supportsQuantum: mode === "round-robin",
      supportsPriority: rule === "priority",
      isCustom: true,
      customConfig: {
        mode,
        rule,
        quantum: mode === "round-robin" ? quantum : null,
      },
    };
  });
}

function round(value, digits = 2) {
  return Number(value.toFixed(digits));
}

function compareByArrivalThenPid(a, b) {
  return a.arrival - b.arrival || a.pid - b.pid;
}

function normalizeProcesses(rawProcesses) {
  if (!Array.isArray(rawProcesses) || rawProcesses.length === 0) {
    throw new Error("Add at least one process before running the simulation.");
  }

  const seen = new Set();

  return rawProcesses.map((rawProcess, index) => {
    const pid = Number(rawProcess.pid ?? index + 1);
    const arrival = Number(rawProcess.arrival ?? rawProcess.at);
    const burst = Number(rawProcess.burst ?? rawProcess.bt);
    const priority = Number(rawProcess.priority ?? 3);
    const deadlineValue = rawProcess.deadline === "" ? null : rawProcess.deadline;
    const deadline =
      deadlineValue === undefined || deadlineValue === null
        ? null
        : Number(deadlineValue);

    if (!Number.isInteger(pid) || pid <= 0) {
      throw new Error("Each process needs a positive integer PID.");
    }

    if (seen.has(pid)) {
      throw new Error(`Process ID ${pid} is duplicated. Use unique PIDs.`);
    }
    seen.add(pid);

    if (!Number.isFinite(arrival) || arrival < 0) {
      throw new Error(`Process P${pid} must have an arrival time of 0 or greater.`);
    }

    if (!Number.isFinite(burst) || burst <= 0) {
      throw new Error(`Process P${pid} must have a burst time greater than 0.`);
    }

    if (!Number.isFinite(priority) || priority <= 0) {
      throw new Error(`Process P${pid} must have a positive priority value.`);
    }

    if (deadline !== null && (!Number.isFinite(deadline) || deadline < arrival)) {
      throw new Error(`Process P${pid} must have a deadline that is greater than or equal to its arrival time.`);
    }

    return {
      pid,
      arrival,
      burst,
      priority,
      deadline,
    };
  });
}

function cloneProcesses(processes) {
  return processes.map((process) => ({
    ...process,
    remaining: process.burst,
    startTime: null,
    completion: null,
    response: null,
    waiting: 0,
    turnaround: 0,
    normalizedTurnaround: 0,
  }));
}

function appendSegment(timeline, segment) {
  if (segment.end <= segment.start) {
    return;
  }

  const last = timeline[timeline.length - 1];
  if (
    last &&
    last.label === segment.label &&
    last.type === segment.type &&
    last.end === segment.start
  ) {
    last.end = segment.end;
    last.duration = last.end - last.start;
    return;
  }

  timeline.push({
    ...segment,
    duration: segment.end - segment.start,
  });
}

function addIdleSegment(timeline, start, end) {
  appendSegment(timeline, {
    label: "Idle",
    type: "idle",
    start,
    end,
  });
}

function addContextSegment(timeline, start, end) {
  appendSegment(timeline, {
    label: "Context Switch",
    type: "context",
    start,
    end,
  });
}

function markFirstStart(process, time) {
  if (process.startTime === null) {
    process.startTime = time;
    process.response = time - process.arrival;
  }
}

function finalizeProcess(process, completionTime) {
  process.remaining = 0;
  process.completion = completionTime;
  process.turnaround = process.completion - process.arrival;
  process.waiting = process.turnaround - process.burst;
  process.normalizedTurnaround = round(process.turnaround / process.burst, 3);
}

function getNextArrival(processes) {
  const pendingArrivals = processes
    .filter((process) => process.remaining > 0)
    .map((process) => process.arrival);

  return pendingArrivals.length > 0 ? Math.min(...pendingArrivals) : null;
}

function buildWorkloadSummary(processes) {
  const arrivals = processes.map((process) => process.arrival);
  const bursts = processes.map((process) => process.burst);
  const priorities = processes.map((process) => process.priority);
  const deadlines = processes.filter((process) => process.deadline !== null);

  return {
    processCount: processes.length,
    totalBurst: bursts.reduce((sum, burst) => sum + burst, 0),
    averageBurst: round(bursts.reduce((sum, burst) => sum + burst, 0) / bursts.length),
    arrivalWindow: Math.max(...arrivals) - Math.min(...arrivals),
    priorityRange: {
      min: Math.min(...priorities),
      max: Math.max(...priorities),
    },
    deadlineCount: deadlines.length,
  };
}

function buildMetrics(processes, timeline, contextSwitches) {
  const totalBurst = processes.reduce((sum, process) => sum + process.burst, 0);
  const averageWaiting =
    processes.reduce((sum, process) => sum + process.waiting, 0) / processes.length;
  const averageTurnaround =
    processes.reduce((sum, process) => sum + process.turnaround, 0) / processes.length;
  const averageResponse =
    processes.reduce((sum, process) => sum + process.response, 0) / processes.length;
  const averageNormalizedTurnaround =
    processes.reduce((sum, process) => sum + process.normalizedTurnaround, 0) / processes.length;
  const waitingVariance =
    processes.reduce((sum, process) => sum + (process.waiting - averageWaiting) ** 2, 0) /
    processes.length;
  const completionTimes = processes.map((process) => process.completion);
  const timelineStart = timeline.length > 0 ? timeline[0].start : Math.min(...processes.map((process) => process.arrival));
  const timelineEnd = timeline.length > 0 ? timeline[timeline.length - 1].end : Math.max(...completionTimes);
  const makespan = Math.max(timelineEnd - timelineStart, 1);
  const throughput = processes.length / makespan;
  const cpuUtilization = (totalBurst / makespan) * 100;

  const fairnessSamples = processes.map((process) => 1 / Math.max(process.normalizedTurnaround, 0.001));
  const fairnessIndex =
    (fairnessSamples.reduce((sum, sample) => sum + sample, 0) ** 2) /
    (processes.length * fairnessSamples.reduce((sum, sample) => sum + sample ** 2, 0));

  const deadlineMisses = processes.filter(
    (process) => process.deadline !== null && process.completion > process.deadline
  ).length;
  const deadlineTracked = processes.filter((process) => process.deadline !== null).length;
  const deadlineMissRate =
    deadlineTracked === 0 ? 0 : (deadlineMisses / deadlineTracked) * 100;

  return {
    avgWaiting: round(averageWaiting),
    avgTurnaround: round(averageTurnaround),
    avgResponse: round(averageResponse),
    avgNormalizedTurnaround: round(averageNormalizedTurnaround, 3),
    waitingStdDev: round(Math.sqrt(waitingVariance)),
    throughput: round(throughput, 3),
    cpuUtilization: round(cpuUtilization),
    makespan,
    contextSwitches,
    fairnessIndex: round(fairnessIndex, 3),
    deadlineMisses,
    deadlineMissRate: round(deadlineMissRate),
  };
}

function finalizeSimulation(metadata, processes, timeline, contextSwitches, settings) {
  const results = [...processes]
    .sort((a, b) => a.pid - b.pid)
    .map((process) => ({
      pid: process.pid,
      arrival: process.arrival,
      burst: process.burst,
      priority: process.priority,
      deadline: process.deadline,
      waiting: process.waiting,
      turnaround: process.turnaround,
      response: process.response,
      completion: process.completion,
      normalizedTurnaround: process.normalizedTurnaround,
      slack:
        process.deadline === null ? null : round(process.deadline - process.completion),
    }));

  return {
    id: metadata.id,
    shortLabel: metadata.shortLabel,
    label: metadata.name,
    category: metadata.category,
    summary: metadata.summary,
    settings: {
      quantum: settings.quantum,
      contextSwitch: settings.contextSwitch,
    },
    metrics: buildMetrics(results, timeline, contextSwitches),
    timeline,
    results,
  };
}

function applyContextSwitchIfNeeded(timeline, state, previousPid, nextPid) {
  if (
    state.contextSwitch > 0 &&
    previousPid !== null &&
    nextPid !== null &&
    previousPid !== nextPid
  ) {
    addContextSegment(timeline, state.time, state.time + state.contextSwitch);
    state.time += state.contextSwitch;
    state.contextSwitches += 1;
  }
}

function compareByRule(rule, time = 0) {
  if (rule === "fifo") {
    return compareByArrivalThenPid;
  }

  if (rule === "burst") {
    return (a, b) => a.burst - b.burst || compareByArrivalThenPid(a, b);
  }

  if (rule === "remaining") {
    return (a, b) => a.remaining - b.remaining || compareByArrivalThenPid(a, b);
  }

  if (rule === "priority") {
    return (a, b) => a.priority - b.priority || compareByArrivalThenPid(a, b);
  }

  if (rule === "deadline") {
    return (a, b) =>
      (a.deadline ?? Number.POSITIVE_INFINITY) -
        (b.deadline ?? Number.POSITIVE_INFINITY) ||
      compareByArrivalThenPid(a, b);
  }

  if (rule === "response-ratio") {
    return (a, b) => {
      const ratioA = (time - a.arrival + a.burst) / a.burst;
      const ratioB = (time - b.arrival + b.burst) / b.burst;
      return ratioB - ratioA || compareByArrivalThenPid(a, b);
    };
  }

  return compareByArrivalThenPid;
}

function pickReadyProcess(ready, comparator, activePid = null) {
  const sorted = [...ready].sort(comparator);
  const preferred = sorted[0];

  if (activePid === null) {
    return preferred;
  }

  const active = sorted.find((process) => process.pid === activePid);
  if (active && comparator(active, preferred) === 0) {
    return active;
  }

  return preferred;
}

function simulateCustomNonPreemptive(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let previousPid = null;

  while (completed < processes.length) {
    const comparator = compareByRule(metadata.customConfig.rule, state.time);
    const ready = processes
      .filter((process) => process.remaining > 0 && process.arrival <= state.time)
      .sort(comparator);

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    const current = ready[0];
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + current.burst,
    });
    state.time += current.burst;
    finalizeProcess(current, state.time);
    completed += 1;
    previousPid = current.pid;
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, {
    quantum: metadata.customConfig.quantum ?? settings.quantum,
    contextSwitch: settings.contextSwitch,
  });
}

function simulateCustomPreemptive(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let activePid = null;

  while (completed < processes.length) {
    const comparator = compareByRule(metadata.customConfig.rule, state.time);
    const ready = processes.filter(
      (process) => process.remaining > 0 && process.arrival <= state.time
    );

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        activePid = null;
      }
      continue;
    }

    const current = pickReadyProcess(ready, comparator, activePid);

    if (activePid !== null && activePid !== current.pid) {
      applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
      activePid = null;
      continue;
    }

    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + 1,
    });
    state.time += 1;
    current.remaining -= 1;
    activePid = current.pid;

    if (current.remaining === 0) {
      finalizeProcess(current, state.time);
      completed += 1;
    }
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, {
    quantum: metadata.customConfig.quantum ?? settings.quantum,
    contextSwitch: settings.contextSwitch,
  });
}

function simulateCustomRoundRobin(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses).sort(compareByArrivalThenPid);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  const queue = [];
  const quantum = metadata.customConfig.quantum;
  let index = 0;
  let completed = 0;
  let previousPid = null;

  while (completed < processes.length) {
    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    if (queue.length === 0) {
      const nextArrival = index < processes.length ? processes[index].arrival : null;
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    const current = queue.shift();
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);

    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    const runFor = Math.min(current.remaining, quantum);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + runFor,
    });
    state.time += runFor;
    current.remaining -= runFor;
    previousPid = current.pid;

    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    if (current.remaining > 0) {
      queue.push(current);
    } else {
      finalizeProcess(current, state.time);
      completed += 1;
    }
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, {
    quantum,
    contextSwitch: settings.contextSwitch,
  });
}

function simulateFcfs(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses).sort(compareByArrivalThenPid);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let previousPid = null;

  for (const process of processes) {
    if (state.time < process.arrival) {
      addIdleSegment(timeline, state.time, process.arrival);
      state.time = process.arrival;
      previousPid = null;
    }

    applyContextSwitchIfNeeded(timeline, state, previousPid, process.pid);
    markFirstStart(process, state.time);
    appendSegment(timeline, {
      label: `P${process.pid}`,
      type: "process",
      start: state.time,
      end: state.time + process.burst,
    });
    state.time += process.burst;
    finalizeProcess(process, state.time);
    previousPid = process.pid;
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulateSjf(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let previousPid = null;

  while (completed < processes.length) {
    const ready = processes
      .filter((process) => process.remaining > 0 && process.arrival <= state.time)
      .sort((a, b) => a.burst - b.burst || compareByArrivalThenPid(a, b));

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    const current = ready[0];
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + current.burst,
    });
    state.time += current.burst;
    finalizeProcess(current, state.time);
    completed += 1;
    previousPid = current.pid;
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulateHrrn(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let previousPid = null;

  while (completed < processes.length) {
    const ready = processes.filter(
      (process) => process.remaining > 0 && process.arrival <= state.time
    );

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    ready.sort((a, b) => {
      const ratioA = (state.time - a.arrival + a.burst) / a.burst;
      const ratioB = (state.time - b.arrival + b.burst) / b.burst;
      return ratioB - ratioA || compareByArrivalThenPid(a, b);
    });

    const current = ready[0];
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + current.burst,
    });
    state.time += current.burst;
    finalizeProcess(current, state.time);
    completed += 1;
    previousPid = current.pid;
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulatePriorityNonPreemptive(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let previousPid = null;

  while (completed < processes.length) {
    const ready = processes
      .filter((process) => process.remaining > 0 && process.arrival <= state.time)
      .sort((a, b) => a.priority - b.priority || compareByArrivalThenPid(a, b));

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    const current = ready[0];
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + current.burst,
    });
    state.time += current.burst;
    finalizeProcess(current, state.time);
    completed += 1;
    previousPid = current.pid;
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulateRoundRobin(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses).sort(compareByArrivalThenPid);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  const queue = [];
  let index = 0;
  let completed = 0;
  let previousPid = null;

  if (!Number.isFinite(settings.quantum) || settings.quantum <= 0) {
    throw new Error("Round Robin requires a quantum greater than 0.");
  }

  while (completed < processes.length) {
    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    if (queue.length === 0) {
      const nextArrival = index < processes.length ? processes[index].arrival : null;
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        previousPid = null;
      }
      continue;
    }

    const current = queue.shift();
    applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);

    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    const runFor = Math.min(current.remaining, settings.quantum);
    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + runFor,
    });
    state.time += runFor;
    current.remaining -= runFor;
    previousPid = current.pid;

    while (index < processes.length && processes[index].arrival <= state.time) {
      queue.push(processes[index]);
      index += 1;
    }

    if (current.remaining > 0) {
      queue.push(current);
    } else {
      finalizeProcess(current, state.time);
      completed += 1;
    }
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulateSrtf(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let activePid = null;

  while (completed < processes.length) {
    const ready = processes
      .filter((process) => process.remaining > 0 && process.arrival <= state.time)
      .sort((a, b) => a.remaining - b.remaining || compareByArrivalThenPid(a, b));

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        activePid = null;
      }
      continue;
    }

    let current = ready[0];
    const activeProcess = ready.find((process) => process.pid === activePid);
    if (activeProcess && activeProcess.remaining === current.remaining) {
      current = activeProcess;
    } else if (activePid !== null && activePid !== current.pid) {
      applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
      activePid = null;
      continue;
    }

    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + 1,
    });
    state.time += 1;
    current.remaining -= 1;
    activePid = current.pid;

    if (current.remaining === 0) {
      finalizeProcess(current, state.time);
      completed += 1;
    }
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

function simulatePriorityPreemptive(rawProcesses, settings, metadata) {
  const processes = cloneProcesses(rawProcesses);
  const timeline = [];
  const state = {
    time: 0,
    contextSwitch: settings.contextSwitch,
    contextSwitches: 0,
  };
  let completed = 0;
  let activePid = null;

  while (completed < processes.length) {
    const ready = processes
      .filter((process) => process.remaining > 0 && process.arrival <= state.time)
      .sort(
        (a, b) =>
          a.priority - b.priority ||
          a.remaining - b.remaining ||
          compareByArrivalThenPid(a, b)
      );

    if (ready.length === 0) {
      const nextArrival = getNextArrival(processes);
      if (nextArrival !== null && nextArrival > state.time) {
        addIdleSegment(timeline, state.time, nextArrival);
        state.time = nextArrival;
        activePid = null;
      }
      continue;
    }

    let current = ready[0];
    const activeProcess = ready.find((process) => process.pid === activePid);
    if (activeProcess && activeProcess.priority === current.priority) {
      current = activeProcess;
    } else if (activePid !== null && activePid !== current.pid) {
      applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
      activePid = null;
      continue;
    }

    markFirstStart(current, state.time);
    appendSegment(timeline, {
      label: `P${current.pid}`,
      type: "process",
      start: state.time,
      end: state.time + 1,
    });
    state.time += 1;
    current.remaining -= 1;
    activePid = current.pid;

    if (current.remaining === 0) {
      finalizeProcess(current, state.time);
      completed += 1;
    }
  }

  return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
}

const RUNNERS = {
  fcfs: simulateFcfs,
  sjf: simulateSjf,
  srtf: simulateSrtf,
  rr: simulateRoundRobin,
  priority: simulatePriorityNonPreemptive,
  "priority-preemptive": simulatePriorityPreemptive,
  hrrn: simulateHrrn,
};

function scoreSimulations(simulations) {
  if (simulations.length === 1) {
    return simulations.map((simulation) => ({
      id: simulation.id,
      label: simulation.shortLabel,
      score: 100,
    }));
  }

  const scoreModel = [
    { key: "avgTurnaround", weight: 0.26, better: "low" },
    { key: "avgWaiting", weight: 0.2, better: "low" },
    { key: "avgResponse", weight: 0.18, better: "low" },
    { key: "deadlineMissRate", weight: 0.14, better: "low" },
    { key: "contextSwitches", weight: 0.07, better: "low" },
    { key: "fairnessIndex", weight: 0.09, better: "high" },
    { key: "cpuUtilization", weight: 0.06, better: "high" },
  ];

  return simulations
    .map((simulation) => {
      let total = 0;

      for (const model of scoreModel) {
        const values = simulations.map((candidate) => candidate.metrics[model.key]);
        const min = Math.min(...values);
        const max = Math.max(...values);

        if (max === min) {
          total += model.weight;
          continue;
        }

        const value = simulation.metrics[model.key];
        const normalized =
          model.better === "low"
            ? (max - value) / (max - min)
            : (value - min) / (max - min);

        total += normalized * model.weight;
      }

      return {
        id: simulation.id,
        label: simulation.shortLabel,
        score: round(total * 100),
      };
    })
    .sort((a, b) => b.score - a.score || a.label.localeCompare(b.label));
}

function pickBestByMetric(simulations, key, better = "low") {
  const sorted = [...simulations].sort((a, b) => {
    const delta = a.metrics[key] - b.metrics[key];
    return better === "low"
      ? delta || a.shortLabel.localeCompare(b.shortLabel)
      : -delta || a.shortLabel.localeCompare(b.shortLabel);
  });

  return sorted[0];
}

function buildComparativeAnalysis(simulations) {
  const ranking = scoreSimulations(simulations);
  const bestTurnaround = pickBestByMetric(simulations, "avgTurnaround", "low");
  const bestResponse = pickBestByMetric(simulations, "avgResponse", "low");
  const bestFairness = pickBestByMetric(simulations, "fairnessIndex", "high");
  const bestDeadline = pickBestByMetric(simulations, "deadlineMissRate", "low");

  return {
    ranking,
    bestByMetric: {
      turnaround: bestTurnaround.shortLabel,
      response: bestResponse.shortLabel,
      fairness: bestFairness.shortLabel,
      deadlines: bestDeadline.shortLabel,
    },
    headline: `${ranking[0].label} produced the strongest composite score on this workload, while ${bestResponse.shortLabel} led response time and ${bestFairness.shortLabel} showed the best fairness balance.`,
  };
}

function buildInsights(simulation, comparative) {
  const insights = [];

  if (comparative.bestByMetric.turnaround === simulation.shortLabel) {
    insights.push("This algorithm delivered the best average turnaround time among the selected policies.");
  }

  if (comparative.bestByMetric.response === simulation.shortLabel) {
    insights.push("It also led the response-time metric, which is valuable for interactive or latency-sensitive workloads.");
  }

  if (comparative.bestByMetric.fairness === simulation.shortLabel) {
    insights.push("Its fairness index was the strongest in the comparison, meaning slowdown was distributed more evenly across jobs.");
  }

  if (simulation.metrics.deadlineMisses === 0) {
    insights.push("All tracked deadlines were met in this run.");
  } else {
    insights.push(`${simulation.metrics.deadlineMisses} deadline miss(es) occurred, which signals weaker suitability for deadline-constrained workloads.`);
  }

  if (simulation.metrics.contextSwitches > 0) {
    insights.push(`The scheduler performed ${simulation.metrics.contextSwitches} context switch(es), showing the cost of preemption or time slicing on this workload.`);
  } else {
    insights.push("No context-switch overhead was recorded, which keeps scheduler cost low but can reduce responsiveness.");
  }

  return insights.slice(0, 4);
}

function getAlgorithmMetadata(ids) {
  if (!ids || ids.length === 0) {
    return ALGORITHMS;
  }

  return ALGORITHMS.filter((algorithm) => ids.includes(algorithm.id));
}

function getRunnerForAlgorithm(algorithmId, customPolicyMap) {
  if (RUNNERS[algorithmId]) {
    return RUNNERS[algorithmId];
  }

  const customPolicy = customPolicyMap.get(algorithmId);
  if (!customPolicy) {
    return null;
  }

  if (customPolicy.customConfig.mode === "non-preemptive") {
    return simulateCustomNonPreemptive;
  }

  if (customPolicy.customConfig.mode === "preemptive") {
    return simulateCustomPreemptive;
  }

  if (customPolicy.customConfig.mode === "round-robin") {
    return simulateCustomRoundRobin;
  }

  return null;
}

function simulateWorkload(
  rawProcesses,
  requestedAlgorithms,
  rawSettings = {},
  rawCustomPolicies = []
) {
  const processes = normalizeProcesses(rawProcesses).sort(compareByArrivalThenPid);
  const customPolicies = normalizeCustomPolicies(rawCustomPolicies);
  const availableAlgorithms = [...ALGORITHMS, ...customPolicies];
  const customPolicyMap = new Map(customPolicies.map((policy) => [policy.id, policy]));
  const selectedAlgorithmIds =
    requestedAlgorithms && requestedAlgorithms.length > 0
      ? requestedAlgorithms
      : availableAlgorithms.map((algorithm) => algorithm.id);

  const invalidAlgorithm = selectedAlgorithmIds.find(
    (id) => !RUNNERS[id] && !customPolicyMap.has(id)
  );
  if (invalidAlgorithm) {
    throw new Error(`Unsupported algorithm: ${invalidAlgorithm}`);
  }

  const settings = {
    quantum: Number(rawSettings.quantum ?? 2),
    contextSwitch: Number(rawSettings.contextSwitch ?? 0),
  };

  if (!Number.isFinite(settings.contextSwitch) || settings.contextSwitch < 0) {
    throw new Error("Context switch cost must be 0 or greater.");
  }

  const simulations = selectedAlgorithmIds.map((algorithmId) => {
    const metadata = availableAlgorithms.find((algorithm) => algorithm.id === algorithmId);
    const runner = getRunnerForAlgorithm(algorithmId, customPolicyMap);
    return runner(processes, settings, metadata);
  });

  const comparative = buildComparativeAnalysis(simulations);
  const enrichedSimulations = simulations.map((simulation) => ({
    ...simulation,
    insights: buildInsights(simulation, comparative),
  }));

  return {
    settings,
    workloadSummary: buildWorkloadSummary(processes),
    simulations: enrichedSimulations,
    comparative,
  };
}

module.exports = {
  ALGORITHMS,
  CUSTOM_RULES,
  PRESETS,
  getAlgorithmMetadata,
  normalizeProcesses,
  normalizeCustomPolicies,
  simulateWorkload,
};
