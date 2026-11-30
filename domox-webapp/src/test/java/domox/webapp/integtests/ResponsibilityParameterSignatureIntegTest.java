package domox.webapp.integtests;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ResponsibilityCdd;
import domox.dom.crc.model.ResponsibilityParameter;
import domox.dom.crc.repository.ClassCddRepository;
import domox.dom.crc.repository.ResponsibilityCddRepository;
import domox.dom.requirements.CorpusIngestion;

/**
 * Guardrail for <b>P8</b> ({@code ANALYSIS_PATTERNS_REVIEW.md} §8): an operation's parameter list
 * is the signature of the sentence that <em>created</em> it, not the union of every object the verb
 * ever governed in the corpus.
 *
 * <p><b>The regression this pins.</b> {@code CandidateFactory} called {@code addParameters} once per
 * rule match, and every match whose {@code (class, verb)} merged into the same operation appended its
 * own sentence's object nouns to the shared list ({@code addParameter} only deduplicated). An
 * operation is a merge target for every sentence stating the same actor and verb, so its parameter
 * list became the union of the verb's whole vocabulary: measured on the PetShop model, {@code offer}
 * carried <b>20</b> parameters drawn from 24 sentences, {@code provide} 19, {@code receive} 18 — 509
 * rows over 179 operations, a mean of 2.8 and a maximum of 20. A signature of twenty parameters is not
 * a signature.</p>
 *
 * <p><b>What the fix does.</b> Two changes, both asserted here:</p>
 * <ol>
 *   <li><b>Scope to the creating match</b> — {@code addParameters} runs only when the operation did
 *       not exist yet ({@code isNewOperation}), so owner, return type and signature all come from the
 *       <em>same</em> sentence. {@code offer} drops from 20 parameters to one ({@code service}).</li>
 *   <li><b>Deduplicate case-insensitively</b> — {@code ResponsibilityCandidates#addParameter} compares
 *       names with {@code equalsIgnoreCase}, because the parser emits the same noun both capitalised
 *       and not ({@code product} / {@code Product}). Case-sensitive dedupe let one object onto a list
 *       twice under two spellings ({@code Trainer.cancel} carried {@code shop: Shop} <em>and</em>
 *       {@code Shop: Shop}).</li>
 * </ol>
 *
 * <p><b>Why the assertions are structural, not exact counts.</b> The absolute totals depend on the
 * CoreNLP model and the rule set, so pinning {@code 243} would fail on an unrelated upgrade — and
 * two runs of the fixed code already differ by one row. What must
 * not come back is the <em>shape</em> — a parameter list longer than a signature, or the same noun
 * twice under two spellings — so the test asserts the properties and prints the numbers for the
 * record. The pre-fix figures above are the reference the bounds are set against.</p>
 *
 * <p><b>Measured on the fixed code</b> (2026-11, real PetShop corpus, CoreNLP service up, fresh DB):
 * 243 parameter rows over 193 operations (178 carrying at least one), maximum <b>4</b>;
 * {@code offer} = {@code [service]}. Histogram 0:15, 1:124, 2:47, 3:3, 4:4. By type: 204 rows name a
 * model class (76 of them the owning class itself) and 39 name no class.</p>
 *
 * <p>Requires the CoreNLP service (docker {@code domox-nlp-1}) on {@code localhost:8999} and a fresh
 * (empty) Testcontainers database, so the {@code existsByContent} guard does not skip the load — the
 * same preconditions as {@link CorpusCandidateDedupIntegTest}.</p>
 */
@Transactional
class ResponsibilityParameterSignatureIntegTest extends ApplicationIntegTestAbstract {

    /** The operation whose accumulation the review singled out: 20 parameters from 24 sentences. */
    private static final String HEADLINE_OPERATION = "offer";

    /**
     * Upper bound on the whole corpus' parameter rows. Pre-fix 509; the fix brings it to ~243. The
     * bound sits well above the fixed figure (so a CoreNLP drift does not fail it) and well below the
     * pre-fix one (so a return of the accumulation does).
     */
    private static final int TOTAL_PARAMETER_BOUND = 350;

    /** Longest acceptable parameter list: a signature, not a vocabulary. Pre-fix maximum was 20. */
    private static final int MAX_PARAMETERS_PER_OPERATION = 5;

