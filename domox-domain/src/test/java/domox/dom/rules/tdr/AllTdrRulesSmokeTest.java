package domox.dom.rules.tdr;

import domox.dom.nlp.PartOfSpeechType;
import domox.dom.nlp.Sentence;
import domox.dom.nlp.TdType;
import domox.dom.nlp.TypedDependency;
import domox.dom.nlp.vocab.ActionVocabulary;
import domox.dom.nlp.vocab.BasicAttributeVocabulary;
import domox.dom.nlp.vocab.GeneralizationVocabulary;
import domox.dom.nlp.vocab.SynonymVocabulary;
import domox.dom.rules.NlpProperties;
import domox.dom.rules.RuleMatches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Instantiates <b>every</b> {@code TDR*} rule and drives {@code when()}/{@code then()} over a matrix
 * of dependency fixtures, so the guard clauses and the many type/POS branches of the rule set are
 * executed even where {@link TypedDependencyRulesTest} fires only the handful of rules its fixture
 * sentences happen to match.  It is a <em>smoke</em> test: it asserts that no rule throws over the
 * fixture matrix, not what each rule decides.
 *
 * <p>Same package as the rules on purpose — the {@code @Given} fields {@code currentTd},
 * {@code previousTd}, {@code nextTd} and the injected {@code ruleMatches} are {@code protected}, so a
 * same-package test can set them directly (the pattern {@code TDR2Test} already uses).</p>
 */
class AllTdrRulesSmokeTest {

    private static final String RULE_PACKAGE = "domox.dom.rules.tdr";

    private NlpProperties properties;
    private RuleMatches ruleMatches;

    @BeforeEach
    void setUp() {
        seedVocabularies();
        properties = nlpProperties();
        ruleMatches = Mockito.mock(RuleMatches.class);
    }

    // ------------------------------------------------------------------ the matrix

    @Test
    void everyRuleSurvivesTheFixtureMatrix() throws Exception {
        final List<Class<? extends TypedDependencyRule>> classes = discoverRuleClasses();
        assertThat(classes).as("TDR rule classes discovered on the classpath").isNotEmpty();

        for (final Class<? extends TypedDependencyRule> type : classes) {
            final TypedDependencyRule rule = instantiate(type);
            injectRuleMatches(rule);

            // The null guard nearly every rule opens with.
            rule.currentTd = null;
            rule.when();

            for (final Sentence fixture : richFixtures()) {
                rule.analyzeAndMatch(fixture);
            }
            for (final TdType tdType : TdType.values()) {
                rule.analyzeAndMatch(typeFixture(tdType));
            }

            assertThat(rule.getRuleName()).isEqualTo(type.getSimpleName());
        }
    }

    // ------------------------------------------------------------------ base-class helpers

    /** A concrete rule used to reach the base-class helpers directly. */
    static class ProbeRule extends TypedDependencyRule {
        @Override public boolean when() { return true; }
        @Override public void then() { result = "probe"; }
    }

    @Test
    void capitalisesOnlyRealWords() {
        assertThat(ProbeRule.capitalizeFirstLetter(null)).isNull();
        assertThat(ProbeRule.capitalizeFirstLetter("")).isEmpty();
        assertThat(ProbeRule.capitalizeFirstLetter("customer")).isEqualTo("Customer");
    }

    @Test
    void mapsAttributeNamesToJavaTypes() {
        assertThat(typeOf("count")).isEqualTo("int");
        assertThat(typeOf("number")).isEqualTo("int");
        assertThat(typeOf("age")).isEqualTo("int");
        assertThat(typeOf("price")).isEqualTo("double");
        assertThat(typeOf("amount")).isEqualTo("double");
        assertThat(typeOf("active")).isEqualTo("boolean");
        assertThat(typeOf("valid")).isEqualTo("boolean");
        assertThat(typeOf("enabled")).isEqualTo("boolean");
        assertThat(typeOf("date")).isEqualTo("LocalDateTime");
        assertThat(typeOf("time")).isEqualTo("LocalDateTime");
        assertThat(typeOf("surname")).isEqualTo("String");
    }

