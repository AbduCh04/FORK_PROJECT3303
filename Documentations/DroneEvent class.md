## Documentation: Drone Event Wrapper and Extended Classes

### Overview

The **Drone Event** system provides a structured way to represent and handle all events that can affect a drone’s state or behavior. This system is built around a base event class (`DroneEvent`) and a set of specialized subclasses for different event types. This design enables type-safe, extensible, and clear event-driven logic within the drone subsystem.

---

### 1. `DroneEvent` (Base Class)

- **Purpose:**  
  Serves as the abstract base for all drone-related events.
- **Key Members:**
    - `DroneEventType type`: Enum indicating the specific type of event.
- **Usage:**  
  All events passed to the drone’s `handleEvent(DroneEvent event)` method are instances of this class or its subclasses.

---

### 2. Extended Event Classes

#### a. `BasicDroneEvent`
- **Purpose:**  
  Represents simple, stateless events (e.g., arrival sensor triggered, agent empty).
- **Usage:**  
  Used for common, reusable events that do not require additional data.

#### b. `MissionReceivedEvent`
- **Purpose:**  
  Encapsulates information about a new mission assigned to the drone.
- **Key Members:**
    - `int stageId`
    - `int fireIncidentId`
    - `float plannedDropAmount`
    - `Point2D targetLocation`
- **Usage:**  
  Triggers mission assignment and state transition.

#### c. `FaultInjectedEvent`
- **Purpose:**  
  Represents the injection of a fault for simulation or testing.
- **Key Members:**
    - `DroneFaultType faultType`
    - `String details`
- **Usage:**  
  Only updates internal parameters; does not cause a state transition.

#### d. `FaultDetectedEvent`
- **Purpose:**  
  Represents the detection of a fault, either locally or by scheduler declaration.
- **Key Members:**
    - `DroneFaultType faultType`
    - `String details`
    - `boolean schedulerDeclared`
- **Usage:**  
  Triggers transition to the faulted state and may initiate reporting.

---

### 3. Event Handling Workflow

- All events are processed by the drone’s `handleEvent(DroneEvent event)` method.
- The method inspects the event type and dispatches to the appropriate logic.
- Specialized event classes allow for type-safe access to event-specific data.
- Fault events are handled in two stages:
    - **Injection:** Parameter change only (`FaultInjectedEvent`)
    - **Detection:** State transition and reporting (`FaultDetectedEvent`)

---

### 4. Extensibility

- New event types can be added by creating new subclasses of `DroneEvent` and updating the event handler logic.
- This design supports clear separation of concerns and robust, maintainable code.

---

**Summary:**  
The Drone Event system uses a base class and specialized subclasses to represent all drone events, enabling clean, extensible, and type-safe event-driven logic for drone state management and simulation.
