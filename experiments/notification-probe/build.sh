#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")" && pwd)
exec bash "$root/../build-probe.sh" "$root" local.dynamicalarm.notificationprobe \
    SleepEventTest notification-probe.apk ''