    @Test
    void derivesClassNameAndResult() {
        final ProbeRule rule = new ProbeRule();
        final TypedDependency td = new TypedDependency();
        td.setGovernorLemma("customer");
        rule.currentTd = td;
        assertThat(rule.determineClassName()).isEqualTo("Customer");

        rule.then();
        assertThat(rule.getResult()).isEqualTo("probe");
    }

    @Test
    void resolvesPossessorsAndModifiers() {
        final ProbeRule rule = new ProbeRule();
        assertThat(rule.possessorClassIfPossessed(null, null)).isNull();
        assertThat(rule.possessorClassIfPossessed("pets", null)).isNull();
        assertThat(rule.modifierGlossesForGovernor(null, null)).isEmpty();
        assertThat(rule.resolvePronominalPossessor(null)).isNull();

        // "their pets", resolved through the nsubj entity; and an amod on "pets".
        final Sentence pronominal = fixture(new String[][] {
                {"0", "owner", "NNS"}, {"1", "their", "PRP$"}, {"2", "pets", "NNS"}, {"3", "beloved", "VBG"}
        }, new Object[][] {
                {TdType.NSUBJ, 0, 2}, {TdType.NMOD_POSS, 2, 1}, {TdType.AMOD, 2, 3}
        });
        assertThat(rule.possessorClassIfPossessed("pets", pronominal)).isEqualTo("Pets");
        assertThat(rule.modifierGlossesForGovernor("pets", pronominal)).containsExactly("beloved");

        // A noun possessor: nmod:poss(book, owner).
        final Sentence nounPossessor = fixture(new String[][] {
                {"0", "book", "NN"}, {"1", "owner", "NN"}
        }, new Object[][] {
                {TdType.NMOD_POSS, 0, 1}
        });
        assertThat(rule.possessorClassIfPossessed("book", nounPossessor)).isEqualTo("Owner");
    }

    @Test
    void appliesToADependency() {
        final ProbeRule rule = new ProbeRule();
        assertThat(rule.appliesTo(new TypedDependency())).isTrue();
    }

    private static String typeOf(final String attribute) {
        final ProbeRule rule = new ProbeRule();
        final TypedDependency td = new TypedDependency();
        td.setDependentLemma(attribute);
        rule.currentTd = td;
        return rule.determineType();
    }

    // ------------------------------------------------------------------ fixtures

    private static List<Sentence> richFixtures() {
        return List.of(
                // "the customer creates a new order"
                fixture(new String[][] {
                        {"0", "the", "DT"}, {"1", "customer", "NN"}, {"2", "creates", "VBZ"},
                        {"3", "a", "DT"}, {"4", "new", "JJ"}, {"5", "order", "NN"}
                }, new Object[][] {
                        {TdType.DET, 5, 3}, {TdType.AMOD, 5, 4}, {TdType.NSUBJ, 2, 1}, {TdType.OBJ, 2, 5}
                }),
                // Arora "may be" generalization: conj:or alternative of a predicate nominal
                fixture(new String[][] {
                        {"0", "service", "NN"}, {"1", "service", "NN"}, {"2", "may", "MD"},
                        {"3", "premium", "JJ"}, {"4", "service", "NN"}
                }, new Object[][] {
                        {TdType.NSUBJ, 0, 1}, {TdType.AUX, 0, 2}, {TdType.CONJ_OR, 0, 4}, {TdType.AMOD, 4, 3}
                }),
                // possessive + passive + nmod:of
                fixture(new String[][] {
                        {"0", "owners", "NNS"}, {"1", "update", "VBP"}, {"2", "their", "PRP$"},
                        {"3", "primary", "JJ"}, {"4", "address", "NNS"}, {"5", "document", "NN"},
                        {"6", "generated", "VBN"}
                }, new Object[][] {
                        {TdType.NSUBJ, 1, 0}, {TdType.NMOD_POSS, 4, 2}, {TdType.AMOD, 4, 3},
                        {TdType.NSUBJPASS, 6, 5}, {TdType.NMOD_OF, 5, 4}
                })
        );
    }

