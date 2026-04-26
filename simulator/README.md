# CPU Scheduling Simulator - Java Web Project

This project is a Java-based web application for studying CPU scheduling algorithms. It keeps the same user interface as the original version, but the backend logic is now implemented in Java so it can be submitted as a college Java project.

## Features

- Compare multiple CPU scheduling algorithms in one run
- Visualize execution using a Gantt-style timeline
- Measure waiting time, turnaround time, response time, fairness, utilization, and deadline misses
- Load preset workloads or create your own processes
- Add custom scheduling policies from the UI
- Export the simulation report as JSON

## Algorithms Included

- FCFS
- SJF
- SRTF
- Round Robin
- Priority Scheduling (Non-Preemptive)
- Priority Scheduling (Preemptive)
- HRRN
- Custom non-preemptive, preemptive, and round-robin policies

## Project Structure

- `src/main/java/com/college/cpuscheduler/` - Java backend server and scheduling engine
- `src/main/resources/static/` - frontend files (`index.html`, `styles.css`, `app.js`)
- `pom.xml` - Maven project file
- `run-java.sh` - simple shell script to compile and run without Maven plugins

## How To Run

### Option 1: Using the shell script

1. Install JDK 11 or newer.
2. Run:

```bash
./run-java.sh
```

3. Open:

```text
http://localhost:3000
```

### Option 2: Using Maven

1. Install JDK 11+ and Maven.
2. Run:

```bash
mvn package
java --add-modules jdk.httpserver -jar target/cpu-scheduling-simulator-1.0.0.jar
```

3. Open:

```text
http://localhost:3000
```

## College Submission Notes

- Language: Java
- Type: Web-based simulator
- Domain: Operating System / CPU Scheduling
- Backend: Pure Java HTTP server
- Frontend: HTML, CSS, JavaScript

You can use this project to demonstrate how different scheduling algorithms affect process execution, waiting time, fairness, and response behavior.
