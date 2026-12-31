# Product Requirements Document (PRD): NanoVNApe Companion (Android)

## 1. Document Metadata & Header

* **Title:** NanoVNApe Companion for Android — Software Requirements Specification & PRD
* **Version:** 1.0 (Draft)
* **Author(s):** Product & Engineering Lead
* **Status:** Draft for Review
* **Target Release:** v1.0 MVP
* **Upstream Reference:** *NanoVNApe Companion V0.7* by **TheSmokinApe** (HTML/Web Serial reference implementation)

---

## 2. Problem Statement

Existing Android NanoVNA applications parse sweep data and render synthetic charts instead of mirroring the device's physical display. Consequently, users lose access to firmware-specific screens, custom menus, and Expert views (such as those in NanoVNApe firmware) that do not map to a standard S-parameter plot. Meanwhile, the reference *NanoVNApe Companion V0.7* web application relies on the Web Serial API, which requires a desktop Chrome or Edge browser and cannot run on Safari, Firefox, or iOS/iPadOS browsers. Field operators using NanoVNA-H and NanoVNA-H4 units need a native Android companion that mirrors the exact hardware framebuffer over USB OTG without firmware-specific UI reinterpretation.

---

## 3. Solution Overview

The system will deliver a native Android application that connects to a NanoVNA-H or NanoVNA-H4 over USB CDC-ACM serial at 115200 baud. It will request an initial full-screen RGB565 bitmap via the `capture` command, stream incremental `bulk` and `fill` dirty-rectangle updates via `refresh on`, forward pointer touch/drag/release events to the device screen coordinates, and temporarily pause live screen updates only when exporting calibrated Touchstone (`.s1p` / `.s2p`) files.

---

## 4. Use Cases & Jobs-to-Be-Done

* **Live Field Mirroring:** When operating a NanoVNA-H or H4 outdoors on a small screen, the user connects the analyzer to an Android phone or tablet to view an exact, larger-scale copy of the device screen.
* **Remote Touch Control:** When the analyzer is mounted awkwardly or connected to a test jig, the user taps or drags directly on the mirrored Android display to navigate firmware menus.
* **Firmware-Agnostic Inspection:** When running NanoVNApe (including Expert screens on H4) or other NanoVNA-D derivatives, the user views the exact rendered pixels regardless of layout or firmware version.
* **Quick Documentation & Sharing:** When tuning an antenna, the user captures a PNG screenshot of the exact display or exports the active calibrated sweep as a Touchstone `.s1p` or `.s2p` file.

---

## 5. Value Proposition

We help NanoVNA-H and NanoVNA-H4 operators view and control their analyzer on Android by mirroring the exact RGB565 hardware framebuffer over USB serial with touch passthrough and calibrated Touchstone export.

---

## 6. Target Personas

* **Primary Persona — Field Antenna Builder / Amateur Radio Operator:** Uses a NanoVNA-H (320×240) or NanoVNA-H4 (480×320) portable with an Android phone or tablet via USB OTG; values exact screen fidelity and reliable single-handed export.
* **Secondary Persona — Bench Technician / Experimenter:** Uses NanoVNApe Expert screens and exports calibrated `.s1p`/`.s2p` files for further RF analysis on desktop tools.
* **Stakeholder — Upstream Community:** Expects clear attribution to **TheSmokinApe** for the *NanoVNApe Companion V0.7* protocol and workflow reference.

---

## 7. Goals & Success Criteria

* **Display Fidelity:** Mirror 100% of rendered pixels from NanoVNA-H (320×240) and NanoVNA-H4 (480×320) firmware displays using nearest-neighbor scaling without interpolation blur.
* **Stream Stability:** Maintain zero unrecovered frame freezes during continuous 10-minute `refresh on` sessions; recover automatically from interleaved command echoes using prompt/trailer resynchronization.
* **Touch Responsiveness:** Deliver touch presses within the firmware's minimum press window (90 ms press-to-release guard) and throttle drag updates to prevent serial saturation.
* **Export Accuracy:** Produce valid Touchstone `# Hz S RI R 50` files matching the analyzer's active frequency list and calibrated `data 0` (S11) / `data 1` (S21) arrays.

---

## 8. User Experience & Design

