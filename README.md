# ELM327 CAN Sniffer & Logger (Android)

A lightweight Android app built in Kotlin to connect to a generic Bluetooth **ELM327 OBD-II adapter**, monitor raw CAN bus traffic (`AT MA`), and log timestamped frames to a CSV file.

---

## Features
- **Bluetooth Classic (SPP) Connection:** Connects directly to paired ELM327 adapters via the standard Serial Port Profile (`00001101-0000-1000-8000-00805F9B34FB`).
- **Raw CAN Sniffing:** Automatically configures the adapter with `AT Z`, `AT E0`, `AT L0`, `AT H1`, `AT S1`, `AT CAF0`, and `AT SP 6` (ISO 15765-4 CAN, 11-bit ID, 500 kbaud).
- **Optional CAN ID Filtering (`AT CRA`):** Enter a specific CAN ID before connecting to prevent `BUFFER FULL` errors on cheap ELM327 clones.
- **Live Monitor & CSV Logging:** Displays incoming frames in real time and saves every frame with a millisecond timestamp to a `.csv` file.
- **Cloud APK Builds:** Includes a GitHub Actions workflow (`.github/workflows/build.yml`) to compile the debug APK automatically without installing Android Studio.

---

## Requirements
- Android phone running **Android 7.0 (API 24) or higher**
- A paired Bluetooth **ELM327 OBD-II adapter** (v1.5 clones recommended; some v2.1 clones do not support `AT CAF0` or `AT MA`)
- Vehicle with an OBD-II port (or a bench CAN bus setup)

---

## How to Use
1. **Pair First:** Open your phone's Bluetooth settings and pair your ELM327 adapter (default PIN is usually `1234` or `0000`).
2. **Open the App:** Grant the Bluetooth permissions when prompted and select your ELM327 adapter from the dropdown.
3. **Optional Filter:** Type a CAN ID (e.g., `123`) in the filter box to reduce bus traffic and avoid `BUFFER FULL` overflows.
4. **Log Traffic:** Tap **Connect & Start** to begin sniffing.
5. **Stop & Save:** Tap **Stop & Save** when finished.

---

## Where Logs Are Saved
Logs are saved in the app's external files directory (no extra storage permissions required):

```text
Android/data/com.example.elmcansniffer/files/can_log_YYYYMMDD_HHMMSS.csv
