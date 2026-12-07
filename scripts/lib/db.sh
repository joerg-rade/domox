#!/usr/bin/env bash
#
# Shared dev-DB preamble for the DoMoX guardrail scripts that read the live local Postgres
# container (check-schema-drift.sh, check-archetype-consistency.sh).  This file is SOURCED, never
# executed directly.
#
# Why it exists:
#   Both scripts query the same local dev container and must fail the same way when it is not up —
#   exit 2 ("the check could not run; the caller should SKIP, not fail"), never exit 1.  That
#   preamble was copy-pasted into each, so the container name and the exit code lived in two places;
#   it lives here once now.
#
# Sets, from the environment (defaults match the local dev setup):
#   DOMOX_DB_CONTAINER -> CONTAINER   (default: domox-db)
#   DOMOX_DB_SCHEMA    -> SCHEMA      (default: domox)
#   DOMOX_DB_USER      -> PSQL_USER   (default: postgres)
#
# Provides:
#   domox_db_require_container   exit 2 with a message if $CONTAINER is not running
#
# Callers keep their own `set -uo pipefail`; this file sets nothing.

CONTAINER="${DOMOX_DB_CONTAINER:-domox-db}"
SCHEMA="${DOMOX_DB_SCHEMA:-domox}"
PSQL_USER="${DOMOX_DB_USER:-postgres}"

domox_db_require_container() {
  docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "$CONTAINER" \
    || { echo "ERROR: container $CONTAINER is not running (start it: docker start $CONTAINER)"; exit 2; }
}
