#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -f target/hotel-booking-system-1.0-SNAPSHOT.jar ]]; then
    mvn clean verify
fi
exec python3 scripts/monitoring.py start
