package domox.dom.crc.model;

/**
 * The Fowler <em>analysis-pattern</em> abstractions the synthesis pass declares and re-parents the
 * extracted classes onto — the vocabulary of {@code ANALYSIS_PATTERNS_REVIEW.md} P2–P5.
 *
 * <p><b>Why an enum rather than a list of names.</b>  Each abstraction carries three facts that must
 * stay together: the candidate name of the class it declares, the Coad archetype that class is
 * classified as (so the legend and the D3 fill are right), and its place in the fixed precedence
 * order {@link PatternVocabulary} resolves a class name against.  A name plus an archetype plus an
 * ordinal is exactly an enum constant.</p>
 *
 * <p><b>The order is the precedence, and it is load-bearing.</b>  A few words are claimed by two
 * patterns — {@code Length} reads as both a {@code Quantity} and a {@code TimePeriod},
 * {@code Condition} as both an {@code Observation} and a rule guard.  {@link PatternVocabulary}
 * resolves a name against {@link #values()} <em>in declaration order</em> and takes the first match,
 * so moving a constant changes the model.  {@code Rule} is therefore first (its {@code Pre-condition*}
 * / {@code Post-condition*} prefixes are the most specific evidence available).</p>
 *
 * <p><b>A root can never be flattened away or re-parented onto itself</b>, and the two mechanisms
 * that guarantee it are worth stating because they are what makes the pass idempotent.  {@code Party}
 * and {@code PartyRole} match no noun in {@link PatternVocabulary}, so they are simply not members of
 * anything.  {@code Money}, {@code Quantity}, {@code Observation}, {@code TimePeriod} and
 * {@code BusinessRule} <em>are</em> members of their own pattern (their head noun is a vocabulary
 * word), so {@code ModelSynthesis#reparentMembers} skips a member whose abstraction root is itself,
 * and {@code ModelSynthesis#isSupersededGeneralization} keeps the {@code member --|> its own root}
 * edge that the re-parent step creates.  Without that carve-out the flatten step would reject the
 * pass's own edges on every subsequent run.</p>
 */
public enum PatternAbstraction {

    /**
     * P5 — the knowledge level: rules about the domain, keyed by type rather than one class per context.
     *
     * <p><b>Why the root is {@code BusinessRule} and not {@code Rule}.</b>  The bare noun {@code rule}
     * is in {@code domox.nlp.use-case-blocked-nouns} (it is a use-case template header word), so
     * {@code ClassCandidates#findOrCreate("Rule", …)} refuses to create it and the abstraction would
     * have no root at all.  The compound keeps the same head noun — {@code BusinessRule}'s last word
     * <em>is</em> {@code rule} — so it is a member of this pattern and is never re-parented onto
     * itself, exactly as {@code Rule} would have been.</p>
     */
    RULE("BusinessRule", ClassType.DESCRIPTION),

    /** P4 — durations and time points, so temporal classes carry a period instead of a bespoke subclass. */
    TIME_PERIOD("TimePeriod", ClassType.DESCRIPTION),

    /** P3 — money as a value object, so {@code Fee}/{@code Cost}/{@code Charge} stop being classes. */
    MONEY("Money", ClassType.DESCRIPTION),

    /** P3 — amount + unit, so {@code Size}/{@code Age}/{@code Ratio} stop being classes. */
    QUANTITY("Quantity", ClassType.DESCRIPTION),

    /** P4 — a timestamped reading of a phenomenon, so {@code Health}/{@code Sign} become observations. */
    OBSERVATION("Observation", ClassType.MOMENT_INTERVAL),

    /** P2 — Fowler's {@code Party} ({@code Person | Organization}): the root every party is re-parented onto. */
    PARTY("Party", ClassType.PARTY_PLACE_THING),

    /** P2 — Fowler's {@code Party Role}: the context a party participates in, as a class rather than a name prefix. */
    PARTY_ROLE("PartyRole", ClassType.ROLE);

    /**
     * The candidate name of the abstraction class — what every member of this pattern is re-parented
     * onto ({@code FashionCustomer --|> PartyRole}).
     */
    public final String root;

    /**
     * The Coad archetype the abstraction class itself is classified as.  Only the <em>root</em> is
     * classified: a member keeps the archetype the classifier gave it, because
     * {@code FashionCustomer} is still the class the corpus described.
     */
    public final ClassType archetype;

    PatternAbstraction(final String root, final ClassType archetype) {
        this.root = root;
        this.archetype = archetype;
    }
}