    @Autowired
    private CorpusIngestion corpusIngestion;

    @Autowired
    private ResponsibilityCddRepository responsibilityCddRepository;

    @Autowired
    private ClassCddRepository classCddRepository;

    @Test
    void operationParameters_areTheCreatingSentencesSignature_notTheVerbsWholeVocabulary() {
        // when: run the full analysis over every UC* document of the PetShop corpus
        final int loaded = corpusIngestion.loadSampleFiles();
        assertThat(loaded).as("all 15 UC* corpus files are newly loaded").isEqualTo(15);

        final List<ResponsibilityCdd> operations = responsibilityCddRepository.findAll();
        final List<ResponsibilityCdd> withParameters = operations.stream()
                .filter(operation -> !parametersOf(operation).isEmpty())
                .toList();
        final int totalParameters = operations.stream()
                .mapToInt(operation -> parametersOf(operation).size())
                .sum();
        final int maxParameters = operations.stream()
                .mapToInt(operation -> parametersOf(operation).size())
                .max()
                .orElse(0);

        // The numbers, for the record — this is the figure the P9 render/drop decision is made on.
        System.out.printf(
                "[P8] %d operations, %d carry parameters, %d parameter rows total, max %d per operation%n",
                operations.size(), withParameters.size(), totalParameters, maxParameters);
        System.out.printf(
                "[P8] longest signatures: %s%n",
                withParameters.stream()
                        .sorted((a, b) -> Integer.compare(parametersOf(b).size(), parametersOf(a).size()))
                        .limit(5)
                        .map(operation -> operation.getCandidateName() + "(" + parameterNames(operation) + ")")
                        .toList());
        System.out.printf(
                "[P8] self-parameters (owner class == parameter type): %d%n",
                selfParameterCount(operations));
        System.out.printf(
                "[P8] `%s` signature: %s%n",
                HEADLINE_OPERATION, parameterNames(operations, HEADLINE_OPERATION));
        System.out.printf(
                "[P8] parameter-count histogram: %s%n",
                parameterCountHistogram(operations));
        System.out.printf(
                "[P8] type buckets: %s%n",
                typeBuckets(operations, classCddRepository.findAll()));
        System.out.printf(
                "[P8] unresolved types (no ClassCdd bears the name): %s%n",
                unresolvedTypes(operations, classCddRepository.findAll()));

        // then: the accumulation is gone — no list is a vocabulary, and the corpus total is a
        // fraction of the pre-fix 509.
        assertThat(maxParameters)
                .as("no operation carries a vocabulary-sized parameter list (pre-fix maximum: 20)")
                .isLessThanOrEqualTo(MAX_PARAMETERS_PER_OPERATION);
        assertThat(totalParameters)
                .as("the corpus' parameter rows stay far below the pre-fix union of 509")
                .isLessThan(TOTAL_PARAMETER_BOUND);

        // and: the headline case — 24 sentences about offering collapse to the creating sentence's
        // object, instead of gluing the whole offering vocabulary onto one operation.
        assertThat(parameterNames(operations, HEADLINE_OPERATION))
                .as("`%s` carries the creating sentence's object, not the verb's whole vocabulary",
                        HEADLINE_OPERATION)
                .hasSizeLessThanOrEqualTo(2);

        // and: no operation carries the same noun twice under two spellings (the case-insensitive
        // dedupe). Pre-fix, 13 operations carried a `step`/`Step` pair.
        assertThat(operationsWithCaseVariantParameters(operations))
                .as("no operation lists one noun twice under two spellings")
                .isEmpty();
    }

    // ======================================================================
    // helpers
    // ======================================================================

    private static List<ResponsibilityParameter> parametersOf(final ResponsibilityCdd operation) {
        return operation.inputTypeList != null ? operation.inputTypeList : List.of();
    }

    private static String parameterNames(final ResponsibilityCdd operation) {
        return parametersOf(operation).stream()
                .map(ResponsibilityParameter::getCandidateName)
                .collect(Collectors.joining(", "));
    }

