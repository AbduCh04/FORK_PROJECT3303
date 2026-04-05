Firefighting Drone Swarm
SYSC 3303A – Distributed Drone Coordination System

PROGRAM OVERVIEW

This project simulates a distributed firefighting drone system.

Multiple system modules run as independent processes and communicate using UDP messaging. The system detects fire incidents, assigns drones to respond, and displays the simulation in a graphical interface.

The scheduler coordinates drones across multiple zones and assigns missions based on incident priority and availability of drones.

SYSTEM MODULES

The system is organized as a multi-module Maven project.

Infrastructure
Provides shared networking utilities, message formats, and zone definitions used by all modules.

FireIncident
Loads fire incidents from CSV files and reports incident status updates.

DroneManagement
Manages the drone fleet, handles mission assignments, and reports drone movements.

SystemManagement
Acts as the scheduler that assigns drones to incidents and manages mission coordination.

FrontEnd
Provides the graphical interface and controls the simulation.

SYSTEM REQUIREMENTS

The following software is required to run the project.

Java JDK 25
Apache Maven 3.9 or higher

Verify installation by running:

java -version
mvn -version

BUILDING THE PROJECT

From the project root directory run:

mvn clean install

This command compiles all modules and prepares the system for execution.

RUNNING THE SIMULATION

From the project root directory run:

mvn -pl FrontEnd javafx:run

This launches the graphical interface.

After the GUI opens, click:

Start Simulation

The GUI automatically launches the backend modules and begins the distributed simulation.

INPUT FILES

The simulation uses CSV files to define zones and fire incidents.

Zone file:

Infrastructure/src/main/resources/sample_zone_file.csv

Event file:

FireIncident/src/main/resources/Sample_event_file.csv

These files determine the zones in the map and the fire incidents that appear in the simulation.

RUNTIME CONFIGURATION

All backend models read runtime values from:

config/sim.properties

The file is shared across models and loaded automatically at startup.
No CLI arguments are required for model startup.

CSV keys must use a scenario subpath (for example `BalancingDemo/Sample_event_file.csv`).
If a CSV value is just a bare filename, the system warns and falls back to built-in defaults.

If the file is missing or a value is invalid, the system falls back to defaults and prints one aggregated warning block.

RUNNING TESTS

All project tests can be executed from the project root directory using:

mvn test

Tests can also be executed from the graphical interface using the "Run All Tests" button.

STOPPING THE SIMULATION

To stop the simulation:

Click the "Stop Simulation" button in the GUI
or close the application window.

CONTRIBUTORS

Mohamed Hamail:

Responsible for the design and implementation of the Scheduler subsystem.

Implemented the core scheduling logic used to assign drones to fire incidents.

Developed algorithms for selecting available drones based on system state and mission queue.

Implemented coordination logic to handle multiple drones simultaneously.

Assisted with integration testing between the Scheduler and other subsystems.

Contributed to debugging communication issues between distributed components.

Abdulrahman:

Responsible for the implementation of the Drone Subsystem.

Implemented the drone state machine including states such as idle, en route, dropping agent, and returning to base.

Handled drone status updates and reporting back to the Scheduler.

Implemented simulation behavior including agent usage, travel timing, and arrival detection.

Worked on communication logic allowing drones to receive commands and send status updates.

Assisted with testing drone behavior during different mission scenarios.

Abdullah Hasan:

Responsible for the Fire Incident Subsystem.

Implemented input file processing and event generation for fire incidents.

Developed the system responsible for generating fire detection and drone request events.

Implemented communication between the Fire Incident subsystem and the Scheduler.

Handled event queue management and incident simulation timing.

Assisted with validating correct event flow across the system.

Ismael Ouadria:

Responsible for infrastructure, networking, and system integration.

Implemented UDP communication between subsystems to allow distributed execution.

Standardized networking configuration including ports and communication formats.

Assisted with integration of all subsystems into a working distributed system.

Contributed to GUI integration and overall system testing.

Helped debug networking issues and ensured correct packet exchange between components.
