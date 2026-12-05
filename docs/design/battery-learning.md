[VibeDock](../../README.md) › **Design: battery level learned by the server**

# Battery level learned by the server

Status: implemented in server 0.6.2 (steps 1 to 4 below), extended in a later release with a weighted curve of several discharges, a confidence level, a reset and the display icon (see *Percentage in the administration* and *Values in the implementation*); taking over reference values (`seeded`) is not built yet.

Goal: a battery percentage in the administration that is earned from the measurements of each display itself. The
firmware only measures the cell voltage (`battery_mV` in the device metrics) and estimates a coarse step from a fixed
curve; the server learns what the voltage of this cell, charger and board means.

## Rules

1. **No foreign calibration.** What was learned on one device is never applied to another, not even to one of the same
   board: cell, cable, charger, voltage divider and age differ. Reference data (below) never calibrates a device.
2. **Off until switched on.** A new device shows its battery as `unknown` in the administration. After an explicit
   activation per device it uses only the conservative base curve of the firmware.
3. **Learned from its own metrics.** Only the metrics the server stored for this device are used.
4. **Seeded is not learned.** Taking over reference values needs an explicit administrator action and is marked
   `seeded`, never `learned`. A reference may only appear as a comparison in the diagnosis ("the full voltage is in the
   range of known 1S Li-ion references").

## What counts as a discharge

A rise of the voltage proves nothing: it can be the recovery after a load peak, noise or another power source. The
server therefore never derives "charging" from the voltage. It knows two things only: *discharge confirmed* and
*nothing learned*.

- A **decline** starts with the first measurable fall beyond the noise of the measurement, over several readings.
- A decline is **confirmed as a discharge** when it ends in a failure: the readings stop, the last value lies in the
  limit range, and the next start is a `power-on` with an unknown run before. A failure at a high voltage is a power cut or
  a pulled cable and proves nothing.
- A decline is also confirmed when the voltage **reaches the limit range**, without waiting for the failure. The first
  limit range is everything below the lowest step of the base curve (3520 mV), for this device only.
- A decline that ends before (the voltage rises, USB or a charger) stays a candidate and is dropped. It teaches nothing
  and is not called charging.
- Rises and flat stretches teach nothing.

A confirmed discharge teaches retroactively from the start of the decline to the failure. The failure is the anchor for
0 %; the start of the decline is the upper anchor and is marked as such (it is not necessarily a full cell).

## Smoothed metrics

The stored raw values stay as they are. A smoothed series is derived when reading (no migration, the method can improve
without losing data):

- median of three against outliers (radio load pulls the voltage down for a moment), then a moving average;
- reset at a new run (boot id) and at gaps of more than about 15 minutes; the first reading after a start does not count;
- columns `smoothed_mV` and the slope in mV/h, and a neutral phase `flat` or `decline_candidate`; never "charging";
- in the export (CSV, Excel) and as a second line next to the raw voltage in the metrics view.

## Percentage in the administration

- Two states while switched on: **learning** (no usable discharge yet: a confirmed discharge spanning at least 0.3 V) and
  **established** (at least one). `unknown` is shown only while learning.
- The curve is the weighted mean of the last four usable discharges, newest first, weighted 4, 3, 2, 1; older ones are
  ignored. One curve per discharge first (100 % at its start, 0 % at a failure, 10 % at the end of one that only reached
  the limit range, made monotone), interpolated onto a common 10 mV grid; at each grid voltage the weighted mean over the
  curves that cover it (weights renormalised; no extrapolation per curve; a voltage no curve covers takes the mean of its
  covered neighbours). Above the highest voltage any used discharge covers the percentage is 100 %; below the lowest it
  is 0 % if a used discharge ended in a failure, else the lowest merged value. Monotone once more.
- **Confidence:** low with only limit-range discharges among those used, medium with one that ended in a failure, high
  with two or more. Shown next to the percentage, with how many confirmed discharges the curve rests on.
- The value is marked `learned` (or `seeded`).
- **Reset:** an administrator can start a device's learning over; a cut-off time is kept per device (`battery-level.json`)
  and discharges that ended before it no longer count, applied before the last four are chosen. Nothing measured is
  deleted; the switch itself is unaffected by a reset.
- **Contact lost at a low level:** a device that stops contacting the server while its last value lies in the limit range
  shows 0 % once the loss is confirmed (no pull for about three expected intervals). If it comes back with a clearly
  higher voltage, the 0 % was an empty cell that was charged; the value follows the new voltage on its own.
- Contact lost at a higher level is shown as offline with the last value and its age, never as 0 %.
- **Display icon:** once established and current (not offline), the display's own image uses this percentage instead of
  the firmware's step of 20 %; a stale (offline) or not yet established value leaves the firmware's own report.
- The administration's metrics page shades the discharges a device's current curve rests on over the voltage chart.

## Reference data

Measurements of one device (for example a Waveshare 1.54 with a known cell) may be kept as a referenced data set, only
to test the learning, validate conservative starting limits, find differences between builds and document optional
example profiles later:

- board model and hardware revision; chemistry, cell count and, if known, capacity;
- observed voltages, discharge phases and the result of the learning; firmware version;
- an anonymised or no device identifier.

Example: a 1.54-inch e-paper on firmware 0.6.2, one cell, capacity unknown. The voltage fell from 4170 mV to 3290 mV in
90 minutes (readings every 5 minutes), then the display failed and started again as `power-on` after the cell was
charged. That decline is confirmed, the rise after it is not classified.

## Values in the implementation

- Smoothing: median of three readings, then the mean of the last three; reset at a new run and after a gap of more than 15 minutes.
- Decline candidate: the smoothed voltage falls by at least 100 mV per hour over a window that really covers 30 minutes (a shorter fall is no decline); the
  decline starts at the highest smoothed point in the 30 minutes before the first candidate and ends when the voltage
  rises 30 mV above its lowest point, or with the run.
- Limit range: the smoothed voltage below 3520 mV (the lowest step of the firmware's base curve); a single raw dip never
  counts. Failure: the last smoothed value of the run is in the limit range and the next sample belongs to a start of
  kind `power-on` or `brownout`.
- Percentage: the time since the start of the decline stands for the charge used (steady load): 100 % at the start, 0 %
  at a failure, 10 % at the end of a discharge that only reached the limit range, per discharge. Usable: spans at least
  0.3 V (narrower ones are skipped, not counted). The curve is the weighted mean of the last four usable discharges
  (newest first, weighted 4, 3, 2, 1) on a common 10 mV grid (`BatteryCurve`); the value comes from the latest smoothed
  voltage on that curve.
- Confidence: low (only limit-range discharges used), medium (one failure among those used), high (two or more).
- Contact lost: no sample for 15 minutes (three intervals). The learned discharges are kept for five minutes.
- Switch and reset cut-off per device: `battery-level.json` in the data directory; nothing else is stored.

## Open points

- Whether a load that changes (a display with a backlight) needs more than the time axis per discharge.
- Whether the firmware should report the last voltage in its next start line (`previousMillivolts`), which would confirm a
  failure without an own reading shortly before it.
- Taking over reference values (`seeded`) is not built yet.