    private static List<String> parameterNames(
            final List<ResponsibilityCdd> operations, final String operationName) {
        return operations.stream()
                .filter(operation -> operationName.equals(operation.getCandidateName()))
                .findFirst()
                .map(operation -> parametersOf(operation).stream()
                        .map(ResponsibilityParameter::getCandidateName)
                        .toList())
                .orElseGet(List::of);
    }

    /** A parameter whose type is the owning class itself — {@code confirm(transaction: Transaction)}. */
    private static long selfParameterCount(final List<ResponsibilityCdd> operations) {
        return operations.stream()
                .filter(operation -> operation.classCdd != null)
                .flatMap(operation -> parametersOf(operation).stream()
                        .filter(parameter -> parameter.getType() != null
                                && parameter.getType().equals(operation.classCdd.getCandidateName())))
                .count();
    }

    /** How many operations carry 0, 1, 2, … parameters — the shape the P9 render decision reads. */
    private static String parameterCountHistogram(final List<ResponsibilityCdd> operations) {
        return operations.stream()
                .collect(Collectors.groupingBy(
                        operation -> parametersOf(operation).size(), Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + ":" + entry.getValue())
                .collect(Collectors.joining("  "));
    }

    /**
     * Splits the parameter rows by whether their type names a model class — the signal for whether
     * rendering the parameter axis would show the model or the parser's vocabulary.
     * <p>
     * {@code model} — the type matches a {@code ClassCdd} name (case-insensitively, because the parser
     * emits the same noun capitalised and not); {@code self} — the type is the <em>owning</em> class,
     * i.e. the class diagram's edge would point at its own box; {@code unresolved} — no model class
     * bears the name, so the type is a use-case noun ({@code session}, {@code refund}, {@code step})
     * rather than a class.
     */
    private static String typeBuckets(
            final List<ResponsibilityCdd> operations, final List<ClassCdd> classes) {
        final java.util.Set<String> classNames = classes.stream()
                .map(ClassCdd::getCandidateName)
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        final List<ResponsibilityParameter> parameters = operations.stream()
                .flatMap(operation -> parametersOf(operation).stream())
                .toList();
        final long selfCount = selfParameterCount(operations);
        final long modelCount = parameters.stream()
                .filter(parameter -> parameter.getType() != null
                        && classNames.contains(parameter.getType().toLowerCase(Locale.ROOT)))
                .count();
        return String.format(
                "model=%d (of which self=%d)  unresolved=%d  total=%d",
                modelCount, selfCount, parameters.size() - modelCount, parameters.size());
    }

    /** The type names no model class bears, most frequent first — the P9 reject-policy target list. */
    private static String unresolvedTypes(
            final List<ResponsibilityCdd> operations, final List<ClassCdd> classes) {
        final java.util.Set<String> classNames = classes.stream()
                .map(ClassCdd::getCandidateName)
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        return operations.stream()
                .flatMap(operation -> parametersOf(operation).stream())
                .map(ResponsibilityParameter::getType)
                .filter(java.util.Objects::nonNull)
                .filter(type -> !classNames.contains(type.toLowerCase(Locale.ROOT)))
                .collect(Collectors.groupingBy(
                        type -> type.toLowerCase(Locale.ROOT), Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(entry -> entry.getKey() + "(" + entry.getValue() + ")")
                .collect(Collectors.joining(", "));
    }

    /** The operations that carry one noun twice under two spellings, as {@code op:name} pairs. */
    private static List<String> operationsWithCaseVariantParameters(
            final List<ResponsibilityCdd> operations) {
        return operations.stream()
                .filter(operation -> caseVariantNames(operation).findAny().isPresent())
                .map(operation -> operation.getCandidateName() + ":" + caseVariantNames(operation)
                        .collect(Collectors.joining(",")))
                .sorted()
                .toList();
    }

    /** The lowercase names that occur more than once within one operation's parameter list. */
    private static java.util.stream.Stream<String> caseVariantNames(final ResponsibilityCdd operation) {
        return parametersOf(operation).stream()
                .collect(Collectors.groupingBy(
                        parameter -> parameter.getCandidateName().toLowerCase(Locale.ROOT),
                        Collectors.counting()))
                .entrySet().stream()
                .filter(entry -> entry.getValue() > 1L)
                .map(Map.Entry::getKey)
                .sorted();
    }
}
