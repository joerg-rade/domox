package domox.dom.crc.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The <b>pattern vocabulary</b>: the pure, static answer to "which analysis-pattern abstraction does
 * this candidate class name belong to, and is it a domain concept at all?" — the rules behind
 * {@code ModelSynthesis}, lifted out of it so they can be read, tested and argued with on their own.
 *
 * <p><b>Why the rules are data here and not logic in the pass.</b>  Every decision in this class is a
 * <em>judgement about the vocabulary</em> — "is {@code Charge} money?", "is {@code Unwell} a state or a
 * noun?" — and a judgement buried in a loop cannot be reviewed.  Kept here, each one is a line in a
 * set literal, and {@code PatternVocabularyTest} pins the load-bearing ones.</p>
 *
 * <p><b>Matching is on the <em>last word</em> of the class name, not the whole name.</b>  The corpus
 * expresses a role by compounding it with its context — {@code FashionCustomer},
 * {@code PrimaryCustomer}, {@code CustomerVeterinarian} — and the discriminator is the head noun at
 * the end.  Matching the whole name would recognise only the 20-odd bare role classes and miss the
 * 60 compounds that are the actual problem.  Names are split on CamelCase boundaries and on
 * non-alphanumerics, so {@code Pre-conditionCatalog} splits into {@code [Pre, condition, Catalog]}.</p>
 *
 * <p><b>Precedence is the {@link PatternAbstraction} declaration order</b>, and
 * {@link #abstractionOf(String)} returns the <em>first</em> group whose test accepts the name.  A
 * handful of words are genuinely claimed twice ({@code Length}, {@code Condition}); §5 of
 * {@code PATTERN_NORMALISATION_PLAN.md} records which way each was decided.</p>
 *
 * <p>Pure and static: no state, no injected services, so it can be reasoned about (and tested) on
 * plain strings — the same shape as {@link ModelContent}.</p>
 */
public final class PatternVocabulary {

    private PatternVocabulary() {
    }

    // ------------------------------------------------------------------
    // P7 — names that are not domain concepts
    // ------------------------------------------------------------------

    /**
     * The classes the review's Finding 8 identified as <em>not concepts</em>: verbs and stop-words the
     * extractor turned into classes, system artefacts that are not part of the domain, and mutable
     * state modelled as a class.
     *
     * <p>Matched by <b>exact name</b> (case-insensitively), deliberately: these are 36 specific rows
     * observed in the live model, not a pattern.  A rule such as "a name that is also a verb" would
     * reject {@code Share} and {@code Print} correctly and {@code Order} catastrophically.</p>
     */
    private static final Set<String> NON_CONCEPTS = Set.of(
            // verbs and stop-words rendered as classes
            "disclose", "enroll", "exceed", "meet", "update", "up", "off", "pos", "second",
            "rest", "set", "share", "use", "print", "return", "page", "other", "part", "out",
            // system artefacts
            "systemaction", "systemupdate", "systembook", "systemissue", "systemroute",
            "customersystem", "shopsystem", "petsystem",
            "idcase", "uccase", "valuecase", "acase", "casecase", "workshopscase",
            // mutable state as a class
            "status", "inventoryupdate", "groomerupdate", "progress", "completionrecord");

    // ------------------------------------------------------------------
    // P2 — Party (Person | Organization) and Party Role
    // ------------------------------------------------------------------

    /** The head nouns that name a <b>party</b> itself — Fowler's {@code Person | Organization}. */
    private static final Set<String> PARTY_NOUNS = Set.of(
            "person", "organization", "organisation", "company", "business", "charity",
            "clinic", "hospital", "shop", "store", "agency", "practice", "centre", "center");

    /** The head nouns that name a <b>role a party plays</b> — Fowler's {@code Party Role}. */
    private static final Set<String> ROLE_NOUNS = Set.of(
            "customer", "owner", "staff", "vet", "veterinarian", "adopter", "partner", "trainer",
            "groomer", "client", "member", "attendee", "participant", "recipient", "supplier",
            "vendor", "seller", "buyer", "provider", "instructor", "therapist", "consultant",
            "coordinator", "facilitator", "visitor", "guest", "contact", "applicant", "employee", "volunteer",
            "sponsor", "donor", "guardian", "breeder", "handler", "administrator", "manager",
            "operator", "agent", "advisor", "adviser", "sitter", "walker", "fosterer", "rescuer",
            "courier", "technician", "specialist", "practitioner", "physician", "surgeon", "nurse",
            "assistant", "supervisor", "director", "officer", "representative", "delegate",
            "subscriber", "registrant", "enrollee", "nominee", "payee", "payer", "debtor",
            "creditor", "beneficiary", "trustee", "custodian", "caregiver");

    // ------------------------------------------------------------------
    // P3 — Money / Quantity
    // ------------------------------------------------------------------

    /** The head nouns that name an amount of <b>money</b>. */
    private static final Set<String> MONEY_NOUNS = Set.of(
            "fee", "cost", "charge", "surcharge", "premium", "price", "amount", "total", "fund",
            "refund", "credit", "tax", "deduction", "balance", "discount", "money", "currency");

    /** The head nouns that name a <b>quantity</b> (amount + unit); {@code Money} is tested first. */
    private static final Set<String> QUANTITY_NOUNS = Set.of(
            "quantity", "size", "age", "ratio", "count", "number", "weight", "height",
            "percentage", "rate", "score", "level", "capacity", "volume", "measurement", "unit");

    // ------------------------------------------------------------------
    // P4 — Observation / Time Period
    // ------------------------------------------------------------------

    /** The head nouns that name an <b>observation</b> of a phenomenon over time. */
    private static final Set<String> OBSERVATION_NOUNS = Set.of(
            "health", "sign", "symptom", "illness", "history", "vaccination", "monitoring",
            "temperament", "stress", "diagnosis", "observation", "reading", "assessment",
            "evaluation", "condition", "record");

    /** The head nouns that name a <b>time period</b> or point — {@code length} included, as a duration. */
    private static final Set<String> TIME_NOUNS = Set.of(
            "period", "time", "date", "day", "timeslot", "term", "duration", "interval",
            "deadline", "schedule", "slot", "window", "validity", "trial", "length");

    // ------------------------------------------------------------------
    // P5 — the knowledge level
    // ------------------------------------------------------------------

    /** The head nouns that name a <b>rule</b> about the domain rather than an instance of it. */
    private static final Set<String> RULE_NOUNS = Set.of(
            "rule", "requirement", "policy", "standard", "constraint", "regulation", "protocol");

    /** The prefix words that make a compound a rule whatever its head noun — {@code RuleBoarding}. */
    private static final List<String> RULE_PREFIXES = List.of("Rule", "Requirement");

    /**
     * The two-part prefixes that make a compound a rule's guard or effect — {@code Pre-conditionX}.
     * <b>Lower-case</b>, because they are compared against {@link #words(String)}, which lower-cases;
     * {@link #RULE_PREFIXES} is not, because it is compared against the raw name by
     * {@link #hasPrefixWord(String, String)}.
     */
    private static final List<String> CONDITION_PREFIXES = List.of("pre", "post");

    // ------------------------------------------------------------------
    // declared alongside the abstractions
    // ------------------------------------------------------------------

    /**
     * A class the pass declares for the pattern's sake, whether or not the corpus named one.
     *
     * @param name      the candidate name to create
     * @param archetype the Coad archetype to classify it as
     */
    public record DeclaredClass(String name, ClassType archetype) {
    }

    /**
     * The classes the pattern needs to exist even when the corpus never named one.
     *
     * <p>{@code Person} and {@code Organization} are Fowler's two kinds of {@code Party}, and the
     * review's Finding 1 records that the model had <b>no {@code Organization} at all</b> — creating it
     * is part of fixing the party gap, not an extra.  {@code PostingRule} is the knowledge level's rule
     * object; it is re-parented onto {@code Rule} by the ordinary member test, because its head noun
     * <em>is</em> {@code Rule}.</p>
     */
    private static final List<DeclaredClass> DECLARED_CLASSES = List.of(
            new DeclaredClass("Person", ClassType.PARTY_PLACE_THING),
            new DeclaredClass("Organization", ClassType.PARTY_PLACE_THING),
            new DeclaredClass("PostingRule", ClassType.DESCRIPTION));

    // ------------------------------------------------------------------
    // the queries
    // ------------------------------------------------------------------

    /** The classes the pass declares alongside the abstractions — see {@link #DECLARED_CLASSES}. */
    public static List<DeclaredClass> declaredClasses() {
        return DECLARED_CLASSES;
    }

    /** Whether {@code candidateName} is one of the review's non-concepts (P7) — an exact-name test. */
    public static boolean isNonConcept(final String candidateName) {
        return candidateName != null && NON_CONCEPTS.contains(candidateName.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * The abstraction {@code candidateName} belongs to, or {@code null} when it belongs to none.
     *
     * <p>The first group (in {@link PatternAbstraction} declaration order) whose test accepts the name
     * wins — see the class javadoc on precedence.</p>
     */
    public static PatternAbstraction abstractionOf(final String candidateName) {
        if (candidateName == null || candidateName.isBlank()) {
            return null;
        }
        final String lastWord = lastWord(candidateName);
        if (lastWord.isEmpty()) {
            return null;
        }
        if (isRule(candidateName, lastWord)) {
            return PatternAbstraction.RULE;
        }
        if (TIME_NOUNS.contains(lastWord)) {
            return PatternAbstraction.TIME_PERIOD;
        }
        if (MONEY_NOUNS.contains(lastWord)) {
            return PatternAbstraction.MONEY;
        }
        if (QUANTITY_NOUNS.contains(lastWord)) {
            return PatternAbstraction.QUANTITY;
        }
        if (OBSERVATION_NOUNS.contains(lastWord)) {
            return PatternAbstraction.OBSERVATION;
        }
        if (PARTY_NOUNS.contains(lastWord)) {
            return PatternAbstraction.PARTY;
        }
        if (ROLE_NOUNS.contains(lastWord)) {
            return PatternAbstraction.PARTY_ROLE;
        }
        return null;
    }

    /** Whether {@code candidateName} is a member of <em>any</em> abstraction — the flatten test. */
    public static boolean isPatternMember(final String candidateName) {
        return abstractionOf(candidateName) != null;
    }

    /**
     * Whether <b>both</b> ends of a generalization are pattern members — the condition under which
     * {@code ModelSynthesis} rejects it.  A member-to-member inheritance ({@code FashionCustomer --|>
     * Customer}, {@code Age --|> Health}) states a hierarchy the normalised model does not have: each
     * member is re-parented onto its abstraction instead, so the edge must go.
     */
    public static boolean areBothPatternMembers(final String first, final String second) {
        return isPatternMember(first) && isPatternMember(second);
    }

    // ------------------------------------------------------------------
    // name splitting
    // ------------------------------------------------------------------

    /**
     * The words of a CamelCase candidate name, lower-cased — {@code FashionCustomer} →
     * {@code [fashion, customer]}, {@code Pre-conditionCatalog} → {@code [pre, condition, catalog]}.
     *
     * <p>Two regex passes are needed, and the order matters: the first splits a lower-case-or-digit
     * followed by an upper-case ({@code FashionCustomer} → {@code Fashion Customer}), the second
     * splits an acronym followed by a word ({@code IDCustomer} → {@code ID Customer} — without it the
     * first pass alone leaves {@code IDCustomer} whole and {@code Customer} is never seen).</p>
     */
    public static List<String> words(final String candidateName) {
        if (candidateName == null || candidateName.isBlank()) {
            return List.of();
        }
        final String spaced = candidateName
                .replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2")
                .replaceAll("[^A-Za-z0-9]+", " ");
        final List<String> words = new ArrayList<>();
        for (final String word : spaced.trim().split("\\s+")) {
            if (!word.isEmpty()) {
                words.add(word.toLowerCase(Locale.ROOT));
            }
        }
        return words;
    }

    /** The lower-cased last word of a candidate name, or {@code ""} when it has none. */
    public static String lastWord(final String candidateName) {
        final List<String> words = words(candidateName);
        return words.isEmpty() ? "" : words.get(words.size() - 1);
    }

    /** Whether {@code candidateName} starts with {@code prefix} as a whole CamelCase word. */
    static boolean hasPrefixWord(final String candidateName, final String prefix) {
        return candidateName.length() > prefix.length()
                && candidateName.startsWith(prefix)
                && Character.isUpperCase(candidateName.charAt(prefix.length()));
    }

    /**
     * Whether the name is a rule: a {@code Rule*}/{@code Requirement*} compound, a
     * {@code Pre-condition*}/{@code Post-condition*} guard or effect, or a head noun that names a rule.
     */
    private static boolean isRule(final String candidateName, final String lastWord) {
        for (final String prefix : RULE_PREFIXES) {
            if (hasPrefixWord(candidateName, prefix)) {
                return true;
            }
        }
        final List<String> words = words(candidateName);
        if (words.size() >= 2
                && CONDITION_PREFIXES.contains(words.get(0))
                && "condition".equals(words.get(1))) {
            return true;
        }
        return RULE_NOUNS.contains(lastWord);
    }
}
