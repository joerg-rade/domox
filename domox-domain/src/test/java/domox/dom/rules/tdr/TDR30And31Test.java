package domox.dom.rules.tdr;

import domox.dom.nlp.PartOfSpeechType;
import domox.dom.nlp.Sentence;
import domox.dom.nlp.TdType;
import domox.dom.nlp.TypedDependency;
import domox.dom.nlp.vocab.BasicAttributeVocabulary;
import domox.dom.rules.NlpProperties;
import domox.dom.rules.RuleMatches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Guardrail for the two <em>opt-in</em> rules {@link TDR30} and {@link TDR31} — the twins that model
 * input data and output data.
 *
 * <p>They are the only two rules that read the disabled-rules property, and they read it
 * <em>inverted</em>: {@code when()} opens with
 * {@code if (!nlpProperties.getDisabledRules().contains("TDR30")) return false;}, so the rule fires
 * only while its own name is listed — the opposite of what the property name suggests.  The shipped
 * {@code application.yml} does list them ({@code disabled-rules: TDR30, TDR31}), so the inversion is
 * load-bearing; this test <em>pins</em> the semantics rather than endorsing them.  The same block of
 * configuration carries a {@code #FIXME}: the rules currently match nothing because
 * {@code input-past-verbs} / {@code output-past-verbs} are left empty — the rules compare against the
 * lemmatised form, so the past-tense forms once listed there never matched.</p>
 *
 * <p>Same package as the rules on purpose: {@code currentTd} and {@code ruleMatches} are
 * {@code protected}, the pattern {@link AllTdrRulesSmokeTest} already uses.</p>
 */
class TDR30And31Test {

    /** A basic-attribute lemma; a non-word, so the shared static vocabulary stays uncontaminated. */
    private static final String ATTRIBUTE = "zzattribute";
    /** {@code capitalizeFirstLetter} uppercases only the first character. */
    private static final String ATTRIBUTE_CAPITALISED = "Zzattribute";

    private NlpProperties properties;
    private RuleMatches ruleMatches;

    @BeforeEach
    void setUp() {
        BasicAttributeVocabulary.register(Set.of(ATTRIBUTE));

        properties = new NlpProperties();
        properties.setDisabledRules(List.of("TDR30", "TDR31"));
        properties.setInputPastVerbs(List.of("zzcreated"));
        properties.setOutputPastVerbs(List.of("zzdisplayed"));

        ruleMatches = Mockito.mock(RuleMatches.class);
    }

    // ---------------------------------------------------------------- TDR30

    @Test
    void tdr30FiresOnlyWhileItsNameIsInTheDisabledRules() {
        final TDR30 rule = new TDR30(properties);

        assertThat(rule.appliesTo(dependency(TdType.OBL_BY, "zzcreated"))).isTrue();

        properties.setDisabledRules(List.of());

        assertThat(rule.appliesTo(dependency(TdType.OBL_BY, "zzcreated"))).isFalse();
    }

    @Test
    void tdr30RejectsAGovernorThatIsNotAPastFormOfAnInputVerb() {
        final TDR30 rule = new TDR30(properties);

        assertThat(rule.appliesTo(null)).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBL_BY, null))).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBJ, "zzcreated"))).isFalse();
        assertThat(rule.appliesTo(
                dependency(TdType.OBL_BY, "zzcreated", PartOfSpeechType.NN))).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBL_BY, "zzwalked"))).isFalse();
    }

    @Test
    void tdr30CollectsTheBasicAttributeDependentsAndRecordsAMatch() {
        final TDR30 rule = new TDR30(properties);
        rule.ruleMatches = ruleMatches;

        final Sentence sentence = new Sentence();
        addDependency(sentence, 1, TdType.OBL_BY, "zzcreated");
        final TypedDependency attribute = addDependency(sentence, 2, TdType.OBJ, "zzcreated");
        attribute.setDependentLemma(ATTRIBUTE);

        rule.analyzeAndMatch(sentence);

        assertThat(rule.getResult()).isEqualTo("Input_Data.add(" + ATTRIBUTE + ")");
        verify(ruleMatches).create(any(), eq("TDR30"), eq("Input_Data"), eq(ATTRIBUTE_CAPITALISED),
                isNull(), isNull(), eq("Input_Data.add(" + ATTRIBUTE + ")"));
    }

    @Test
    void tdr30FallsBackToTheTriggersOwnDependentWhenNoBasicAttributeIsPresent() {
        final TDR30 rule = new TDR30(properties);

        final Sentence sentence = new Sentence();
        addDependency(sentence, 1, TdType.OBL_BY, "zzcreated").setDependentLemma("zzreport");

        rule.analyzeAndMatch(sentence);

        assertThat(rule.getResult()).isEqualTo("Input_Data.add(zzreport)");
    }

    @Test
    void tdr30ProducesTheFallbackWhenTheTraceHasNoSentence() {
        final TDR30 rule = new TDR30(properties);
        rule.ruleMatches = ruleMatches;
        rule.currentTd = dependency(TdType.OBL_BY, "zzcreated");
        rule.currentTd.setDependentLemma("zzreport");

        assertThat(rule.when()).isTrue();
        rule.then();

        assertThat(rule.getResult()).isEqualTo("Input_Data.add(zzreport)");
        verifyNoInteractions(ruleMatches);
    }

    // ---------------------------------------------------------------- TDR31

    @Test
    void tdr31FiresOnlyWhileItsNameIsInTheDisabledRules() {
        final TDR31 rule = new TDR31(properties);

        assertThat(rule.appliesTo(dependency(TdType.OBL_WITH, "zzdisplayed"))).isTrue();

        properties.setDisabledRules(List.of("TDR30"));

        assertThat(rule.appliesTo(dependency(TdType.OBL_WITH, "zzdisplayed"))).isFalse();
    }

    @Test
    void tdr31RejectsAGovernorThatIsNotAPastFormOfAnOutputVerb() {
        final TDR31 rule = new TDR31(properties);

        assertThat(rule.appliesTo(null)).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBL_WITH, null))).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBJ, "zzdisplayed"))).isFalse();
        assertThat(rule.appliesTo(
                dependency(TdType.OBL_WITH, "zzdisplayed", PartOfSpeechType.NN))).isFalse();
        assertThat(rule.appliesTo(dependency(TdType.OBL_WITH, "zzshown"))).isFalse();
    }

    @Test
    void tdr31CollectsTheBasicAttributeDependentsAndRecordsAMatch() {
        final TDR31 rule = new TDR31(properties);
        rule.ruleMatches = ruleMatches;

        final Sentence sentence = new Sentence();
        addDependency(sentence, 1, TdType.OBL_WITH, "zzdisplayed");
        final TypedDependency attribute = addDependency(sentence, 2, TdType.OBJ, "zzdisplayed");
        attribute.setDependentLemma(ATTRIBUTE);

        rule.analyzeAndMatch(sentence);

        assertThat(rule.getResult()).isEqualTo("Output_Data.add(" + ATTRIBUTE + ")");
        verify(ruleMatches).create(any(), eq("TDR31"), eq("Output_Data"), eq(ATTRIBUTE_CAPITALISED),
                isNull(), isNull(), eq("Output_Data.add(" + ATTRIBUTE + ")"));
    }

    @Test
    void tdr31FallsBackToTheTriggersOwnDependentWhenNoBasicAttributeIsPresent() {
        final TDR31 rule = new TDR31(properties);

        final Sentence sentence = new Sentence();
        addDependency(sentence, 1, TdType.OBL_WITH, "zzdisplayed").setDependentLemma("zzreport");

        rule.analyzeAndMatch(sentence);

        assertThat(rule.getResult()).isEqualTo("Output_Data.add(zzreport)");
    }

    @Test
    void tdr31ProducesTheFallbackWhenTheTraceHasNoSentence() {
        final TDR31 rule = new TDR31(properties);
        rule.ruleMatches = ruleMatches;
        rule.currentTd = dependency(TdType.OBL_WITH, "zzdisplayed");
        rule.currentTd.setDependentLemma("zzreport");

        assertThat(rule.when()).isTrue();
        rule.then();

        assertThat(rule.getResult()).isEqualTo("Output_Data.add(zzreport)");
        verifyNoInteractions(ruleMatches);
    }

    // ---------------------------------------------------------------- helpers

    private static TypedDependency dependency(final TdType type, final String governorLemma) {
        return dependency(type, governorLemma, PartOfSpeechType.VB);
    }

    private static TypedDependency dependency(
            final TdType type, final String governorLemma, final PartOfSpeechType governorPos) {
        final TypedDependency td = new TypedDependency();
        td.setType(type);
        td.setGovernorPos(governorPos);
        td.setGovernorLemma(governorLemma);
        td.setGovernorGloss(governorLemma);
        td.setDependentPos(PartOfSpeechType.NN);
        td.setDependentLemma("zzdependent");
        td.setDependentGloss("zzdependent");
        return td;
    }

    private static TypedDependency addDependency(
            final Sentence sentence, final int index, final TdType type, final String governorLemma) {
        final TypedDependency td = dependency(type, governorLemma);
        td.setDependentIndex(index);
        td.setSentence(sentence);
        sentence.addTypedDependency(td);
        return td;
    }
}
