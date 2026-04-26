const express = require("express");
const path = require("path");
const {
  ALGORITHMS,
  CUSTOM_RULES,
  PRESETS,
  simulateWorkload,
} = require("./scheduler");

const app = express();
const PORT = 3000;

app.use(express.json());
app.use(express.static(__dirname));

app.get("/api/config", (req, res) => {
  res.json({
    algorithms: ALGORITHMS,
    customPolicyModes: [
      { id: "non-preemptive", label: "Non-Preemptive" },
      { id: "preemptive", label: "Preemptive" },
      { id: "round-robin", label: "Round Robin" },
    ],
    customPolicyRules: {
      "non-preemptive": CUSTOM_RULES["non-preemptive"].map((rule) => ({
        id: rule,
        label: rule,
      })),
      preemptive: CUSTOM_RULES.preemptive.map((rule) => ({
        id: rule,
        label: rule,
      })),
      "round-robin": CUSTOM_RULES["round-robin"].map((rule) => ({
        id: rule,
        label: rule,
      })),
    },
    presets: PRESETS,
  });
});

app.post("/api/simulate", (req, res) => {
  try {
    const algorithms = Array.isArray(req.body.algorithms)
      ? req.body.algorithms
      : req.body.algorithm
        ? [String(req.body.algorithm)]
        : undefined;

    const result = simulateWorkload(
      req.body.processes,
      algorithms,
      req.body.settings,
      req.body.customPolicies
    );
    res.json(result);
  } catch (error) {
    res.status(400).json({
      error: error.message || "Unable to run the simulation.",
    });
  }
});

app.post("/run", (req, res) => {
  try {
    const result = simulateWorkload(
      req.body.processes,
      [String(req.body.algorithm || "fcfs")],
      {
        quantum: req.body.quantum,
        contextSwitch: req.body.contextSwitch,
      },
      req.body.customPolicies
    );

    const simulation = result.simulations[0];
    res.json({
      algorithm: simulation.shortLabel,
      metrics: simulation.metrics,
      results: simulation.results,
      gantt: simulation.timeline.map(
        (segment) => `${segment.label} (${segment.start}-${segment.end})`
      ),
      insights: simulation.insights,
    });
  } catch (error) {
    res.status(400).json({
      error: error.message || "Unable to run the simulation.",
    });
  }
});

app.get("/", (req, res) => {
  res.sendFile(path.join(__dirname, "index.html"));
});

app.listen(PORT, () => {
  console.log(`Research scheduler lab running at http://localhost:${PORT}`);
});