    /** One sentence carrying five dependencies of {@code type}, over verb/noun/adjective/cardinal tokens. */
    private static Sentence typeFixture(final TdType type) {
        final Sentence sentence = new Sentence();
        final Map<Integer, String> lemma = new HashMap<>();
        final Map<Integer, PartOfSpeechType> pos = new HashMap<>();
        final String[][] tokens = {
                {"0", "system", "NN"}, {"1", "sends", "VBZ"},
                {"2", "message", "NN"}, {"3", "active", "JJ"}, {"4", "one", "CD"}
        };
        for (final String[] token : tokens) {
            final int index = Integer.parseInt(token[0]);
            lemma.put(index, token[1]);
            pos.put(index, PartOfSpeechType.valueOf(token[2]));
        }
        final int[][] pairs = {{1, 0}, {2, 1}, {1, 2}, {2, 3}, {2, 4}};
        for (final int[] pair : pairs) {
            addDependency(sentence, type, pair[0], pair[1], lemma, pos);
        }
        return sentence;
    }

    private static Sentence fixture(final String[][] tokens, final Object[][] deps) {
        final Sentence sentence = new Sentence();
        final Map<Integer, String> lemma = new HashMap<>();
        final Map<Integer, PartOfSpeechType> pos = new HashMap<>();
        for (final String[] token : tokens) {
            final int index = Integer.parseInt(token[0]);
            lemma.put(index, token[1]);
            pos.put(index, PartOfSpeechType.valueOf(token[2]));
        }
        for (final Object[] dep : deps) {
            addDependency(sentence, (TdType) dep[0],
                    ((Number) dep[1]).intValue(), ((Number) dep[2]).intValue(), lemma, pos);
        }
        return sentence;
    }

    private static void addDependency(final Sentence sentence, final TdType type,
            final int governor, final int dependent,
            final Map<Integer, String> lemma, final Map<Integer, PartOfSpeechType> pos) {
        final TypedDependency td = new TypedDependency();
        td.setType(type);
        td.setSentence(sentence);
        td.setGovernorIndex(governor);
        td.setDependentIndex(dependent);
        td.setGovernorPos(pos.get(governor));
        td.setDependentPos(pos.get(dependent));
        td.setGovernorLemma(lemma.get(governor));
        td.setDependentLemma(lemma.get(dependent));
        td.setGovernorGloss(lemma.get(governor));
        td.setDependentGloss(lemma.get(dependent));
        sentence.addTypedDependency(td);
    }

    // ------------------------------------------------------------------ setup + reflection

    private static void seedVocabularies() {
        BasicAttributeVocabulary.reset();
        ActionVocabulary.reset();
        GeneralizationVocabulary.resetAll();
        SynonymVocabulary.reset();
        BasicAttributeVocabulary.register(Set.of(
                "name", "number", "type", "address", "level", "date", "time"));
        GeneralizationVocabulary.registerBeVerbs(Set.of(
                "am", "is", "are", "was", "were", "be", "been", "being"));
        GeneralizationVocabulary.registerIndefiniteArticles(Set.of("a", "an"));
        GeneralizationVocabulary.registerKindTypeSortTerms(Set.of("kind", "type", "sort"));
        GeneralizationVocabulary.registerStopAdjectives(Set.of(
                "good", "bad", "new", "old", "big", "small", "high", "low",
                "valid", "invalid", "active", "inactive", "enabled", "disabled"));
        SynonymVocabulary.register(Set.of("known", "termed", "called", "referred", "named"));
        ActionVocabulary.registerActionVerbs(Set.of("create", "update", "delete", "add", "remove"));
        ActionVocabulary.registerServiceNouns(Set.of("service", "system"));
    }

