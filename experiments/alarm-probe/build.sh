#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")" && pwd)
permissions=$(printf '%s\n' android.permission.SCHEDULE_EXACT_ALARM \
    android.permission.FOREGROUND_SERVICE android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK \
    android.permission.POST_NOTIFICATIONS android.permission.USE_FULL_SCREEN_INTENT)
exec bash "$root/../build-probe.sh" "$root" local.dynamicalarm.alarmprobe AlarmDeliveryTest \
    alarm-probe.apk "$permissions"
