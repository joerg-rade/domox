-- =====================================================================================
-- DoMoX — wipe the DERIVED model so it can be re-derived from the corpus  (TODO-01)
-- =====================================================================================
--
-- What "derived" means here.  Everything below is COMPUTED from the corpus; none of it is
-- source data:
--
--     sentence / typeddependency   Phase 1 INPUT — the NLP parse, NOT wiped (expensive, and
--                                  the whole point of starting a re-run at Phase 1 rather
--                                  than at the NLP call)
--     rulematch                    Phase 1 OUTPUT — one row per rule firing
--     classcdd / attributecdd /    Phase 2 OUTPUT — the candidates
--     responsibilitycdd /
--     collaboratorcdd /
--     responsibilityparameter
--     review                       the review decisions, which hang off a candidate id
--     subdomain                    the partition of the approved classes
--     document / corpus /          source data, NOT wiped
--     domainmodel
--
-- WHY THE RULE MATCHES MUST GO TOO.  `RuleMatches#create` de-duplicates by match signature
-- and returns the ALREADY-STORED row when the signature repeats, and `CandidateFactory`
-- resolves candidates with `findOrCreate(name, model)`.  So a re-run on top of the existing
-- rows re-derives exactly the model that is already there — a rule fix would appear to have
-- had no effect at all.  The old matches must be gone before Phase 1 runs again.
--
-- WHY THE DomainModel IS KEPT.  Re-analysis writes into the corpus' existing model
-- (`domox.corpus.domain_model_id`), so the model row survives.  That is what lets a re-run
-- preserve candidate ids when it is run WITHOUT this wipe (the incremental route).
--
-- NOT WIPED, DELIBERATELY: `domox.domainmodel`, `domox.corpus`, `domox.document`,
-- `domox.sentence`, `domox.typeddependency`, `domox.author`, `domox.author_document`.
--
-- -------------------------------------------------------------------------------------
-- TAKE A BACKUP FIRST — this is not reversible from the database:
--
--     bash scripts/db-backup.sh            # writes backups/latest/analysis-reviews.tsv etc.
--
-- Then wipe, then re-derive:
--
--     docker exec -i domox-db psql -U postgres -d postgres -v ON_ERROR_STOP=1 \
--         -v confirm=yes < scripts/wipe-derived-model.sql
--     python3 scripts/ro.py invoke domox.CorpusIngestion reanalyzeAll
--
-- The `-v confirm=yes` is mandatory: without it this script refuses to run.
-- =====================================================================================

\set ON_ERROR_STOP on

\if :{?confirm}
\else
\echo 'REFUSING: this deletes every candidate, review decision and sub-domain assignment.'
\echo 'Re-run with  -v confirm=yes  (and take a backup first: bash scripts/db-backup.sh).'
\quit
\endif

BEGIN;

-- 1. the decisions (no FK to the candidates, so they must be deleted explicitly —
--    deleting a candidate leaves its review rows behind as orphans)
DELETE FROM domox.review;

-- 2. the candidate ↔ rule-match join tables (plain tables, no FK: also explicit)
DELETE FROM domox.classcdd_rulematch;
DELETE FROM domox.attributecdd_rulematch;
DELETE FROM domox.responsibilitycdd_rulematch;
DELETE FROM domox.collaboratorcdd_rulematch;
DELETE FROM domox.responsibilityparameter_rulematch;
DELETE FROM domox.candidate_rulematch;

-- 3. the candidates, children before parents (FK order matters)
DELETE FROM domox.responsibilityparameter;   -- -> responsibilitycdd
DELETE FROM domox.responsibilitycdd;         -- -> classcdd
DELETE FROM domox.attributecdd;              -- -> classcdd
DELETE FROM domox.collaboratorcdd;           -- -> classcdd (source, target, owner)
DELETE FROM domox.classcdd;                  -- -> subdomain

-- 4. the sub-domain partition (its names are a modelling decision, re-made by the
--    sub-domain pass; the backup keeps them in analysis-subdomains.tsv)
DELETE FROM domox.subdomain;

-- 5. the Phase-1 output — see "WHY THE RULE MATCHES MUST GO TOO" above
DELETE FROM domox.rulematch;

COMMIT;

-- -------------------------------------------------------------------------------------
-- verification — every row here must read 0 except the preserved source data
-- -------------------------------------------------------------------------------------
SELECT 'review'                 AS table, count(*) AS rows FROM domox.review
UNION ALL SELECT 'classcdd',                count(*) FROM domox.classcdd
UNION ALL SELECT 'attributecdd',            count(*) FROM domox.attributecdd
UNION ALL SELECT 'responsibilitycdd',       count(*) FROM domox.responsibilitycdd
UNION ALL SELECT 'collaboratorcdd',         count(*) FROM domox.collaboratorcdd
UNION ALL SELECT 'responsibilityparameter', count(*) FROM domox.responsibilityparameter
UNION ALL SELECT 'subdomain',               count(*) FROM domox.subdomain
UNION ALL SELECT 'rulematch',               count(*) FROM domox.rulematch
UNION ALL SELECT '--- preserved ---',       NULL
UNION ALL SELECT 'sentence',                count(*) FROM domox.sentence
UNION ALL SELECT 'typeddependency',         count(*) FROM domox.typeddependency
UNION ALL SELECT 'document',                count(*) FROM domox.document
UNION ALL SELECT 'corpus',                  count(*) FROM domox.corpus
UNION ALL SELECT 'domainmodel',             count(*) FROM domox.domainmodel
ORDER BY 1;
