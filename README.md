# SYSC3303 Firefighting Drone Swarm

## Overview
This project simulates a distributed firefighting drone swarm system built for SYSC 3303A – Real-Time Concurrent Systems.

The system models how multiple autonomous drones respond to fire incidents in real time using a distributed architecture. Each subsystem runs as its own process and communicates over UDP using multicast and unicast messaging.

The project evolved across multiple iterations, culminating in a dispatcher-facing GUI, fault handling, and performance instrumentation.

---

## Project Structure

The project is organized as a Maven multi-module system:

- Infrastructure → shared models, codecs, networking utilities
- DroneManagement → drone lifecycle and execution logic
- FireIncident → fire generation and lifecycle tracking
- SystemManagement → scheduler and coordination logic
- FrontEnd → JavaFX GUI and visualization

---

## How to Build

From the project root, run:

```bash
mvn clean install
```

This compiles all modules and runs unit tests.

---

## How to Run

Launch the GUI (main entry point):

```bash
mvn -pl FrontEnd javafx:run
```

The GUI starts the simulation and internally launches the required subsystem processes.

---

## System Behavior

### Core Flow
1. FireIncident generates fires and broadcasts them.
2. SystemManagement (scheduler) assigns drones to incidents.
3. DroneManagement executes missions (fly → drop → return).
4. Updates are broadcast and reflected in the GUI.

### States

Drone states:
- IDLE → EN_ROUTE → APPROACH → DROPPING_AGENT → BACK_TO_BASE → REFUEL

Fire states:
- REPORTED → EXTINGUISHING → EXTINGUISHED

Mission states:
- DRONE_ASSIGNED → ONGOING → EXTINGUISHED / SUSPENDED

---

## Iteration 4 Features (Fault Handling)

CSV keys must use a scenario subpath (for example `BalancingDemo/Sample_event_file.csv`).
If a CSV value is just a bare filename, the system warns and falls back to built-in defaults.

If the file is missing or a value is invalid, the system falls back to defaults and prints one aggregated warning block.

- Manual fault injection via GUI
- Fault types:
    - STUCK_MID_FLIGHT
    - NOZZLE_OR_BAY_DOOR_JAMMED
- Scheduler detects failures (for example, timeout-based detection)
- Faulty drones are removed from active scheduling
- Missions are reassigned automatically

---

## Iteration 5 Features

Iteration 5 completes the dispatcher-facing console and introduces performance instrumentation.

### Live Dispatcher Console
The GUI provides a real-time operational view:
- drone locations
- fire/zone status
- drone operational state
- faulty vs normal drones
- incident severity

### Metrics Panel
The right-side focus mode dropdown includes a **metrics** view.

This panel contains:
- summary metrics
- per-drone charts
- fleet fuel and agent indicators
- export button

### Summary Metrics
The summary section displays:
- simulation time
- total incidents
- extinguished incidents
- completed missions
- detected faults
- average incident duration

These metrics are derived from snapshot-based instrumentation in the FrontEnd and are not parsed from console logs.

### Per-Drone Charts
Two charts are provided:
- flight vs idle time (min)
- missions vs faults

Charts are refreshed:
- when switching into the metrics view
- when stopping the simulation

This avoids unnecessary real-time redraw overhead while keeping the underlying metrics collection live.

### Fleet Fuel and Agent View
The metrics panel shows each drone’s:
- current fuel level
- remaining firefighting agent

Values update during runtime and provide a fleet-wide status overview.

### Export Metrics
The **export metrics** button allows exporting a CSV file containing:
- system metrics
- per-drone metrics
- per-incident metrics

The exported file (for example, `iteration5-metrics.csv`) is reproducible and structured.

### Fault Injection (GUI)
The GUI allows:
- selecting a drone
- selecting a fault type
- injecting faults during simulation

This supports demonstration of system resilience and fault recovery.

### Iteration 5 Scheduling Behavior
The system implements:
- capacity-aware dispatch
- continue-vs-return logic

A drone continues to another zone only if it has:
- sufficient firefighting agent
- sufficient remaining travel capacity to complete the task and return safely

Otherwise, it returns to base.

---

## Metrics Architecture

Metrics are collected in the FrontEnd using snapshot diffing:

- No log parsing is used
- Metrics are derived from state transitions
- Data is stored in an in-memory `MetricsCollector`

Tracked metrics include:
- total simulation time
- per-drone flight and idle time
- per-drone mission count
- per-drone fault count
- incident detection and extinguish timing

---

## Demo Flow (Recommended)

This section is written so that a TA or teammate can run the project even if the original presenter is not the one driving the demo.

