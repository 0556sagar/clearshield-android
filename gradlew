#!/usr/bin/env bash
set -euo pipefail
if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle is not installed. Install Gradle 9.6.0 and JDK 17, then retry." >&2
  exit 127
fi
exec gradle "$@"
