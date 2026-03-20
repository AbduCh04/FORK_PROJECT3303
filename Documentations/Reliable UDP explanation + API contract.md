# Reliable UDP Messaging (Infrastructure)

This project primarily uses UDP for command and state messaging. For certain high-value command messages, it implements **application-level reliability** on top of UDP using **ACK + resend + deduplication**.

This document describes how reliable sending works, which parts of the codebase implement it, and which threads participate at runtime.

---

## Scope: which messages are reliable

Reliability is **not global**. It is enabled only for message types where `MessageType.usesReliableTransport()` returns `true`.

**Source:** `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/enums/MessageType.java`

Currently reliable:
- `DRONE_MISSION_LIST`
- `DRONE_SERVICE_REPORT`
- `FIRE_INCIDENT_SERVICE_UPDATE`

Control message used by the mechanism:
- `ACK` (code 255)

---

## Key subcomponents (where the work is done)

### 1) `PacketWriter` / `PacketReader` (serialization)
**Package:** `com.fireFightingDroneSwarm.inf.msg`

These classes serialize/deserialize primitives to/from byte arrays using big-endian `DataOutputStream` / `DataInputStream`.

Used for:
- building payloads for messages (`PacketWriter`)
- parsing payloads on receive (`PacketReader`)

### 2) `UdpFrame` (datagram framing)
**Source:** `Infrastructure/.../msg/UdpFrame.java`

All UDP datagrams are wrapped in a simple frame:

- Header (4 bytes total):
  - `type` (unsigned short)
  - `payloadLen` (unsigned short)
- Payload (`payloadLen` bytes)

Methods:
- `UdpFrame.pack(MessageType type, PacketWriter payloadWriter) -> byte[]`
- `UdpFrame.unpack(byte[] datagram, int length) -> UdpFrame.Parsed`

This keeps message typing and length checking consistent across the system.

### 3) `ReliableUdpSender` (ACK tracking + resend)
**Source:** `Infrastructure/.../msg/ReliableUdpSender.java`

`ReliableUdpSender` implements `MessageSender` and provides:

- `sendReliably(destination, type, payload)`
  - sends once immediately
  - stores the sent datagram in an outstanding map
- `processAck(messageId)`
  - removes the message from the outstanding map
- background resend loop thread
  - resends messages that have not been ACKed within a timeout
  - gives up after `MAX_RETRIES`

### 4) `ModelBase` (receiver-side reliability + dedupe + ACK send)
**Source:** `Infrastructure/.../baseClasses/ModelBase.java`

`ModelBase` is the main receiver-side host of reliability logic:
- it receives UDP command datagrams
- unpacks them
- if message is reliable:
  - extracts `messageId`
  - deduplicates by `(senderAddress, messageId)`
  - sends an ACK back to the sender
  - only dispatches the message to model logic if it is new

---

## Wire format details

### A) Standard UDP frame (all messages)

At the datagram level:

```
[type: uint16][payloadLen: uint16][payload bytes...]
```

Where:
- `type` is `MessageType.code()` stored as unsigned 16-bit
- `payloadLen` is the number of payload bytes following the header

Implemented by `UdpFrame.pack/unpack`.

### B) Reliable payload convention (only for reliable message types)

For message types where `usesReliableTransport()` is true, the sender prepends a `messageId`:

```
[messageId: int64][original payload bytes...]
```

The receiver reads `messageId` first, then passes the *remaining* payload to `onCommand(...)`.

### C) ACK payload

ACK is sent as its own `MessageType.ACK` frame. Payload:

```
[ackedMessageId: int64]
```

---

## Runtime threads involved

### Sender-side (`ReliableUdpSender`)
When a `ReliableUdpSender` is created, it starts:

- **Thread name:** `Reliable-Sender-Thread` (daemon)
- **Role:** periodically scans outstanding packets and resends those that timed out
- **Timing constants:**
  - `RESEND_TIMEOUT_MS = 500`
  - `MAX_RETRIES = 3`
- **Behavior:**
  - if `now - lastSentTimestamp >= RESEND_TIMEOUT_MS`, resend
  - increment retry count
  - if `retryCount >= MAX_RETRIES`, drop the packet (give up)

