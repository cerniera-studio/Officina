#!/usr/bin/env bash
# TEMPORARY: the keyboard check alone (to be undone)
adb install -r Officina.apk
bash tools/keys.sh shot- | tee shapes.txt; r=${PIPESTATUS[0]}
adb logcat -d > app-log.txt; exit $r
