#!/bin/bash
# Real battery-drain check for Unscroll. Run from a PC with the phone connected over adb, then UNPLUG THE CHARGER
# and leave the phone alone (screen off) for 1-8 hours. Re-run with "report" to read the result.
#
#   bash docs/battery_drain_check.sh start    (phone must be unplugged right after this)
#   bash docs/battery_drain_check.sh report   (after the wait)
#
# It uses Android's own accounting: batterystats since reset, the app's estimated mAh, and the battery level/charge counter.
ADB="${ADB:-adb}"
PKG=com.oryvii.unscroll
case "$1" in
  start)
    "$ADB" shell dumpsys batterystats --reset >/dev/null
    echo "start level=$("$ADB" shell dumpsys battery | grep -m1 level | tr -d ' ')" \
         "charge_counter=$("$ADB" shell cat /sys/class/power_supply/battery/charge_counter 2>/dev/null) at $(date +%T)"
    echo "Now unplug the charger and leave the phone idle."
    ;;
  report)
    echo "now   level=$("$ADB" shell dumpsys battery | grep -m1 level | tr -d ' ')" \
         "charge_counter=$("$ADB" shell cat /sys/class/power_supply/battery/charge_counter 2>/dev/null) at $(date +%T)"
    "$ADB" shell dumpsys batterystats --charged | grep -E "Time on battery|Time on battery screen off|Discharge amount|Screen off discharge"
    UIDNAME=$("$ADB" shell dumpsys batterystats --charged | grep -m1 -oE "UID u0a[0-9]+: [0-9.]+ .*" | head -1)
    "$ADB" shell dumpsys batterystats --charged $PKG | grep -E "UID u0a[0-9]+:" | head -2
    echo "Compare the app's mAh with the total drained (Discharge amount x battery capacity)."
    ;;
  *) echo "usage: $0 start|report" ;;
esac
