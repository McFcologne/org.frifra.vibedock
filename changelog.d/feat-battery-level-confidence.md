- **Learned battery level: weighted curve, confidence and a reset.** The learned percentage now comes from the
  weighted mean of a display's last four confirmed discharges (newest counts most), not only its latest one. A
  confidence (low, medium, high) is shown next to the percentage with how many discharges it rests on; "learning"
  and "established" replace the earlier always-on single curve. An administrator can reset a display's learning
  (a cut-off time, nothing measured is deleted), and the device's metrics page shades the discharges the current
  curve rests on over its voltage chart. Once established and current, the display's own image uses this
  percentage instead of the firmware's step of 20 %.