    private static NlpProperties nlpProperties() {
        final NlpProperties props = new NlpProperties();
        props.setExceptionTerms(List.of("invalid", "error", "fail"));
        props.setUserInputVerbs(List.of("enter", "input", "select", "choose", "fill"));
        props.setSystemOutputVerbs(List.of("display", "show", "browse", "print", "generate"));
        props.setActionVerbs(List.of("create", "update", "delete", "add", "remove"));
        props.setInputPastVerbs(List.of("entered", "input", "selected"));
        props.setOutputPastVerbs(List.of("displayed", "shown", "printed"));
        props.setReceiveVerbs(List.of("receive", "accept", "obtain"));
        props.setControlFlowVerbs(List.of("if", "when", "while"));
        props.setControlFlowTerms(List.of("if", "else", "when"));
        props.setCustomerActors(List.of("customer", "user", "client"));
        props.setServiceNouns(List.of("service", "system"));
        props.setBlockedVerbs(List.of());
        props.setAuxiliaryVerbs(List.of("be", "is", "are", "have", "has"));
        props.setModalVerbs(List.of(
                "may", "might", "can", "could", "must", "shall", "should", "will", "would"));
        props.setGeneralizationStopAdjectives(List.of("new", "old", "valid"));
        props.setIndefiniteArticles(List.of("a", "an"));
        props.setKindTypeSortTerms(List.of("kind", "type", "sort"));
        props.setCopulaBeVerbs(List.of("be", "is", "are"));
        props.setUseCaseBlockedNouns(List.of("actor", "condition", "system", "step", "use case"));
        props.setUseCaseMetadataNouns(List.of("sentence", "second", "step", "day", "time"));
        props.setSynonymMarkers(List.of("known", "termed", "called", "referred", "named"));
        return props;
    }

    private static List<Class<? extends TypedDependencyRule>> discoverRuleClasses() throws Exception {
        // Anchor on a known rule class: its directory is the *main* classes directory, whereas the
        // package resource itself would resolve to target/test-classes (this test lives in the same
        // package) and find no TDR*.class there.
        final URL anchor = AllTdrRulesSmokeTest.class.getClassLoader()
                .getResource(RULE_PACKAGE.replace('.', '/') + "/TDR1.class");
        assertThat(anchor).as("the TDR rule package must be on the classpath").isNotNull();
        final Path directory = Path.of(anchor.toURI()).getParent();

        final List<Class<? extends TypedDependencyRule>> classes = new ArrayList<>();
        try (Stream<Path> files = Files.list(directory)) {
            files.map(path -> path.getFileName().toString())
                    .filter(name -> name.matches("TDR\\d+\\.class"))
                    .sorted()
                    .forEach(name -> classes.add(loadClass(name)));
        }
        return classes;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends TypedDependencyRule> loadClass(final String fileName) {
        final String className = RULE_PACKAGE + '.'
                + fileName.substring(0, fileName.length() - ".class".length());
        try {
            return (Class<? extends TypedDependencyRule>) Class.forName(className);
        } catch (final ClassNotFoundException e) {
            throw new IllegalStateException("cannot load rule class " + className, e);
        }
    }

    private TypedDependencyRule instantiate(final Class<? extends TypedDependencyRule> type) throws Exception {
        for (final Constructor<?> constructor : type.getDeclaredConstructors()) {
            constructor.setAccessible(true);
            final Class<?>[] parameters = constructor.getParameterTypes();
            if (parameters.length == 0) {
                return (TypedDependencyRule) constructor.newInstance();
            }
            if (parameters.length == 1 && parameters[0].equals(NlpProperties.class)) {
                return (TypedDependencyRule) constructor.newInstance(properties);
            }
        }
        throw new IllegalStateException("no usable constructor for " + type.getName());
    }

    private void injectRuleMatches(final TypedDependencyRule rule) throws Exception {
        final Field field = TypedDependencyRule.class.getDeclaredField("ruleMatches");
        field.setAccessible(true);
        field.set(rule, ruleMatches);
    }
}
