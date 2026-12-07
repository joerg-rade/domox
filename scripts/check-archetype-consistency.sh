#!/usr/bin/env bash
#
# Archetype-consistency guardrail for DoMoX (the model-consistency rules, in the live dev DB).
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
#   The SAME contradiction appears in Coad's vocabulary, as the class's ClassType (its "colour"): a
#   subclass is a kind of its super-class, so it carries the super-class's colour — a ROLE can never
#   be a kind of a PARTY_PLACE_THING, nor a DESCRIPTION a kind of a MOMENT_INTERVAL.  The colour is
#   likewise suggested from the class's own shape alone (ClassArchetypeClassifier#suggestArchetype),
#   so the abstract ROLE "PartyRole" had subclasses spanning all four colours.  This script checks
#   BOTH rules.
#
#   The rules themselves live in code — domox.dom.crc.model.ModelConsistency
#   (#crossArchetypeGeneralizations and #crossColorGeneralizations), covered offline by
#   ModelConsistencyTest.  This script is the REAL-MODEL half: the same rules reproduced as SQL over
#   the live database, so the check runs against the model the diagram actually draws (the tests
#   build entities by hand and cannot see the data).
#
# What it does:
#   Lists every material generalization (approved association between two approved classes, type =
#   GENERALIZATION) whose two ends carry differing DddArchetype ordinals, and every such edge whose
#   two ends carry differing ClassType ordinals; exits non-zero if either list is non-empty.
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
#   1  a material generalization crosses two differing archetypes (or two differing colours)
#   2  the check could not run (container not up) — the caller should SKIP, not fail
#
# NOTE: like check-schema-drift.sh this is a dev-DB guardrail, not a CI check — CI has no grown
# database to read, so the offline half (ModelConsistencyTest) is what CI covers.
set -uo pipefail

# shellcheck source=scripts/lib/db.sh
. "$(dirname "$0")/lib/db.sh"
domox_db_require_container

# The material-generalization subquery, shared by both checks below.
MATERIAL_SQL=$(cat <<'SQL'
WITH material AS (
    SELECT c.id, c.source_id, c.target_id
    FROM domox.collaboratorcdd c
    WHERE c.type = 1                                          -- AssociationType.GENERALIZATION
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.id        AND r.status = 'APPROVED')
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.source_id AND r.status = 'APPROVED')
      AND EXISTS (SELECT 1 FROM domox.review r WHERE r.candidate_id = c.target_id AND r.status = 'APPROVED')
)
SQL
)

# DddArchetype and AssociationType are persisted by ORDINAL (EclipseLink default; see the enums'
# javadoc, which pin the order as a storage contract), so the SQL compares ordinals:
#   DddArchetype:      0 = ENTITY, 1 = VALUE_OBJECT, 2 = SERVICE
#   AssociationType:   1 = GENERALIZATION
# The CASE labels are for the human reading the failure, not for the comparison.
DDD_SQL="${MATERIAL_SQL}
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
ORDER BY s.candidatename, t.candidatename;"

# ClassType is likewise persisted by ordinal:
#   0 = MOMENT_INTERVAL, 1 = ROLE, 2 = DESCRIPTION, 3 = PARTY_PLACE_THING
# (Coad's four colours; see ClassType's javadoc, which pins the order as a storage contract.)
COAD_SQL="${MATERIAL_SQL}
SELECT s.candidatename
       || ' ('
       || CASE s.classtype WHEN 0 THEN 'Moment-Interval' WHEN 1 THEN 'Role' WHEN 2 THEN 'Description' WHEN 3 THEN 'Party/Place/Thing' ELSE '?' END
       || ') --|> '
       || t.candidatename
       || ' ('
       || CASE t.classtype WHEN 0 THEN 'Moment-Interval' WHEN 1 THEN 'Role' WHEN 2 THEN 'Description' WHEN 3 THEN 'Party/Place/Thing' ELSE '?' END
       || ')'
FROM material m
JOIN domox.classcdd s ON s.id = m.source_id
JOIN domox.classcdd t ON t.id = m.target_id
WHERE s.classtype <> t.classtype
ORDER BY s.candidatename, t.candidatename;"

failed=0

ddd_violations=$(docker exec "$CONTAINER" psql -U "$PSQL_USER" -d postgres -tA -c "$DDD_SQL") \
  || { echo "ERROR: could not query $SCHEMA in $CONTAINER"; exit 2; }

if [ -n "$ddd_violations" ]; then
  echo "DDD ARCHETYPE CONTRADICTION — a material generalization crosses two differing archetypes:"
  printf '  %s\n' "$ddd_violations"
  echo
  echo "A class inherits its super-class's identity semantics, so a <<Value Object>> cannot be a kind of"
  echo "<<Entity>> (nor an entity a kind of value object, nor either a kind of <<Service>>)."
  echo "Reconcile by reclassifying the child's dddArchetype to the parent's (the child's Coad classType is"
  echo "usually the misclassification), or — only where the domain confirms a non-is-a relation — re-model"
  echo "the edge.  The rule and its detector: domox.dom.crc.model.ModelConsistency."
  failed=1
fi

coad_violations=$(docker exec "$CONTAINER" psql -U "$PSQL_USER" -d postgres -tA -c "$COAD_SQL") \
  || { echo "ERROR: could not query $SCHEMA in $CONTAINER"; exit 2; }

if [ -n "$coad_violations" ]; then
  echo
  echo "COAD COLOUR CONTRADICTION — a material generalization crosses two differing ClassTypes:"
  printf '  %s\n' "$coad_violations"
  echo
  echo "A subclass is a kind of its super-class, so it carries the super-class's colour: a ROLE cannot be"
  echo "a kind of a Party/Place/Thing, nor a Description a kind of a Moment-Interval.  Reconcile by"
  echo "reclassifying the child's classType to the parent's (the same inheritance-beats-shape pass the"
  echo "pipeline now runs; the one-shot fix is CorpusIngestion#reconcileAllClassTypes).  The rule and its"
  echo "detector: domox.dom.crc.model.ModelConsistency#reconcileClassTypes."
  failed=1
fi

if [ "$failed" -ne 0 ]; then
  exit 1
fi

echo "OK: no material generalization crosses two differing DDD archetypes or two differing Coad colours."