* **Main Screen:** Top status bar with connection state pill (`Not connected`, `Choosing port`, `Opening`, `Loading screen`, `Connected`, `Port busy`, `Reading sweep`, `Unplugged`), primary `Connect` / `Disconnect` button, `Refresh screen`, `Save PNG`, `Save S1P`, `Save S2P`, zoom controls (`1×`, `1.5×`, `2×`, `Fit`), and `Show taps` toggle.
* **Viewport Stage:** Centered dark bezel containing the crisp, pixelated screen canvas with optional tap-ripple visual feedback and live `(x, y)` coordinate readout on touch/hover.
* **Diagnostics Drawer / Panel:** Displays link telemetry (`Updates / s`, `Data KB/s`, `Taps sent`, `Resyncs`), first-run connection steps (hidden when connected), and a rolling activity log (capped at 200 entries).
* **Attribution:** Includes an About/footer credit referencing *NanoVNApe Companion V0.7* by **TheSmokinApe**.

---

## 9. Key Features & Releases

* **Phase 1 — MVP Core (v1.0):**
  * USB CDC-ACM serial connection (VID `0x0483`, PID `0x5740`) plus an optional "List all serial ports" fallback.
  * Stream parser supporting `capture` full frames, `bulk` and `fill` packets, RGB565→ARGB conversion, auto-detection of H (`320×240`) vs H4 (`480×320`), and resync recovery.
  * Nearest-neighbor framebuffer rendering with `1×`, `1.5×`, `2×`, and `Fit` zoom modes.
  * Touch passthrough (`touch x y` / `release x y`) with 60 ms drag throttling, 90 ms minimum press hold, and optional tap ripple.
  * Clean disconnect sending `refresh off` before closing the serial port.
* **Phase 2 — Export & Field Utilities (v1.1):**
  * PNG screenshot export of the current framebuffer.
  * Calibrated Touchstone `.s1p` and `.s2p` export via the `refresh off` → `cal` → `frequencies` / `data 0` / `data 1` → `capture` → `refresh on` sequence.
  * Keep-screen-on toggle while connected and persistent activity log sharing.

---

## 10. Granular Requirements Table

