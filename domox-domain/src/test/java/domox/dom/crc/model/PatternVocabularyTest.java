package domox.dom.crc.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The pattern vocabulary: which abstraction a candidate class name belongs to, and which names are
 * not domain concepts at all.
 *
 * <p>Every case here is drawn from the live model's own class list — the names come from
 * {@code ANALYSIS_PATTERNS_REVIEW.md} §4, not from invention — so the test reads as the table the
 * review published, executed.  The load-bearing cases are the <b>precedence</b> ones
 * ({@link #aWordClaimedTwiceResolvesToTheDocumentedAbstraction()}): those are the decisions a reader
 * cannot infer from the sets, and moving a constant in {@link PatternAbstraction} is what would break
 * them.</p>
 */
class PatternVocabularyTest {

    // ------------------------------------------------------------------
    // name splitting
    // ------------------------------------------------------------------

    @Test
    void words_splitsOnCamelCaseAndOnNonAlphanumerics() {
        assertThat(PatternVocabulary.words("FashionCustomer")).containsExactly("fashion", "customer");
        assertThat(PatternVocabulary.words("Pre-conditionCatalog"))
                .containsExactly("pre", "condition", "catalog");
    }

    @Test
    void words_splitsAnAcronymFromTheWordAfterIt() {
        // given — "IDCustomer" has no lower-case-to-upper-case boundary at all, so the first regex
        //         pass alone leaves it whole and "Customer" is never seen; the acronym pass is what
        //         makes the 20+ "XxxCustomer" compounds match.
        assertThat(PatternVocabulary.words("IDCustomer")).containsExactly("id", "customer");
        assertThat(PatternVocabulary.words("UCCustomer")).containsExactly("uc", "customer");
    }

    @Test
    void words_isEmptyForNullOrBlank() {
        assertThat(PatternVocabulary.words(null)).isEmpty();
        assertThat(PatternVocabulary.words("   ")).isEmpty();
        assertThat(PatternVocabulary.lastWord(null)).isEmpty();
    }

    @Test
    void hasPrefixWord_requiresAWholeCamelCaseWord() {
        assertThat(PatternVocabulary.hasPrefixWord("RuleAdopter", "Rule")).isTrue();
        assertThat(PatternVocabulary.hasPrefixWord("Ruler", "Rule")).isFalse();
        assertThat(PatternVocabulary.hasPrefixWord("Rule", "Rule")).isFalse();
    }

    // ------------------------------------------------------------------
    // the abstraction of a name
    // ------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            // P2 — the party roles, bare and compounded
            "ActorCustomer,          PARTY_ROLE",
            "FashionCustomer,        PARTY_ROLE",
            "PrimaryCustomer,        PARTY_ROLE",
            "CustomerVeterinarian,   PARTY_ROLE",
            "PotentialOwner,         PARTY_ROLE",
            "PetOwner,               PARTY_ROLE",
            "StaffAdvisor,           PARTY_ROLE",
            "Facilitator,            PARTY_ROLE",
            // P2 — the parties themselves
            "Person,                 PARTY",
            "Organization,           PARTY",
            // P3 — money
            "Fee,                    MONEY",
            "DailyFee,               MONEY",
            "ProratedFee,            MONEY",
            "VeterinaryCost,         MONEY",
            "TotalCost,              MONEY",
            "PartialRefund,          MONEY",
            "Surcharge,              MONEY",
            "Deduction,              MONEY",
            "Tax,                    MONEY",
            // P3 — quantity
            "Age,                    QUANTITY",
            "Size,                   QUANTITY",
            "Ratio,                  QUANTITY",
            // P4 — observations
            "Health,                 OBSERVATION",
            "Sign,                   OBSERVATION",
            "Symptom,                OBSERVATION",
            "MedicalHistory,         OBSERVATION",
            "VaccinationHealth,      OBSERVATION",
            "HealthMonitoring,       OBSERVATION",
            "ProfessionalDiagnosis,  OBSERVATION",
            // P4 — time
            "Time,                   TIME_PERIOD",
            "Date,                   TIME_PERIOD",
            "Day,                    TIME_PERIOD",
            "Timeslot,               TIME_PERIOD",
            "LeadTime,               TIME_PERIOD",
            "ValidityPeriod,         TIME_PERIOD",
            "TrialPeriod,            TIME_PERIOD",
            "SessionLength,          TIME_PERIOD",
            "LongTerm,               TIME_PERIOD",
            // P5 — the knowledge level
            "RuleAdopter,            RULE",
            "RuleRule,               RULE",
            "RequirementBoarding,    RULE",
            "AdmissionRule,          RULE",
            "EventPolicy,            RULE",
            "ApplicableStandard,     RULE",
            "Pre-conditionCatalog,   RULE",
            "Post-conditionCustomer, RULE",
            "PostingRule,            RULE"
    })
    void abstractionOf_mapsTheReviewsOwnClassNames(final String className, final PatternAbstraction expected) {
        assertThat(PatternVocabulary.abstractionOf(className)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pet", "Service", "Order", "Payment", "Booking", "Contract", "Type",
            // the abstraction roots "Party" and "PartyRole" are deliberately NOT members — that is
            // what keeps the flatten step from rejecting the edges the re-parent step creates
            "Party", "PartyRole"
    })
    void abstractionOf_leavesANonMemberAlone(final String className) {
        assertThat(PatternVocabulary.abstractionOf(className)).isNull();
        assertThat(PatternVocabulary.isPatternMember(className)).isFalse();
    }

    @Test
    void aWordClaimedTwiceResolvesToTheDocumentedAbstraction() {
        // "Length" is a duration (TimePeriod) before it is an amount (Quantity)
        assertThat(PatternVocabulary.abstractionOf("Length")).isEqualTo(PatternAbstraction.TIME_PERIOD);
        // "Condition" is an observation, unless the name is a rule's guard or effect
        assertThat(PatternVocabulary.abstractionOf("Condition")).isEqualTo(PatternAbstraction.OBSERVATION);
        assertThat(PatternVocabulary.abstractionOf("Pre-conditionCatalog")).isEqualTo(PatternAbstraction.RULE);
        // "PolicyTerm" is a time period, not a policy
        assertThat(PatternVocabulary.abstractionOf("PolicyTerm")).isEqualTo(PatternAbstraction.TIME_PERIOD);
        assertThat(PatternVocabulary.abstractionOf("Policy")).isEqualTo(PatternAbstraction.RULE);
    }

    @Test
    void theAbstractionRootsAreRecognisedWhereThePatternNeedsThem() {
        // a root IS a member of its own pattern when its head noun is a vocabulary word — the pass
        // relies on that to know never to re-parent it onto itself
        assertThat(PatternVocabulary.abstractionOf("Quantity")).isEqualTo(PatternAbstraction.QUANTITY);
        assertThat(PatternVocabulary.abstractionOf("Money")).isEqualTo(PatternAbstraction.MONEY);
        assertThat(PatternVocabulary.abstractionOf("Rule")).isEqualTo(PatternAbstraction.RULE);
        assertThat(PatternVocabulary.abstractionOf("TimePeriod")).isEqualTo(PatternAbstraction.TIME_PERIOD);
        assertThat(PatternVocabulary.abstractionOf("Observation")).isEqualTo(PatternAbstraction.OBSERVATION);
    }

    @Test
    void areBothPatternMembers_requiresBothEnds() {
        assertThat(PatternVocabulary.areBothPatternMembers("FashionCustomer", "Customer")).isTrue();
        assertThat(PatternVocabulary.areBothPatternMembers("Age", "Health")).isTrue();
        assertThat(PatternVocabulary.areBothPatternMembers("Pet", "Customer")).isFalse();
        assertThat(PatternVocabulary.areBothPatternMembers(null, null)).isFalse();
    }

    // ------------------------------------------------------------------
    // P7 — the non-concepts
    // ------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
            "Enroll", "Meet", "Up", "Off", "Pos", "Second", "Rest", "Set", "Share", "Print",
            "SystemAction", "IDCase", "UCCase", "WorkshopSCase",
            "Status", "Progress", "CompletionRecord", "Update", "GroomerUpdate"})
    void isNonConcept_recognisesTheVerbsArtefactsAndMutableState(final String className) {
        assertThat(PatternVocabulary.isNonConcept(className)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Order", "Customer", "Pet", "Payment", "Shareholder", "Updates"})
    void isNonConcept_isAnExactNameTest(final String className) {
        // "Shareholder" contains "Share" and "Updates" contains "Update": a substring rule would
        // reject both.  These 36 rows were observed in the live model, so the test is the row list.
        assertThat(PatternVocabulary.isNonConcept(className)).isFalse();
    }

    @Test
    void isNonConcept_isCaseInsensitiveAndNullSafe() {
        assertThat(PatternVocabulary.isNonConcept("enroll")).isTrue();
        assertThat(PatternVocabulary.isNonConcept("  Status  ")).isTrue();
        assertThat(PatternVocabulary.isNonConcept(null)).isFalse();
    }

    @Test
    void statusIsNotAnAbstractionMemberBecauseItIsRejectedFirst() {
        // P7 runs before the abstractions, so "Status" must not also be an Observation — otherwise
        // the pass would reject it and re-parent it in the same run.
        assertThat(PatternVocabulary.abstractionOf("Status")).isNull();
        assertThat(PatternVocabulary.isNonConcept("Status")).isTrue();
    }

    // ------------------------------------------------------------------
    // the declared support classes and the enum
    // ------------------------------------------------------------------

    @Test
    void declaredClasses_declaresThePartysTwoKindsAndThePostingRule() {
        assertThat(PatternVocabulary.declaredClasses())
                .extracting(PatternVocabulary.DeclaredClass::name)
                .containsExactly("Person", "Organization", "PostingRule");
        assertThat(PatternVocabulary.declaredClasses())
                .extracting(PatternVocabulary.DeclaredClass::archetype)
                .containsExactly(ClassType.PARTY_PLACE_THING, ClassType.PARTY_PLACE_THING,
                        ClassType.DESCRIPTION);
    }

    @Test
    void everyAbstractionDeclaresADistinctRootAndAPlausibleArchetype() {
        assertThat(PatternAbstraction.values())
                .extracting(abstraction -> abstraction.root)
                .doesNotHaveDuplicates();
        assertThat(PatternAbstraction.PARTY_ROLE.archetype).isEqualTo(ClassType.ROLE);
        assertThat(PatternAbstraction.OBSERVATION.archetype).isEqualTo(ClassType.MOMENT_INTERVAL);
        assertThat(PatternAbstraction.RULE.archetype).isEqualTo(ClassType.DESCRIPTION);
    }

    @Test
    void theRuleAbstractionIsNamedBusinessRuleBecauseTheBareNounIsBlocked() {
        // "rule" is in domox.nlp.use-case-blocked-nouns (a use-case template header word), so
        // ClassCandidates#findOrCreate refuses "Rule" and the abstraction would have no root.
        // The compound keeps the same head noun, so it is still a member of its own pattern.
        assertThat(PatternAbstraction.RULE.root).isEqualTo("BusinessRule");
        assertThat(PatternVocabulary.abstractionOf(PatternAbstraction.RULE.root))
                .isEqualTo(PatternAbstraction.RULE);
    }
}