### Before Starting
Make sure the following are available:
- Java and Maven are installed
- the project builds successfully with `mvn clean install`
- the project is opened from the repository root directory
- no old simulation processes are still running in the background

### Step 1: Build the Project
From the project root, run:

```bash
mvn clean install
```

Expected result:
- all modules compile successfully
- unit tests pass
- Maven ends with `BUILD SUCCESS`

If this step fails, do not continue to the demo until the build issue is fixed.

### Step 2: Launch the GUI
Run:

```bash
mvn -pl FrontEnd javafx:run
```

Expected result:
- the JavaFX GUI window opens
- the main map/dispatcher view is visible
- the simulation is not yet running

### Step 3: Start the Simulation
Use the GUI start control to begin the simulation.

Expected result:
- subsystem processes are launched by the GUI
- drones begin appearing and updating on the live map
- fire incidents appear when triggered by the input scenario
- the status text in the GUI changes to indicate that the simulation is running

### Step 4: Verify the Live Dispatcher Console
Before showing metrics, confirm the main live view is working.

A TA should be able to observe the following directly from the GUI:
- drone positions updating in real time
- fire and zone activity
- drone operational status
- normal vs faulty drones
- severity-related fire information

If the TA can understand what is happening from the main GUI alone, this part is working correctly.

### Step 5: Demonstrate Fault Injection
Use the GUI fault controls.

Procedure:
1. choose a drone from the drone dropdown
2. choose a fault type from the fault dropdown
3. click the inject fault button

Recommended faults to demonstrate:
- STUCK_MID_FLIGHT
- NOZZLE_OR_BAY_DOOR_JAMMED

Expected result:
- the selected drone is marked as faulty in the GUI
- the system reflects the new fault state visually
- the scheduler responds appropriately instead of silently ignoring the issue

### Step 6: Open the Metrics Panel
Use the right-side focus mode dropdown and select `metrics`.

Expected result:
- the metrics panel appears
- the panel shows summary metrics
- the panel shows per-drone charts
- the panel shows fuel and agent levels for all drones
- the panel shows the export button

### Step 7: Explain What the TA Is Seeing
When the metrics panel is open, the TA should be shown these parts clearly.

#### Summary Section
This should show:
- simulation time
- total incidents
- extinguished incidents
- completed missions
- detected faults
- average incident duration

#### Per-Drone Charts
There should be two charts:
- flight vs idle time (min)
- missions vs faults

Important note:
- the charts are intentionally refreshed when entering the metrics panel and when stopping the simulation
- they are not redrawn continuously every frame
- this reduces unnecessary UI overhead while metrics are still collected during runtime

#### Fleet Fuel and Agent View
This should show each drone’s:
- fuel level
- remaining firefighting agent

### Step 8: Export the Metrics
Click the **export metrics** button.

Procedure:
1. click **export metrics**
2. choose a save location in the file chooser
3. save the CSV file

Expected result:
- the status label confirms whether export succeeded or was cancelled
- the exported CSV file contains:
    - system metrics
    - per-drone metrics
    - per-incident metrics

Recommended verification:
- open the CSV file immediately after export
- confirm it is not empty
- confirm the three sections are present

### Step 9: Stop the Simulation
Use the GUI stop control.

Expected result:
- the simulation stops cleanly
- live updates stop
- the final state remains visible
- the charts refresh one last time to show the final recorded values

### Step 10: Minimum Successful Demo Checklist
A TA should be able to complete the demo successfully if all of the following are true:
- the project builds with `mvn clean install`
- the GUI launches with `mvn -pl FrontEnd javafx:run`
- the simulation starts from the GUI
- drone and fire activity are visible in the live dispatcher view
- at least one fault can be injected through the GUI
- the metrics panel opens correctly
- summary values, charts, and fleet fuel/agent information are visible
- metrics can be exported to CSV
- the simulation stops cleanly

### Step 11: If Something Goes Wrong During the Demo
If the full live run does not behave exactly as expected, the TA should still be able to verify major Iteration 5 functionality using the following fallback checks:
- confirm the project builds successfully
- confirm the GUI launches successfully
- confirm the metrics panel opens
- confirm the export button creates a CSV file
- confirm the exported CSV contains system, drone, and incident metrics
- confirm the GUI exposes fault injection controls

This fallback still demonstrates that the instrumentation, visualization, and export pipeline are implemented.

---

## Contributors

- Ismael Ouadria
- Abdulrahman Al Choughri
- Bassel
- Mohamed Hamail

---

## Notes

- Charts are intentionally not updated every frame for performance reasons
- Metrics are updated continuously, but visualizations refresh on demand
- Exported CSV files can be used for analysis or demonstration