| ID | Feature / Module | User Story | EARS Requirement Statement | Verification Method |
| :--- | :--- | :--- | :--- | :--- |
| **FR-01** | USB Connection | As a user, I want to connect to my NanoVNA over USB OTG. | WHEN the user triggers Connect, the system SHALL enumerate USB serial devices matching VID `0x0483` and PID `0x5740`. | Integration test with H/H4 hardware |
| **FR-02** | USB Fallback | As a user with a clone/different adapter, I want to pick any serial device. | WHERE the user selects "List all serial ports", the system SHALL display all available USB CDC-ACM serial ports. | Integration test |
| **FR-03** | Port Open | As a user, I want reliable serial framing. | WHEN opening a selected serial port, the system SHALL configure the link to 115200 baud, 8 data bits, 1 stop bit, and no parity. | Unit / hardware test |
| **FR-04** | Initial Sync | As a user, I want the full screen displayed on connect. | WHEN the serial port opens, the system SHALL send an empty line terminator followed by the `capture` command. | Serial log inspection |
| **FR-05** | Capture Retry | As a user, I want the app to recover if the first capture drops. | IF no `capture` echo arrives within 2500 ms of sending `capture`, THEN the system SHALL resend the `capture` command. | Simulated timeout unit test |
| **FR-06** | Model Detection | As an H or H4 owner, I want the screen size detected automatically. | WHEN a full capture frame finishes 320×240×2 bytes and is followed by `ch> `, `bulk\r\n`, or `fill\r\n`, the system SHALL set the framebuffer dimensions to 320×240 (NanoVNA-H). | Unit test with H byte dump |
| **FR-07** | Model Detection | As an H4 owner, I want the H4 resolution selected automatically. | WHEN a full capture frame does not terminate after 320×240×2 bytes and reaches 480×320×2 bytes, the system SHALL set the framebuffer dimensions to 480×320 (NanoVNA-H4). | Unit test with H4 byte dump |
| **FR-08** | Live Streaming | As a user, I want continuous screen updates after connect. | WHEN the initial `capture` frame completes, the system SHALL send `refresh on` to enable incremental screen updates. | Serial log inspection |
| **FR-09** | Packet Parsing | As a user, I want incremental region updates drawn accurately. | WHILE live updates are active, the system SHALL decode `bulk\r\n` packets as big-endian RGB565 pixel arrays mapped to the specified `(x, y, w, h)` rectangle. | Unit test with packet fixture |
| **FR-10** | Packet Parsing | As a user, I want solid-fill updates drawn accurately. | WHILE live updates are active, the system SHALL decode `fill\r\n` packets by filling the `(x, y, w, h)` rectangle with a single big-endian RGB565 pixel value. | Unit test with packet fixture |
| **FR-11** | Stream Resync | As a user, I want the stream to recover from corrupted packets. | IF a packet trailer does not match `ch> \r\n`, THEN the system SHALL scan up to 96 bytes ahead for the next valid trailer and increment the resync counter. | Unit test with corrupted stream |
| **FR-12** | Pixel Scaling | As a user, I want sharp pixel rendering at every zoom level. | The system SHALL render the framebuffer using nearest-neighbor scaling without bilinear interpolation. | UI visual inspection |
| **FR-13** | Zoom Controls | As a user, I want to adjust the displayed screen size. | WHEN the user selects `1×`, `1.5×`, `2×`, or `Fit`, the system SHALL resize the viewport canvas to the selected scale factor while preserving aspect ratio. | UI test |
| **FR-14** | Touch Press | As a user, I want to tap the NanoVNA screen remotely. | WHEN the user presses the mirrored screen while connected and not exporting, the system SHALL send `touch x y` with coordinates clamped to `[0, W-1]` and `[0, H-1]`. | Unit / hardware test |
| **FR-15** | Touch Drag | As a user, I want to drag sliders or menus without flooding serial. | WHILE the user drags on the mirrored screen, the system SHALL send `touch x y` no more frequently than once every 60 ms. | Unit test |
| **FR-16** | Touch Release | As a user, I want short taps to register reliably on firmware. | WHEN the user releases the mirrored screen, the system SHALL wait until at least 90 ms have elapsed since press start before sending `release x y`. | Unit test |
| **FR-17** | PNG Export | As a user, I want to save a screenshot of the current screen. | WHEN the user triggers Save PNG, the system SHALL export the current framebuffer as a PNG image named with the current date and time. | Functional test |
| **FR-18** | S1P/S2P Export | As a user, I want to export calibrated sweep data in Touchstone format. | WHEN the user triggers Save S1P or Save S2P, the system SHALL send `refresh off`, wait 300 ms, discard buffered screen bytes, execute `cal`, read `frequencies` and `data 0` (plus `data 1` for S2P), and write a `# Hz S RI R 50` Touchstone file. | Functional test + Touchstone validator |
| **FR-19** | S2P Placeholder | As an RF user, I want valid 2-port Touchstone formatting. | WHEN exporting an S2P file, the system SHALL write `0 0 0 0` for the unmeasured S12 and S22 real/imaginary values. | Unit test |
| **FR-20** | Post-Export Resume | As a user, I want live mirroring to resume after exporting sweep data. | WHEN an S1P or S2P export finishes or fails while still connected, the system SHALL request a new `capture` and send `refresh on`. | Integration test |
| **FR-21** | Clean Disconnect | As a user, I want the NanoVNA left in a normal state on disconnect. | WHEN the user triggers Disconnect, the system SHALL send `refresh off` and wait 120 ms before closing the serial port. | Hardware test |
| **FR-22** | Unplug Handling | As a user, I want graceful recovery if the cable is pulled. | IF the USB device detaches unexpectedly, THEN the system SHALL close the port, reset connection state, and display `Unplugged`. | Hardware test |
| **NFR-01** | Performance | As a user, I want low-latency screen updates without GC churn. | The system MUST reuse a single preallocated RGB565-to-ARGB lookup table (65,536 entries) and a single backing framebuffer bitmap per screen dimension. | Profiler / code review |
| **NFR-02** | Export Timeout | As a user, I want exports to fail cleanly instead of hanging. | The system MUST abort an S1P/S2P read sequence if no complete reply arrives within 6000 ms. | Unit test |
| **NFR-03** | Log Memory | As a user, I want bounded memory usage during long sessions. | The activity log MUST retain no more than the most recent 200 entries. | Unit test |
| **NFR-04** | Attribution | As a community project, I want upstream credit preserved. | The application SHOULD display attribution to *NanoVNApe Companion V0.7* by **TheSmokinApe** in its About section or footer. | UI review |

---

## 11. Out of Scope & Decision Tracker

### Out of Scope (v1.0)
* Re-plotting or recalculating S-parameters into custom native Smith charts or SWR graphs (explicitly excluded to preserve exact firmware screen fidelity).
* Bluetooth / Wi-Fi wireless transport (USB OTG serial only in v1.0).
* Firmware flashing or DFU updates.
* iOS / iPadOS support.

### Key Decision Tracker
* **D-01 (Protocol Mode):** Adopt raw framebuffer mirroring (`capture` + `bulk`/`fill`) rather than sweep-data reconstruction to guarantee compatibility with NanoVNApe Expert screens and arbitrary firmware layouts.
* **D-02 (S-Parameter Export):** Pause live updates (`refresh off`) during `.s1p`/`.s2p` reads rather than attempting concurrent interleaved text/binary parsing.
* **D-03 (Repository Naming & Credit):** Name the GitHub repository `nanovnape-android` or `nanovnape-companion-android` and include explicit credit to **TheSmokinApe** in the `README.md`, GitHub description, and app About screen.