### Receiver-side (`ModelBase`)
Each model has two command threads:

1) **Command receive thread**
- **Thread name:** `<ModelName>-cmd-recv`
- **Role:** blocks on UDP socket receive and pushes packets into a bounded queue
- **Queue:** `inboundPacketBuffer` (`LinkedBlockingQueue`, capacity 1024)
  - if full: the oldest packet is dropped to make room

2) **Command process thread**
- **Thread name:** `<ModelName>-cmd-proc`
- **Role:** consumes queued packets, unpacks them, handles ACK/reliable logic, and dispatches to `onCommand`

Additionally, models also have a scheduled state broadcaster thread for multicast, but it is not part of reliable command delivery.

---

## End-to-end flow (reliable message)

### 1) Sender sends a reliable message
A model calls:

```java
getMessageSender().sendReliably(destination, type, payload);
```

`ReliableUdpSender.sendReliably(...)` then:

1. Creates a `messageId` (monotonic counter starting near current time)
2. Builds payload:
   - `fullPayload = [messageId][originalPayload]`
3. Wraps it using `UdpFrame.pack(type, fullPayload)`
4. Stores it in `outstandingPackets`
5. Sends immediately via the shared `DatagramSocket`

### 2) Receiver handles and ACKs it
On the receiver model:

- `<ModelName>-cmd-recv` receives the UDP datagram and enqueues it
- `<ModelName>-cmd-proc` dequeues and:
  1. `UdpFrame.unpack(...)`
  2. If `type == ACK`:
     - extract `ackedMessageId`
     - call `reliableSender.processAck(...)`
  3. Else if `type.usesReliableTransport()`:
     - read `messageId` (first 8 bytes)
     - dedupe by `(sender SocketAddress, messageId)`
     - send `ACK(messageId)` immediately
     - only call `onCommand(type, reader, from)` if it is new
  4. Else:
     - best-effort: call `onCommand(...)` with the full payload

### 3) Sender stops resending after ACK
When ACK arrives back at the sender:
- sender’s `<ModelName>-cmd-proc` processes it
- `ReliableUdpSender.processAck(messageId)` removes it from `outstandingPackets`
- resend thread will no longer resend it

---

## Deduplication: “process once” (best effort)

Receiver dedupe uses a bounded in-memory history:

- Key: `(SocketAddress from, long messageId)`
- Structures:
  - `processedSet` for O(1) contains checks
  - `processedOrder` for FIFO eviction
- Capacity: `PROCESSED_MESSAGE_HISTORY_CAPACITY = 10000`

Notes:
- duplicates are suppressed only while the entry remains in the last 10,000 processed messages
- dedupe state is not persisted across restarts

---

## Guarantees and non-guarantees

### Guarantees (practical)
- If the network drops a reliable datagram, sender retries automatically.
- If the ACK is dropped, sender retries and receiver re-ACKs.
- Receiver attempts to process a given reliable message at most once (within dedupe window).

### Non-guarantees / limitations
- **No ordering:** messages may arrive and be processed out of order.
- **No delivery callback:** sender does not notify the caller on success/failure.
- **Fixed retry policy:** no exponential backoff, no RTT adaptation.
- **Bounded dedupe window:** duplicates older than the dedupe history can be processed again.
- **MessageId uniqueness is local:** generated per process; uniqueness across restarts is “likely” but not formally guaranteed.

---

## How to make a new message type reliable

1. Assign it a stable numeric `code` in `MessageType`.
2. Add it to `usesReliableTransport()` return list.
3. Ensure receiver-side `onCommand(...)` reads the payload **after** the initial `messageId` long:
   - This is already handled by `ModelBase` (it consumes `messageId` before calling `onCommand`).

---

## Quick reference: relevant files

- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/msg/ReliableUdpSender.java`
- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/msg/UdpFrame.java`
- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/msg/PacketWriter.java`
- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/msg/PacketReader.java`
- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/baseClasses/ModelBase.java`
- `Infrastructure/src/main/java/com/fireFightingDroneSwarm/inf/enums/MessageType.java`
