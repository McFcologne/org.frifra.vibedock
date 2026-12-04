[VibeDock](../../README.md) › [Design](battery-learning.md) › **E-paper battery measurements**

# How long the e-paper runs on its battery

Measured runs of the Waveshare ESP32-S3-ePaper-1.54 (V2) with battery power saving on. Every run is one row here;
the numbers come from the metrics the server stores (`battery_mV`, five-minute samples) and from the display's own
log. Nothing in this file is estimated: a run only counts when it ends by itself.

## Run 1 — 30 November to 1 December 2026, firmware 0.6.3-7-gc6917f5

| | |
| --- | --- |
| Boot | `6abe9733`, no restart in between |
| Total uptime | 28 h 30 min (the first ~4 h on USB, 60-second pulls) |
| **On battery** | **24 h 15 min**, 30.11. 11:47 → 01.12. 12:02 UTC |
| Voltage | **4010 mV → 2970 mV**, 1040 mV in all, 43 mV/h on average |
| Pull interval | 5 minutes (light sleep in between, the picture stays) |
| Wi-Fi | iPhone hotspot, −20 to −50 dBm; no drops |
| Memory | 236 KB free, lowest 178 KB; no crash, no unexpected start |
| End | Last picture at 12:02:31 UTC (13:02 on the display). Three more wakes at 12:08, 12:13 and 12:18 found Wi-Fi but no pull got through: the cell sags under the radio. Switched on again by hand at 12:38. |

### What it costs

| Section | Voltage | Rate |
| --- | --- | --- |
| 30.11. 11:47–15:19, server reachable | 4010 → 3890 mV | 34 mV/h |
| 30.11. 15:19 – 01.12. 08:14, server **not** reachable | 3890 → 3370 mV | 31 mV/h |
| 01.12. 08:14–12:02, server reachable | 3370 → 2970 mV | 105 mV/h |

Two things to read from this. A wake that finds no server costs as much as one that fetches a picture (31 against
34 mV/h): the waking and the radio are the consumption, not the transfer. And the 105 mV/h at the end are not a
higher draw but the knee of the lithium cell below 3.4 V.

### Remaining runtime by voltage

Measured, from this run; the middle is interpolated along the 31 mV/h of the night.

| Voltage | Runtime left | Share |
| --- | --- | --- |
| 3980 mV | 23.9 h | 99 % |
| 3840 mV | 19.1 h | 79 % |
| 3690 mV | 14.2 h | 59 % |
| 3550 mV | 9.7 h | 40 % |
| 3430 mV | 4.5 h | 19 % |
| 3050 mV | 0.3 h | 1 % |
| 2970 mV | 0 | 0 |

These are the thresholds `client_policy::batteryEstimate` uses for its 20 % steps. The table before them put
everything under 3520 mV at 1 %, which was nine hours — a good third of the run — shown as empty.

## Open

- The run did not start from a full cell: 4010 mV is about 85 % of 4.2 V. A run from a full charge should be longer.
- The voltage is only reported while the display runs on its battery, so there is no charging curve yet and no
  measured charging time. The display's own status page shows the voltage while it charges.
- One cell, one board, at room temperature. A second run is what makes the table trustworthy.
