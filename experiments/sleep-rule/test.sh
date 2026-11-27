#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")" && pwd)
classes=$(mktemp -d "${TMPDIR:-/tmp}/dynamic-alarm-sleep-rule.XXXXXXXX")
trap 'rm -rf "$classes"' EXIT

if [[ -n ${PROBE_JDK:-} ]]; then
    export PATH="$PROBE_JDK/bin:$PATH"
fi

package_dir=local/dynamicalarm/sleeprule
core="$root/../../core/src"
javac --release 11 -encoding UTF-8 -Xlint:all -Werror -d "$classes" \
    "$core/main/java/$package_dir/"*.java "$core/test/java/$package_dir/SleepWakeRuleTest.java"
java -cp "$classes" local.dynamicalarm.sleeprule.SleepWakeRuleTest
