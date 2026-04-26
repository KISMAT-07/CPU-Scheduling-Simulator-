package com.college.cpuscheduler;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class SchedulerEngine {
  private static final List<AlgorithmMetadata> ALGORITHMS = buildAlgorithms();
  private static final Map<String, List<String>> CUSTOM_RULES = buildCustomRules();
  private static final List<Map<String, Object>> CUSTOM_POLICY_MODES = buildCustomPolicyModes();
  private static final List<Map<String, Object>> PRESETS = buildPresets();
  private static final Map<String, Runner> RUNNERS = buildRunners();

  private SchedulerEngine() {
  }

  static Map<String, Object> buildConfigResponse() {
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("algorithms", toAlgorithmConfigList(ALGORITHMS));
    response.put("customPolicyModes", CUSTOM_POLICY_MODES);

    Map<String, Object> customPolicyRules = new LinkedHashMap<>();
    for (Map.Entry<String, List<String>> entry : CUSTOM_RULES.entrySet()) {
      List<Map<String, Object>> rules = new ArrayList<>();
      for (String rule : entry.getValue()) {
        rules.add(mapOf("id", rule, "label", rule));
      }
      customPolicyRules.put(entry.getKey(), rules);
    }
    response.put("customPolicyRules", customPolicyRules);
    response.put("presets", PRESETS);
    return response;
  }

  static Map<String, Object> simulateRequest(Map<String, Object> request) {
    SimulationReport report = simulateWorkload(
      extractObjectList(request, "processes"),
      extractAlgorithmIds(request),
      extractObjectMap(request, "settings"),
      extractObjectList(request, "customPolicies")
    );
    return report.toMap();
  }

  static Map<String, Object> simulateLegacyRun(Map<String, Object> request) {
    List<String> algorithms = new ArrayList<>();
    Object algorithmValue = request.get("algorithm");
    algorithms.add(algorithmValue == null ? "fcfs" : String.valueOf(algorithmValue));

    Map<String, Object> settings = new LinkedHashMap<>();
    settings.put("quantum", request.get("quantum"));
    settings.put("contextSwitch", request.get("contextSwitch"));

    SimulationReport report = simulateWorkload(
      extractObjectList(request, "processes"),
      algorithms,
      settings,
      extractObjectList(request, "customPolicies")
    );

    Simulation simulation = report.simulations.get(0);
    List<String> gantt = new ArrayList<>();
    for (Segment segment : simulation.timeline) {
      gantt.add(segment.label + " (" + segment.start + "-" + segment.end + ")");
    }

    return mapOf(
      "algorithm", simulation.shortLabel,
      "metrics", simulation.metrics,
      "results", simulation.results,
      "gantt", gantt,
      "insights", simulation.insights
    );
  }

  private static List<String> extractAlgorithmIds(Map<String, Object> request) {
    if (request.containsKey("algorithms")) {
      return toStringList(JsonUtil.asList(
        request.get("algorithms"),
        "Algorithms must be provided as an array."
      ));
    }

    if (request.containsKey("algorithm")) {
      List<String> single = new ArrayList<>();
      single.add(String.valueOf(request.get("algorithm")));
      return single;
    }

    return null;
  }

  private static List<Object> extractObjectList(Map<String, Object> request, String key) {
    Object value = request.get(key);
    if (value == null) {
      return new ArrayList<>();
    }
    return JsonUtil.asList(value, key + " must be an array.");
  }

  private static Map<String, Object> extractObjectMap(Map<String, Object> request, String key) {
    Object value = request.get(key);
    if (value == null) {
      return new LinkedHashMap<>();
    }
    return JsonUtil.asMap(value, key + " must be an object.");
  }

  private static List<Map<String, Object>> toAlgorithmConfigList(List<AlgorithmMetadata> algorithms) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (AlgorithmMetadata algorithm : algorithms) {
      items.add(algorithm.toConfigMap());
    }
    return items;
  }

  private static SimulationReport simulateWorkload(
    List<Object> rawProcesses,
    List<String> requestedAlgorithms,
    Map<String, Object> rawSettings,
    List<Object> rawCustomPolicies
  ) {
    List<ProcessData> processes = normalizeProcesses(rawProcesses);
    processes.sort(SchedulerEngine::compareByArrivalThenPid);

    List<AlgorithmMetadata> customPolicies = normalizeCustomPolicies(rawCustomPolicies);
    Map<String, AlgorithmMetadata> availableAlgorithms = new LinkedHashMap<>();
    for (AlgorithmMetadata algorithm : ALGORITHMS) {
      availableAlgorithms.put(algorithm.id, algorithm);
    }
    for (AlgorithmMetadata algorithm : customPolicies) {
      availableAlgorithms.put(algorithm.id, algorithm);
    }

    List<String> selectedAlgorithmIds = requestedAlgorithms == null || requestedAlgorithms.isEmpty()
      ? new ArrayList<>(availableAlgorithms.keySet())
      : requestedAlgorithms;

    for (String algorithmId : selectedAlgorithmIds) {
      if (!availableAlgorithms.containsKey(algorithmId)) {
        throw new IllegalArgumentException("Unsupported algorithm: " + algorithmId);
      }
    }

    Settings settings = new Settings(
      rawSettings.containsKey("quantum") && rawSettings.get("quantum") != null
        ? toInt(rawSettings.get("quantum"), "Quantum must be a whole number.")
        : 2,
      rawSettings.containsKey("contextSwitch") && rawSettings.get("contextSwitch") != null
        ? toInt(rawSettings.get("contextSwitch"), "Context switch cost must be a whole number.")
        : 0
    );

    if (settings.contextSwitch < 0) {
      throw new IllegalArgumentException("Context switch cost must be 0 or greater.");
    }

    Map<String, AlgorithmMetadata> customPolicyMap = new HashMap<>();
    for (AlgorithmMetadata policy : customPolicies) {
      customPolicyMap.put(policy.id, policy);
    }

    List<Simulation> simulations = new ArrayList<>();
    for (String algorithmId : selectedAlgorithmIds) {
      AlgorithmMetadata metadata = availableAlgorithms.get(algorithmId);
      Runner runner = getRunnerForAlgorithm(algorithmId, customPolicyMap);
      simulations.add(runner.run(processes, settings, metadata));
    }

    ComparativeAnalysis comparative = buildComparativeAnalysis(simulations);
    for (Simulation simulation : simulations) {
      simulation.insights = buildInsights(simulation, comparative);
    }

    return new SimulationReport(
      settings,
      buildWorkloadSummary(processes),
      simulations,
      comparative
    );
  }

  private static Runner getRunnerForAlgorithm(String algorithmId, Map<String, AlgorithmMetadata> customPolicyMap) {
    Runner runner = RUNNERS.get(algorithmId);
    if (runner != null) {
      return runner;
    }

    AlgorithmMetadata customPolicy = customPolicyMap.get(algorithmId);
    if (customPolicy == null) {
      throw new IllegalArgumentException("Unsupported algorithm: " + algorithmId);
    }

    if ("non-preemptive".equals(customPolicy.customConfig.mode)) {
      return SchedulerEngine::simulateCustomNonPreemptive;
    }

    if ("preemptive".equals(customPolicy.customConfig.mode)) {
      return SchedulerEngine::simulateCustomPreemptive;
    }

    if ("round-robin".equals(customPolicy.customConfig.mode)) {
      return SchedulerEngine::simulateCustomRoundRobin;
    }

    throw new IllegalArgumentException("Unsupported custom policy mode.");
  }

  private static List<ProcessData> normalizeProcesses(List<Object> rawProcesses) {
    if (rawProcesses == null || rawProcesses.isEmpty()) {
      throw new IllegalArgumentException("Add at least one process before running the simulation.");
    }

    Set<Integer> seenPids = new HashSet<>();
    List<ProcessData> processes = new ArrayList<>();

    for (int index = 0; index < rawProcesses.size(); index += 1) {
      Map<String, Object> rawProcess = JsonUtil.asMap(
        rawProcesses.get(index),
        "Each process must be an object."
      );

      Object arrivalValue = rawProcess.containsKey("arrival") ? rawProcess.get("arrival") : rawProcess.get("at");
      Object burstValue = rawProcess.containsKey("burst") ? rawProcess.get("burst") : rawProcess.get("bt");
      Object deadlineValue = rawProcess.get("deadline");

      int pid = rawProcess.containsKey("pid")
        ? toInt(rawProcess.get("pid"), "Each process needs a positive integer PID.")
        : index + 1;
      int arrival = toInt(arrivalValue, "Each process must have an arrival time of 0 or greater.");
      int burst = toInt(burstValue, "Each process must have a burst time greater than 0.");
      int priority = rawProcess.containsKey("priority")
        ? toInt(rawProcess.get("priority"), "Each process must have a positive priority value.")
        : 3;
      Integer deadline = toNullableInt(deadlineValue, "Each process must have a valid deadline.");

      if (pid <= 0) {
        throw new IllegalArgumentException("Each process needs a positive integer PID.");
      }

      if (seenPids.contains(pid)) {
        throw new IllegalArgumentException("Process ID " + pid + " is duplicated. Use unique PIDs.");
      }
      seenPids.add(pid);

      if (arrival < 0) {
        throw new IllegalArgumentException("Process P" + pid + " must have an arrival time of 0 or greater.");
      }

      if (burst <= 0) {
        throw new IllegalArgumentException("Process P" + pid + " must have a burst time greater than 0.");
      }

      if (priority <= 0) {
        throw new IllegalArgumentException("Process P" + pid + " must have a positive priority value.");
      }

      if (deadline != null && deadline < arrival) {
        throw new IllegalArgumentException(
          "Process P" + pid + " must have a deadline that is greater than or equal to its arrival time."
        );
      }

      processes.add(new ProcessData(pid, arrival, burst, priority, deadline));
    }

    return processes;
  }

  private static List<AlgorithmMetadata> normalizeCustomPolicies(List<Object> rawPolicies) {
    List<AlgorithmMetadata> policies = new ArrayList<>();
    if (rawPolicies == null || rawPolicies.isEmpty()) {
      return policies;
    }

    Set<String> seenIds = new HashSet<>();

    for (int index = 0; index < rawPolicies.size(); index += 1) {
      Map<String, Object> rawPolicy = JsonUtil.asMap(
        rawPolicies.get(index),
        "Each custom policy must be an object."
      );

      String name = trimToEmpty(rawPolicy.get("name"));
      String mode = trimToEmpty(rawPolicy.get("mode")).toLowerCase(Locale.ROOT);
      String rule = trimToEmpty(rawPolicy.get("rule")).toLowerCase(Locale.ROOT);
      String id = slugify(rawPolicy.containsKey("id") ? String.valueOf(rawPolicy.get("id")) : name);
      if (id.isEmpty()) {
        id = "custom-policy-" + (index + 1);
      }

      int quantum = rawPolicy.containsKey("quantum") && rawPolicy.get("quantum") != null
        ? toInt(rawPolicy.get("quantum"), "Custom quantum must be a whole number.")
        : 2;

      if (name.isEmpty()) {
        throw new IllegalArgumentException("Each custom policy needs a name.");
      }

      if (!CUSTOM_RULES.containsKey(mode)) {
        throw new IllegalArgumentException("Custom policy \"" + name + "\" has an unsupported mode.");
      }

      if (!CUSTOM_RULES.get(mode).contains(rule)) {
        throw new IllegalArgumentException("Custom policy \"" + name + "\" has an unsupported selection rule.");
      }

      if ("round-robin".equals(mode) && quantum <= 0) {
        throw new IllegalArgumentException(
          "Custom round-robin policy \"" + name + "\" needs a quantum greater than 0."
        );
      }

      if (seenIds.contains(id)) {
        throw new IllegalArgumentException("Custom policy ID \"" + id + "\" is duplicated.");
      }
      if (RUNNERS.containsKey(id)) {
        throw new IllegalArgumentException("Custom policy ID \"" + id + "\" conflicts with a built-in algorithm.");
      }
      seenIds.add(id);

      policies.add(createCustomPolicyMetadata(id, name, mode, rule, "round-robin".equals(mode) ? quantum : null));
    }

    return policies;
  }

  private static List<ProcessData> cloneProcesses(List<ProcessData> processes) {
    List<ProcessData> clones = new ArrayList<>();
    for (ProcessData process : processes) {
      clones.add(process.copyForSimulation());
    }
    return clones;
  }

  private static void appendSegment(List<Segment> timeline, Segment segment) {
    if (segment.end <= segment.start) {
      return;
    }

    Segment last = timeline.isEmpty() ? null : timeline.get(timeline.size() - 1);
    if (last != null
      && last.label.equals(segment.label)
      && last.type.equals(segment.type)
      && last.end == segment.start) {
      last.end = segment.end;
      last.duration = last.end - last.start;
      return;
    }

    segment.duration = segment.end - segment.start;
    timeline.add(segment);
  }

  private static void addIdleSegment(List<Segment> timeline, int start, int end) {
    appendSegment(timeline, new Segment("Idle", "idle", start, end));
  }

  private static void addContextSegment(List<Segment> timeline, int start, int end) {
    appendSegment(timeline, new Segment("Context Switch", "context", start, end));
  }

  private static void markFirstStart(ProcessData process, int time) {
    if (process.startTime == null) {
      process.startTime = time;
      process.response = time - process.arrival;
    }
  }

  private static void finalizeProcess(ProcessData process, int completionTime) {
    process.remaining = 0;
    process.completion = completionTime;
    process.turnaround = process.completion - process.arrival;
    process.waiting = process.turnaround - process.burst;
    process.normalizedTurnaround = round((double) process.turnaround / process.burst, 3);
  }

  private static Integer getNextArrival(List<ProcessData> processes) {
    Integer next = null;
    for (ProcessData process : processes) {
      if (process.remaining > 0 && (next == null || process.arrival < next)) {
        next = process.arrival;
      }
    }
    return next;
  }

  private static Map<String, Object> buildWorkloadSummary(List<ProcessData> processes) {
    int processCount = processes.size();
    int totalBurst = 0;
    int minArrival = Integer.MAX_VALUE;
    int maxArrival = Integer.MIN_VALUE;
    int minPriority = Integer.MAX_VALUE;
    int maxPriority = Integer.MIN_VALUE;
    int deadlineCount = 0;

    for (ProcessData process : processes) {
      totalBurst += process.burst;
      minArrival = Math.min(minArrival, process.arrival);
      maxArrival = Math.max(maxArrival, process.arrival);
      minPriority = Math.min(minPriority, process.priority);
      maxPriority = Math.max(maxPriority, process.priority);
      if (process.deadline != null) {
        deadlineCount += 1;
      }
    }

    Map<String, Object> priorityRange = new LinkedHashMap<>();
    priorityRange.put("min", minPriority);
    priorityRange.put("max", maxPriority);

    return mapOf(
      "processCount", processCount,
      "totalBurst", totalBurst,
      "averageBurst", round((double) totalBurst / processCount),
      "arrivalWindow", maxArrival - minArrival,
      "priorityRange", priorityRange,
      "deadlineCount", deadlineCount
    );
  }

  private static Map<String, Object> buildMetrics(List<ProcessData> processes, List<Segment> timeline, int contextSwitches) {
    int totalBurst = 0;
    double totalWaiting = 0;
    double totalTurnaround = 0;
    double totalResponse = 0;
    double totalNormalizedTurnaround = 0;

    for (ProcessData process : processes) {
      totalBurst += process.burst;
      totalWaiting += process.waiting;
      totalTurnaround += process.turnaround;
      totalResponse += process.response;
      totalNormalizedTurnaround += process.normalizedTurnaround;
    }

    double averageWaiting = totalWaiting / processes.size();
    double averageTurnaround = totalTurnaround / processes.size();
    double averageResponse = totalResponse / processes.size();
    double averageNormalizedTurnaround = totalNormalizedTurnaround / processes.size();

    double waitingVariance = 0;
    for (ProcessData process : processes) {
      waitingVariance += Math.pow(process.waiting - averageWaiting, 2);
    }
    waitingVariance /= processes.size();

    int minArrival = Integer.MAX_VALUE;
    int maxCompletion = Integer.MIN_VALUE;
    for (ProcessData process : processes) {
      minArrival = Math.min(minArrival, process.arrival);
      maxCompletion = Math.max(maxCompletion, process.completion == null ? 0 : process.completion);
    }

    int timelineStart = timeline.isEmpty() ? minArrival : timeline.get(0).start;
    int timelineEnd = timeline.isEmpty() ? maxCompletion : timeline.get(timeline.size() - 1).end;
    int makespan = Math.max(timelineEnd - timelineStart, 1);
    double throughput = (double) processes.size() / makespan;
    double cpuUtilization = ((double) totalBurst / makespan) * 100;

    double fairnessSum = 0;
    double fairnessSquaredSum = 0;
    for (ProcessData process : processes) {
      double sample = 1 / Math.max(process.normalizedTurnaround, 0.001);
      fairnessSum += sample;
      fairnessSquaredSum += sample * sample;
    }
    double fairnessIndex = fairnessSquaredSum == 0
      ? 1
      : (fairnessSum * fairnessSum) / (processes.size() * fairnessSquaredSum);

    int deadlineTracked = 0;
    int deadlineMisses = 0;
    for (ProcessData process : processes) {
      if (process.deadline != null) {
        deadlineTracked += 1;
        if (process.completion != null && process.completion > process.deadline) {
          deadlineMisses += 1;
        }
      }
    }
    double deadlineMissRate = deadlineTracked == 0 ? 0 : ((double) deadlineMisses / deadlineTracked) * 100;

    return mapOf(
      "avgWaiting", round(averageWaiting),
      "avgTurnaround", round(averageTurnaround),
      "avgResponse", round(averageResponse),
      "avgNormalizedTurnaround", round(averageNormalizedTurnaround, 3),
      "waitingStdDev", round(Math.sqrt(waitingVariance)),
      "throughput", round(throughput, 3),
      "cpuUtilization", round(cpuUtilization),
      "makespan", makespan,
      "contextSwitches", contextSwitches,
      "fairnessIndex", round(fairnessIndex, 3),
      "deadlineMisses", deadlineMisses,
      "deadlineMissRate", round(deadlineMissRate)
    );
  }

  private static Simulation finalizeSimulation(
    AlgorithmMetadata metadata,
    List<ProcessData> processes,
    List<Segment> timeline,
    int contextSwitches,
    Settings settings
  ) {
    processes.sort(Comparator.comparingInt(process -> process.pid));
    List<Map<String, Object>> results = new ArrayList<>();
    for (ProcessData process : processes) {
      results.add(mapOf(
        "pid", process.pid,
        "arrival", process.arrival,
        "burst", process.burst,
        "priority", process.priority,
        "deadline", process.deadline,
        "waiting", process.waiting,
        "turnaround", process.turnaround,
        "response", process.response,
        "completion", process.completion,
        "normalizedTurnaround", process.normalizedTurnaround,
        "slack", process.deadline == null ? null : round(process.deadline - process.completion)
      ));
    }

    return new Simulation(
      metadata.id,
      metadata.shortLabel,
      metadata.name,
      metadata.category,
      metadata.summary,
      settings,
      buildMetrics(processes, timeline, contextSwitches),
      timeline,
      results
    );
  }

  private static void applyContextSwitchIfNeeded(
    List<Segment> timeline,
    SimulationState state,
    Integer previousPid,
    Integer nextPid
  ) {
    if (state.contextSwitch > 0
      && previousPid != null
      && nextPid != null
      && !previousPid.equals(nextPid)) {
      addContextSegment(timeline, state.time, state.time + state.contextSwitch);
      state.time += state.contextSwitch;
      state.contextSwitches += 1;
    }
  }

  private static Comparator<ProcessData> compareByRule(String rule, int time) {
    if ("fifo".equals(rule)) {
      return SchedulerEngine::compareByArrivalThenPid;
    }

    if ("burst".equals(rule)) {
      return (a, b) -> {
        int compare = Integer.compare(a.burst, b.burst);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      };
    }

    if ("remaining".equals(rule)) {
      return (a, b) -> {
        int compare = Integer.compare(a.remaining, b.remaining);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      };
    }

    if ("priority".equals(rule)) {
      return (a, b) -> {
        int compare = Integer.compare(a.priority, b.priority);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      };
    }

    if ("deadline".equals(rule)) {
      return (a, b) -> {
        int compare = compareNullableDeadline(a.deadline, b.deadline);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      };
    }

    if ("response-ratio".equals(rule)) {
      return (a, b) -> {
        double ratioA = ((double) (time - a.arrival) + a.burst) / a.burst;
        double ratioB = ((double) (time - b.arrival) + b.burst) / b.burst;
        int compare = Double.compare(ratioB, ratioA);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      };
    }

    return SchedulerEngine::compareByArrivalThenPid;
  }

  private static ProcessData pickReadyProcess(List<ProcessData> ready, Comparator<ProcessData> comparator, Integer activePid) {
    List<ProcessData> sorted = new ArrayList<>(ready);
    sorted.sort(comparator);
    ProcessData preferred = sorted.get(0);

    if (activePid == null) {
      return preferred;
    }

    ProcessData active = findByPid(sorted, activePid);
    if (active != null && comparator.compare(active, preferred) == 0) {
      return active;
    }

    return preferred;
  }

  private static Simulation simulateCustomNonPreemptive(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      Comparator<ProcessData> comparator = compareByRule(metadata.customConfig.rule, state.time);
      List<ProcessData> ready = filterReady(processes, state.time);
      ready.sort(comparator);

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ProcessData current = ready.get(0);
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + current.burst));
      state.time += current.burst;
      finalizeProcess(current, state.time);
      completed += 1;
      previousPid = current.pid;
    }

    int quantum = metadata.customConfig.quantum == null ? settings.quantum : metadata.customConfig.quantum;
    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, new Settings(quantum, settings.contextSwitch));
  }

  private static Simulation simulateCustomPreemptive(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer activePid = null;

    while (completed < processes.size()) {
      Comparator<ProcessData> comparator = compareByRule(metadata.customConfig.rule, state.time);
      List<ProcessData> ready = filterReady(processes, state.time);

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          activePid = null;
        }
        continue;
      }

      ProcessData current = pickReadyProcess(ready, comparator, activePid);
      if (activePid != null && activePid.intValue() != current.pid) {
        applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
        activePid = null;
        continue;
      }

      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + 1));
      state.time += 1;
      current.remaining -= 1;
      activePid = current.pid;

      if (current.remaining == 0) {
        finalizeProcess(current, state.time);
        completed += 1;
      }
    }

    int quantum = metadata.customConfig.quantum == null ? settings.quantum : metadata.customConfig.quantum;
    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, new Settings(quantum, settings.contextSwitch));
  }

  private static Simulation simulateCustomRoundRobin(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    processes.sort(SchedulerEngine::compareByArrivalThenPid);

    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    Deque<ProcessData> queue = new ArrayDeque<>();
    int quantum = metadata.customConfig.quantum == null ? 2 : metadata.customConfig.quantum;
    int index = 0;
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      if (queue.isEmpty()) {
        Integer nextArrival = index < processes.size() ? processes.get(index).arrival : null;
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ProcessData current = queue.removeFirst();
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);

      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      int runFor = Math.min(current.remaining, quantum);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + runFor));
      state.time += runFor;
      current.remaining -= runFor;
      previousPid = current.pid;

      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      if (current.remaining > 0) {
        queue.addLast(current);
      } else {
        finalizeProcess(current, state.time);
        completed += 1;
      }
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, new Settings(quantum, settings.contextSwitch));
  }

  private static Simulation simulateFcfs(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    processes.sort(SchedulerEngine::compareByArrivalThenPid);

    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    Integer previousPid = null;

    for (ProcessData process : processes) {
      if (state.time < process.arrival) {
        addIdleSegment(timeline, state.time, process.arrival);
        state.time = process.arrival;
        previousPid = null;
      }

      applyContextSwitchIfNeeded(timeline, state, previousPid, process.pid);
      markFirstStart(process, state.time);
      appendSegment(timeline, new Segment("P" + process.pid, "process", state.time, state.time + process.burst));
      state.time += process.burst;
      finalizeProcess(process, state.time);
      previousPid = process.pid;
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulateSjf(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      List<ProcessData> ready = filterReady(processes, state.time);
      ready.sort((a, b) -> {
        int compare = Integer.compare(a.burst, b.burst);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      });

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ProcessData current = ready.get(0);
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + current.burst));
      state.time += current.burst;
      finalizeProcess(current, state.time);
      completed += 1;
      previousPid = current.pid;
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulateHrrn(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      List<ProcessData> ready = filterReady(processes, state.time);
      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ready.sort((a, b) -> {
        double ratioA = ((double) (state.time - a.arrival) + a.burst) / a.burst;
        double ratioB = ((double) (state.time - b.arrival) + b.burst) / b.burst;
        int compare = Double.compare(ratioB, ratioA);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      });

      ProcessData current = ready.get(0);
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + current.burst));
      state.time += current.burst;
      finalizeProcess(current, state.time);
      completed += 1;
      previousPid = current.pid;
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulatePriorityNonPreemptive(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      List<ProcessData> ready = filterReady(processes, state.time);
      ready.sort((a, b) -> {
        int compare = Integer.compare(a.priority, b.priority);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      });

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ProcessData current = ready.get(0);
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + current.burst));
      state.time += current.burst;
      finalizeProcess(current, state.time);
      completed += 1;
      previousPid = current.pid;
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulateRoundRobin(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    if (settings.quantum <= 0) {
      throw new IllegalArgumentException("Round Robin requires a quantum greater than 0.");
    }

    List<ProcessData> processes = cloneProcesses(rawProcesses);
    processes.sort(SchedulerEngine::compareByArrivalThenPid);

    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    Deque<ProcessData> queue = new ArrayDeque<>();
    int index = 0;
    int completed = 0;
    Integer previousPid = null;

    while (completed < processes.size()) {
      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      if (queue.isEmpty()) {
        Integer nextArrival = index < processes.size() ? processes.get(index).arrival : null;
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          previousPid = null;
        }
        continue;
      }

      ProcessData current = queue.removeFirst();
      applyContextSwitchIfNeeded(timeline, state, previousPid, current.pid);

      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      int runFor = Math.min(current.remaining, settings.quantum);
      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + runFor));
      state.time += runFor;
      current.remaining -= runFor;
      previousPid = current.pid;

      while (index < processes.size() && processes.get(index).arrival <= state.time) {
        queue.addLast(processes.get(index));
        index += 1;
      }

      if (current.remaining > 0) {
        queue.addLast(current);
      } else {
        finalizeProcess(current, state.time);
        completed += 1;
      }
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulateSrtf(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer activePid = null;

    while (completed < processes.size()) {
      List<ProcessData> ready = filterReady(processes, state.time);
      ready.sort((a, b) -> {
        int compare = Integer.compare(a.remaining, b.remaining);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      });

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          activePid = null;
        }
        continue;
      }

      ProcessData current = ready.get(0);
      ProcessData activeProcess = findByPid(ready, activePid);
      if (activeProcess != null && activeProcess.remaining == current.remaining) {
        current = activeProcess;
      } else if (activePid != null && activePid.intValue() != current.pid) {
        applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
        activePid = null;
        continue;
      }

      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + 1));
      state.time += 1;
      current.remaining -= 1;
      activePid = current.pid;

      if (current.remaining == 0) {
        finalizeProcess(current, state.time);
        completed += 1;
      }
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static Simulation simulatePriorityPreemptive(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata) {
    List<ProcessData> processes = cloneProcesses(rawProcesses);
    List<Segment> timeline = new ArrayList<>();
    SimulationState state = new SimulationState(settings.contextSwitch);
    int completed = 0;
    Integer activePid = null;

    while (completed < processes.size()) {
      List<ProcessData> ready = filterReady(processes, state.time);
      ready.sort((a, b) -> {
        int compare = Integer.compare(a.priority, b.priority);
        if (compare != 0) {
          return compare;
        }
        compare = Integer.compare(a.remaining, b.remaining);
        return compare != 0 ? compare : compareByArrivalThenPid(a, b);
      });

      if (ready.isEmpty()) {
        Integer nextArrival = getNextArrival(processes);
        if (nextArrival != null && nextArrival > state.time) {
          addIdleSegment(timeline, state.time, nextArrival);
          state.time = nextArrival;
          activePid = null;
        }
        continue;
      }

      ProcessData current = ready.get(0);
      ProcessData activeProcess = findByPid(ready, activePid);
      if (activeProcess != null && activeProcess.priority == current.priority) {
        current = activeProcess;
      } else if (activePid != null && activePid.intValue() != current.pid) {
        applyContextSwitchIfNeeded(timeline, state, activePid, current.pid);
        activePid = null;
        continue;
      }

      markFirstStart(current, state.time);
      appendSegment(timeline, new Segment("P" + current.pid, "process", state.time, state.time + 1));
      state.time += 1;
      current.remaining -= 1;
      activePid = current.pid;

      if (current.remaining == 0) {
        finalizeProcess(current, state.time);
        completed += 1;
      }
    }

    return finalizeSimulation(metadata, processes, timeline, state.contextSwitches, settings);
  }

  private static ComparativeAnalysis buildComparativeAnalysis(List<Simulation> simulations) {
    List<RankingEntry> ranking = scoreSimulations(simulations);
    Simulation bestTurnaround = pickBestByMetric(simulations, "avgTurnaround", "low");
    Simulation bestResponse = pickBestByMetric(simulations, "avgResponse", "low");
    Simulation bestFairness = pickBestByMetric(simulations, "fairnessIndex", "high");
    Simulation bestDeadline = pickBestByMetric(simulations, "deadlineMissRate", "low");

    Map<String, String> bestByMetric = new LinkedHashMap<>();
    bestByMetric.put("turnaround", bestTurnaround.shortLabel);
    bestByMetric.put("response", bestResponse.shortLabel);
    bestByMetric.put("fairness", bestFairness.shortLabel);
    bestByMetric.put("deadlines", bestDeadline.shortLabel);

    String headline = ranking.get(0).label
      + " produced the strongest composite score on this workload, while "
      + bestResponse.shortLabel
      + " led response time and "
      + bestFairness.shortLabel
      + " showed the best fairness balance.";

    return new ComparativeAnalysis(ranking, bestByMetric, headline);
  }

  private static List<RankingEntry> scoreSimulations(List<Simulation> simulations) {
    List<RankingEntry> ranking = new ArrayList<>();
    if (simulations.size() == 1) {
      Simulation simulation = simulations.get(0);
      ranking.add(new RankingEntry(simulation.id, simulation.shortLabel, 100));
      return ranking;
    }

    List<ScoreModel> scoreModels = new ArrayList<>();
    scoreModels.add(new ScoreModel("avgTurnaround", 0.26, "low"));
    scoreModels.add(new ScoreModel("avgWaiting", 0.20, "low"));
    scoreModels.add(new ScoreModel("avgResponse", 0.18, "low"));
    scoreModels.add(new ScoreModel("deadlineMissRate", 0.14, "low"));
    scoreModels.add(new ScoreModel("contextSwitches", 0.07, "low"));
    scoreModels.add(new ScoreModel("fairnessIndex", 0.09, "high"));
    scoreModels.add(new ScoreModel("cpuUtilization", 0.06, "high"));

    for (Simulation simulation : simulations) {
      double total = 0;

      for (ScoreModel model : scoreModels) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;

        for (Simulation candidate : simulations) {
          double value = candidate.metricValue(model.key);
          min = Math.min(min, value);
          max = Math.max(max, value);
        }

        if (Double.compare(max, min) == 0) {
          total += model.weight;
          continue;
        }

        double value = simulation.metricValue(model.key);
        double normalized = "low".equals(model.better)
          ? (max - value) / (max - min)
          : (value - min) / (max - min);
        total += normalized * model.weight;
      }

      ranking.add(new RankingEntry(simulation.id, simulation.shortLabel, round(total * 100)));
    }

    ranking.sort((a, b) -> {
      int compare = Double.compare(b.score, a.score);
      return compare != 0 ? compare : a.label.compareTo(b.label);
    });

    return ranking;
  }

  private static Simulation pickBestByMetric(List<Simulation> simulations, String key, String better) {
    Simulation best = simulations.get(0);
    for (int index = 1; index < simulations.size(); index += 1) {
      Simulation candidate = simulations.get(index);
      double current = candidate.metricValue(key);
      double bestValue = best.metricValue(key);

      boolean replace = "low".equals(better)
        ? current < bestValue || (Double.compare(current, bestValue) == 0 && candidate.shortLabel.compareTo(best.shortLabel) < 0)
        : current > bestValue || (Double.compare(current, bestValue) == 0 && candidate.shortLabel.compareTo(best.shortLabel) < 0);

      if (replace) {
        best = candidate;
      }
    }
    return best;
  }

  private static List<String> buildInsights(Simulation simulation, ComparativeAnalysis comparative) {
    List<String> insights = new ArrayList<>();

    if (simulation.shortLabel.equals(comparative.bestByMetric.get("turnaround"))) {
      insights.add("This algorithm delivered the best average turnaround time among the selected policies.");
    }

    if (simulation.shortLabel.equals(comparative.bestByMetric.get("response"))) {
      insights.add("It also led the response-time metric, which is valuable for interactive or latency-sensitive workloads.");
    }

    if (simulation.shortLabel.equals(comparative.bestByMetric.get("fairness"))) {
      insights.add("Its fairness index was the strongest in the comparison, meaning slowdown was distributed more evenly across jobs.");
    }

    int deadlineMisses = (int) toDouble(simulation.metrics.get("deadlineMisses"), "Deadline misses must be numeric.");
    if (deadlineMisses == 0) {
      insights.add("All tracked deadlines were met in this run.");
    } else {
      insights.add(
        deadlineMisses
          + " deadline miss(es) occurred, which signals weaker suitability for deadline-constrained workloads."
      );
    }

    int contextSwitches = (int) toDouble(simulation.metrics.get("contextSwitches"), "Context switch count must be numeric.");
    if (contextSwitches > 0) {
      insights.add(
        "The scheduler performed "
          + contextSwitches
          + " context switch(es), showing the cost of preemption or time slicing on this workload."
      );
    } else {
      insights.add("No context-switch overhead was recorded, which keeps scheduler cost low but can reduce responsiveness.");
    }

    return insights.size() > 4 ? new ArrayList<>(insights.subList(0, 4)) : insights;
  }

  private static List<ProcessData> filterReady(List<ProcessData> processes, int time) {
    List<ProcessData> ready = new ArrayList<>();
    for (ProcessData process : processes) {
      if (process.remaining > 0 && process.arrival <= time) {
        ready.add(process);
      }
    }
    return ready;
  }

  private static ProcessData findByPid(List<ProcessData> processes, Integer pid) {
    if (pid == null) {
      return null;
    }
    for (ProcessData process : processes) {
      if (process.pid == pid.intValue()) {
        return process;
      }
    }
    return null;
  }

  private static int compareByArrivalThenPid(ProcessData left, ProcessData right) {
    int compare = Integer.compare(left.arrival, right.arrival);
    return compare != 0 ? compare : Integer.compare(left.pid, right.pid);
  }

  private static int compareNullableDeadline(Integer left, Integer right) {
    int a = left == null ? Integer.MAX_VALUE : left;
    int b = right == null ? Integer.MAX_VALUE : right;
    return Integer.compare(a, b);
  }

  private static double round(double value) {
    return round(value, 2);
  }

  private static double round(double value, int digits) {
    return BigDecimal.valueOf(value).setScale(digits, RoundingMode.HALF_UP).doubleValue();
  }

  private static int toInt(Object value, String errorMessage) {
    double number = toDouble(value, errorMessage);
    if (Math.rint(number) != number) {
      throw new IllegalArgumentException(errorMessage);
    }
    return (int) number;
  }

  private static Integer toNullableInt(Object value, String errorMessage) {
    if (value == null) {
      return null;
    }

    if (value instanceof String && ((String) value).trim().isEmpty()) {
      return null;
    }

    return toInt(value, errorMessage);
  }

  private static double toDouble(Object value, String errorMessage) {
    if (!(value instanceof Number)) {
      throw new IllegalArgumentException(errorMessage);
    }

    double number = ((Number) value).doubleValue();
    if (!Double.isFinite(number)) {
      throw new IllegalArgumentException(errorMessage);
    }

    return number;
  }

  private static List<String> toStringList(List<Object> values) {
    List<String> strings = new ArrayList<>();
    for (Object value : values) {
      strings.add(String.valueOf(value));
    }
    return strings;
  }

  private static String slugify(String value) {
    return value
      .trim()
      .toLowerCase(Locale.ROOT)
      .replaceAll("[^a-z0-9]+", "-")
      .replaceAll("^-+|-+$", "");
  }

  private static String createShortLabel(String name) {
    String[] parts = name.trim().split("\\s+");
    StringBuilder initials = new StringBuilder();
    for (String part : parts) {
      if (!part.isEmpty()) {
        initials.append(Character.toUpperCase(part.charAt(0)));
      }
    }

    if (initials.length() >= 2 && initials.length() <= 8) {
      return initials.toString();
    }

    String sanitized = name.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    return sanitized.substring(0, Math.min(8, sanitized.length()));
  }

  private static String formatRuleLabel(String rule) {
    Map<String, String> labels = new HashMap<>();
    labels.put("fifo", "FIFO order");
    labels.put("burst", "shortest burst");
    labels.put("priority", "highest priority");
    labels.put("deadline", "earliest deadline");
    labels.put("response-ratio", "highest response ratio");
    labels.put("remaining", "shortest remaining time");
    return labels.getOrDefault(rule, rule);
  }

  private static String buildCustomSummary(String mode, String rule, Integer quantum) {
    if ("round-robin".equals(mode)) {
      return "A custom round-robin policy with quantum "
        + quantum
        + " for user-defined time slicing experiments.";
    }

    String modeLabel = "preemptive".equals(mode) ? "preemptive" : "non-preemptive";
    return "A custom " + modeLabel + " policy that selects work using " + formatRuleLabel(rule) + ".";
  }

  private static AlgorithmMetadata createCustomPolicyMetadata(
    String id,
    String name,
    String mode,
    String rule,
    Integer quantum
  ) {
    return new AlgorithmMetadata(
      id,
      createShortLabel(name),
      name,
      "Custom",
      buildCustomSummary(mode, rule, quantum),
      "round-robin".equals(mode),
      "priority".equals(rule),
      true,
      new CustomConfig(mode, rule, quantum)
    );
  }

  private static String trimToEmpty(Object value) {
    return value == null ? "" : String.valueOf(value).trim();
  }

  private static Map<String, Object> mapOf(Object... entries) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int index = 0; index < entries.length; index += 2) {
      map.put(String.valueOf(entries[index]), entries[index + 1]);
    }
    return map;
  }

  private static List<AlgorithmMetadata> buildAlgorithms() {
    List<AlgorithmMetadata> algorithms = new ArrayList<>();
    algorithms.add(algorithm(
      "fcfs",
      "FCFS",
      "First Come, First Served",
      "Baseline",
      "A low-overhead FIFO baseline that exposes convoy effects on mixed workloads.",
      false,
      false
    ));
    algorithms.add(algorithm(
      "sjf",
      "SJF",
      "Shortest Job First",
      "Batch",
      "A non-preemptive shortest-burst policy that minimizes average turnaround on burst-aware jobs.",
      false,
      false
    ));
    algorithms.add(algorithm(
      "srtf",
      "SRTF",
      "Shortest Remaining Time First",
      "Preemptive",
      "A preemptive shortest-remaining-time policy optimized for responsiveness under burst imbalance.",
      false,
      false
    ));
    algorithms.add(algorithm(
      "rr",
      "RR",
      "Round Robin",
      "Interactive",
      "A time-sliced policy that improves fairness and response time for interactive workloads.",
      true,
      false
    ));
    algorithms.add(algorithm(
      "priority",
      "Priority-NP",
      "Priority Scheduling (Non-Preemptive)",
      "Priority",
      "A non-preemptive priority policy for service differentiation and soft real-time experiments.",
      false,
      true
    ));
    algorithms.add(algorithm(
      "priority-preemptive",
      "Priority-P",
      "Priority Scheduling (Preemptive)",
      "Priority",
      "A preemptive priority policy that favors urgent work but can increase starvation pressure.",
      false,
      true
    ));
    algorithms.add(algorithm(
      "hrrn",
      "HRRN",
      "Highest Response Ratio Next",
      "Adaptive",
      "A response-ratio policy that balances short-job preference with starvation resistance.",
      false,
      false
    ));
    return algorithms;
  }

  private static AlgorithmMetadata algorithm(
    String id,
    String shortLabel,
    String name,
    String category,
    String summary,
    boolean supportsQuantum,
    boolean supportsPriority
  ) {
    return new AlgorithmMetadata(id, shortLabel, name, category, summary, supportsQuantum, supportsPriority, false, null);
  }

  private static Map<String, List<String>> buildCustomRules() {
    Map<String, List<String>> rules = new LinkedHashMap<>();
    List<String> nonPreemptive = new ArrayList<>();
    nonPreemptive.add("fifo");
    nonPreemptive.add("burst");
    nonPreemptive.add("priority");
    nonPreemptive.add("deadline");
    nonPreemptive.add("response-ratio");
    rules.put("non-preemptive", nonPreemptive);

    List<String> preemptive = new ArrayList<>();
    preemptive.add("remaining");
    preemptive.add("priority");
    preemptive.add("deadline");
    rules.put("preemptive", preemptive);

    List<String> roundRobin = new ArrayList<>();
    roundRobin.add("fifo");
    rules.put("round-robin", roundRobin);
    return rules;
  }

  private static List<Map<String, Object>> buildCustomPolicyModes() {
    List<Map<String, Object>> modes = new ArrayList<>();
    modes.add(mapOf("id", "non-preemptive", "label", "Non-Preemptive"));
    modes.add(mapOf("id", "preemptive", "label", "Preemptive"));
    modes.add(mapOf("id", "round-robin", "label", "Round Robin"));
    return modes;
  }

  private static List<Map<String, Object>> buildPresets() {
    List<Map<String, Object>> presets = new ArrayList<>();
    presets.add(preset(
      "interactive-mix",
      "Interactive Mix",
      "Short UI-like requests mixed with medium CPU work and soft deadlines.",
      presetProcess(1, 0, 4, 2, 9),
      presetProcess(2, 1, 2, 1, 6),
      presetProcess(3, 2, 6, 3, 14),
      presetProcess(4, 4, 3, 2, 11),
      presetProcess(5, 6, 2, 1, 10)
    ));
    presets.add(preset(
      "batch-wave",
      "Batch Wave",
      "Longer analytics-style jobs with staggered arrivals and fewer deadline constraints.",
      presetProcess(1, 0, 9, 3, 20),
      presetProcess(2, 1, 4, 2, 13),
      presetProcess(3, 3, 7, 4, 18),
      presetProcess(4, 5, 5, 2, 16),
      presetProcess(5, 6, 3, 1, 12)
    ));
    presets.add(preset(
      "starvation-stress",
      "Starvation Stress",
      "One long job arrives early while many short jobs stream in later.",
      presetProcess(1, 0, 14, 4, 28),
      presetProcess(2, 1, 2, 1, 6),
      presetProcess(3, 2, 1, 1, 5),
      presetProcess(4, 3, 2, 2, 8),
      presetProcess(5, 4, 1, 1, 7),
      presetProcess(6, 6, 3, 2, 12)
    ));
    presets.add(preset(
      "priority-pressure",
      "Priority Pressure",
      "A priority-heavy workload designed to highlight urgency, preemption, and deadline behavior.",
      presetProcess(1, 0, 7, 4, 18),
      presetProcess(2, 1, 5, 3, 14),
      presetProcess(3, 2, 2, 1, 7),
      presetProcess(4, 3, 4, 2, 11),
      presetProcess(5, 5, 1, 1, 8)
    ));
    return presets;
  }

  private static Map<String, Object> preset(String id, String label, String description, Map<String, Object>... processes) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (Map<String, Object> process : processes) {
      items.add(process);
    }
    return mapOf("id", id, "label", label, "description", description, "processes", items);
  }

  private static Map<String, Object> presetProcess(int pid, int arrival, int burst, int priority, Integer deadline) {
    return mapOf(
      "pid", pid,
      "arrival", arrival,
      "burst", burst,
      "priority", priority,
      "deadline", deadline
    );
  }

  private static Map<String, Runner> buildRunners() {
    Map<String, Runner> runners = new HashMap<>();
    runners.put("fcfs", SchedulerEngine::simulateFcfs);
    runners.put("sjf", SchedulerEngine::simulateSjf);
    runners.put("srtf", SchedulerEngine::simulateSrtf);
    runners.put("rr", SchedulerEngine::simulateRoundRobin);
    runners.put("priority", SchedulerEngine::simulatePriorityNonPreemptive);
    runners.put("priority-preemptive", SchedulerEngine::simulatePriorityPreemptive);
    runners.put("hrrn", SchedulerEngine::simulateHrrn);
    return runners;
  }

  @FunctionalInterface
  private interface Runner {
    Simulation run(List<ProcessData> rawProcesses, Settings settings, AlgorithmMetadata metadata);
  }

  private static final class ScoreModel {
    private final String key;
    private final double weight;
    private final String better;

    private ScoreModel(String key, double weight, String better) {
      this.key = key;
      this.weight = weight;
      this.better = better;
    }
  }

  private static final class Settings {
    private final int quantum;
    private final int contextSwitch;

    private Settings(int quantum, int contextSwitch) {
      this.quantum = quantum;
      this.contextSwitch = contextSwitch;
    }

    private Map<String, Object> toMap() {
      return mapOf("quantum", quantum, "contextSwitch", contextSwitch);
    }
  }

  private static final class CustomConfig {
    private final String mode;
    private final String rule;
    private final Integer quantum;

    private CustomConfig(String mode, String rule, Integer quantum) {
      this.mode = mode;
      this.rule = rule;
      this.quantum = quantum;
    }
  }

  private static final class AlgorithmMetadata {
    private final String id;
    private final String shortLabel;
    private final String name;
    private final String category;
    private final String summary;
    private final boolean supportsQuantum;
    private final boolean supportsPriority;
    private final boolean isCustom;
    private final CustomConfig customConfig;

    private AlgorithmMetadata(
      String id,
      String shortLabel,
      String name,
      String category,
      String summary,
      boolean supportsQuantum,
      boolean supportsPriority,
      boolean isCustom,
      CustomConfig customConfig
    ) {
      this.id = id;
      this.shortLabel = shortLabel;
      this.name = name;
      this.category = category;
      this.summary = summary;
      this.supportsQuantum = supportsQuantum;
      this.supportsPriority = supportsPriority;
      this.isCustom = isCustom;
      this.customConfig = customConfig;
    }

    private Map<String, Object> toConfigMap() {
      return mapOf(
        "id", id,
        "shortLabel", shortLabel,
        "name", name,
        "category", category,
        "summary", summary,
        "supportsQuantum", supportsQuantum,
        "supportsPriority", supportsPriority
      );
    }
  }

  private static final class ProcessData {
    private final int pid;
    private final int arrival;
    private final int burst;
    private final int priority;
    private final Integer deadline;
    private int remaining;
    private Integer startTime;
    private Integer completion;
    private Integer response;
    private int waiting;
    private int turnaround;
    private double normalizedTurnaround;

    private ProcessData(int pid, int arrival, int burst, int priority, Integer deadline) {
      this.pid = pid;
      this.arrival = arrival;
      this.burst = burst;
      this.priority = priority;
      this.deadline = deadline;
      this.remaining = burst;
      this.startTime = null;
      this.completion = null;
      this.response = null;
      this.waiting = 0;
      this.turnaround = 0;
      this.normalizedTurnaround = 0;
    }

    private ProcessData copyForSimulation() {
      return new ProcessData(pid, arrival, burst, priority, deadline);
    }
  }

  private static final class Segment {
    private final String label;
    private final String type;
    private final int start;
    private int end;
    private int duration;

    private Segment(String label, String type, int start, int end) {
      this.label = label;
      this.type = type;
      this.start = start;
      this.end = end;
      this.duration = end - start;
    }

    private Map<String, Object> toMap() {
      return mapOf(
        "label", label,
        "type", type,
        "start", start,
        "end", end,
        "duration", duration
      );
    }
  }

  private static final class SimulationState {
    private int time;
    private final int contextSwitch;
    private int contextSwitches;

    private SimulationState(int contextSwitch) {
      this.time = 0;
      this.contextSwitch = contextSwitch;
      this.contextSwitches = 0;
    }
  }

  private static final class Simulation {
    private final String id;
    private final String shortLabel;
    private final String label;
    private final String category;
    private final String summary;
    private final Settings settings;
    private final Map<String, Object> metrics;
    private final List<Segment> timeline;
    private final List<Map<String, Object>> results;
    private List<String> insights;

    private Simulation(
      String id,
      String shortLabel,
      String label,
      String category,
      String summary,
      Settings settings,
      Map<String, Object> metrics,
      List<Segment> timeline,
      List<Map<String, Object>> results
    ) {
      this.id = id;
      this.shortLabel = shortLabel;
      this.label = label;
      this.category = category;
      this.summary = summary;
      this.settings = settings;
      this.metrics = metrics;
      this.timeline = timeline;
      this.results = results;
      this.insights = new ArrayList<>();
    }

    private double metricValue(String key) {
      return toDouble(metrics.get(key), "Metric " + key + " must be numeric.");
    }

    private Map<String, Object> toMap() {
      List<Map<String, Object>> timelineMaps = new ArrayList<>();
      for (Segment segment : timeline) {
        timelineMaps.add(segment.toMap());
      }

      return mapOf(
        "id", id,
        "shortLabel", shortLabel,
        "label", label,
        "category", category,
        "summary", summary,
        "settings", settings.toMap(),
        "metrics", metrics,
        "timeline", timelineMaps,
        "results", results,
        "insights", insights
      );
    }
  }

  private static final class RankingEntry {
    private final String id;
    private final String label;
    private final double score;

    private RankingEntry(String id, String label, double score) {
      this.id = id;
      this.label = label;
      this.score = score;
    }

    private Map<String, Object> toMap() {
      return mapOf("id", id, "label", label, "score", score);
    }
  }

  private static final class ComparativeAnalysis {
    private final List<RankingEntry> ranking;
    private final Map<String, String> bestByMetric;
    private final String headline;

    private ComparativeAnalysis(List<RankingEntry> ranking, Map<String, String> bestByMetric, String headline) {
      this.ranking = ranking;
      this.bestByMetric = bestByMetric;
      this.headline = headline;
    }

    private Map<String, Object> toMap() {
      List<Map<String, Object>> rankingItems = new ArrayList<>();
      for (RankingEntry entry : ranking) {
        rankingItems.add(entry.toMap());
      }
      return mapOf(
        "ranking", rankingItems,
        "bestByMetric", bestByMetric,
        "headline", headline
      );
    }
  }

  private static final class SimulationReport {
    private final Settings settings;
    private final Map<String, Object> workloadSummary;
    private final List<Simulation> simulations;
    private final ComparativeAnalysis comparative;

    private SimulationReport(
      Settings settings,
      Map<String, Object> workloadSummary,
      List<Simulation> simulations,
      ComparativeAnalysis comparative
    ) {
      this.settings = settings;
      this.workloadSummary = workloadSummary;
      this.simulations = simulations;
      this.comparative = comparative;
    }

    private Map<String, Object> toMap() {
      List<Map<String, Object>> simulationMaps = new ArrayList<>();
      for (Simulation simulation : simulations) {
        simulationMaps.add(simulation.toMap());
      }

      return mapOf(
        "settings", settings.toMap(),
        "workloadSummary", workloadSummary,
        "simulations", simulationMaps,
        "comparative", comparative.toMap()
      );
    }
  }
}
