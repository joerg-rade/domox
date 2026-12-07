#!/usr/bin/env bash
#
# Archetype-consistency guardrail for DoMoX (the DDD model-consistency rule, in the live dev DB).
#
# Why this exists:
#   A class's DDD archetype (ENTITY / VALUE_OBJECT / SERVICE) is derived from the class's OWN shape
#   (ClassArchetypeClassifier#suggestDddArchetype) and an edge's kind from the edge alone
#   (ClassDiagram#edgeOf).  Nothing cross-checks the two, so the model can — and did — draw a
#   <<Value Object>> as a kind of <<Entity>>: a material GENERALIZATION whose two ends disagree about
#   whether the thing is distinguished by identity or by its values.  That is a DDD contradiction, and
#   it was invisible to every other guardrail (the geometry invariants, the schema drift check, the
#   unit tests) because each of the two facts is individually well-formed.
#
#   The rule itself lives in code — domox.dom.crc.model.ModelConsistency
#   (#crossArchetypeGeneralizations), covered offline by ModelConsistencyTest.  This script is the
#   REAL-MODEL half: the same rule reproduced as SQL over the live database, so the check runs against
#   the model the diagram actually draws (the tests build entities by hand and cannot see the data).
#
# What it does:
#   Lists every material generalization (approved association between two approved classes, type =
#   GENERALIZATION) whose two ends carry differing DddArchetype ordinals, and exits non-zero if any.
#
# Usage:
#   bash scripts/check-archetype-consistency.sh
#
#   Configurable via env vars (defaults match the local dev setup):
#     DOMOX_DB_CONTAINER docker container name   (default: domox-db)
#     DOMOX_DB_SCHEMA    Postgres schema         (default: domox)
#     DOMOX_DB_USER      psql user               (default: postgres)
#
# Exit codes:
#   0  no violation (or nothing to check)
#   1  a material generalization crosses two differing archetypes
#   2  the check could not run (container not up) — the caller should SKIP, not fail
#
# NOTE: like check-schema-drift.sh this is a dev-DB guardrail, not a CI check — CI has no grown
# database to read, so the offline half (ModelConsistencyTest) is what CI covers.
set -uo pipefail

CONTAINER="${DOMOX_DB_CONTAINER:-domox-db}"
SCHEMA="${DOMOX_DB_SCHEMA:-domox}"
PSQL_USER="${DOMOX_DB_USER:-postgres}"

docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "$CONTAINER" \
  || { echo "ERROR: container $CONTAINER is not running (start it: docker start $CONTAINER)"; exit 2; }

# DddArchetype and AssociationType are persisted by ORDINAL (EclipseLink default; see the enums'
# javadoc, which pin the order as a storage contract), so the SQL compares ordinals:
#   DddArchetype:      0 = ENTITY, 1 = VALUE_OBJECT, 2 = SERVICE
#   AssociationType:   1 = GENERALIZATION
# The CASE labels are for the human reading the failure, not for the comparison.
SQL=$(cat <<'SQL'
WITH material AS (
    SELECT c.id, c.source_id, c.target_id
    FROM domox.collaboratorcdd c
    WHERE c.type = 1                                          -- AssociationType.GENERALIZATION
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.id        AND r.status = 'APPROVED')
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.source_id AND r.status = 'APPROVED')
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.target_id AND r.status = 'APPROVED')
)
SELECT s.candidatename
       || ' ('
       || CASE s.dddarchetype WHEN 0 THEN 'Entity' WHEN 1 THEN 'Value Object' WHEN 2 THEN 'Service' ELSE '?' END
       || ') --|> '
       || t.candidatename
       || ' ('
       || CASE t.dddarchetype WHEN 0 THEN 'Entity' WHEN 1 THEN 'Value Object' WHEN 2 THEN 'Service' ELSE '?' END
       || ')'
FROM material m
JOIN domox.classcdd s ON s.id = m.source_id
JOIN domox.classcdd t ON t.id = m.target_id
WHERE s.dddarchetype <> t.dddarchetype
ORDER BY s.candidatename, t.candidatename;
SQL
)

violations=$(docker exec "$CONTAINER" psql -U "$PSQL_USER" -d postgres -tA -c "$SQL") \
  || { echo "ERROR: could not query $SCHEMA in $CONTAINER"; exit 2; }

if [ -n "$violations" ]; then
  echo "DDD ARCHETYPE CONTRADICTION — a material generalization crosses two differing archetypes:"
  printf '  %s\n' "$violations"
  echo
  echo "A class inherits its super-class's identity semantics, so a <<Value Object>> cannot be a kind of"
  echo "<<Entity>> (nor an entity a kind of value object, nor either a kind of <<Service>>)."
  echo "Reconcile by reclassifying the child's dddArchetype to the parent's (the child's Coad classType is"
  echo "usually the misclassification), or — only where the domain confirms a non-is-a relation — re-model"
  echo "the edge.  The rule and its detector: domox.dom.crc.model.ModelConsistency."
  exit 1
fi

echo "OK: no material generalization crosses two differing DDD archetypes."
