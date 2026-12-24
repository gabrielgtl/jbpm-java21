#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
export JAKARTA=1
export LAB_DIR="${LAB_DIR:-$root/.local/reanudacion-jakarta}"
exec "$root/docs/java21/reanudacion/run.sh"
