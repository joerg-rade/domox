package domox.dom.nlp;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit guardrail for {@link DependencyPosPredicates} — the part-of-speech half of the dependency
 * predicates.  A dependency whose POS is unset must answer {@code false} (the generator leaves such
 * a token unfiltered rather than guessing a tag), so every predicate is checked on a null POS too.
 */
class DependencyPosPredicatesTest {

    @Test
    void recognisesTheGovernorAsAVerb() {
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.VB, null))).isTrue();
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.VBG, null))).isTrue();
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.VBN, null))).isTrue();
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.VBP, null))).isTrue();
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.VBZ, null))).isTrue();
        assertThat(DependencyPosPredicates.isVerbA(pos(PartOfSpeechType.NN, null))).isFalse();
        assertThat(DependencyPosPredicates.isVerbA(pos(null, null))).isFalse();
    }

    @Test
    void recognisesTheGovernorAsANoun() {
        assertThat(DependencyPosPredicates.isNounA(pos(PartOfSpeechType.NN, null))).isTrue();
        assertThat(DependencyPosPredicates.isNounA(pos(PartOfSpeechType.NNP, null))).isTrue();
        assertThat(DependencyPosPredicates.isNounA(pos(PartOfSpeechType.NNS, null))).isTrue();
        assertThat(DependencyPosPredicates.isNounA(pos(PartOfSpeechType.NFP, null))).isTrue();
        assertThat(DependencyPosPredicates.isNounA(pos(PartOfSpeechType.JJ, null))).isFalse();
        assertThat(DependencyPosPredicates.isNounA(pos(null, null))).isFalse();
    }

    @Test
    void recognisesTheDependentAsANoun() {
        assertThat(DependencyPosPredicates.isNounB(pos(null, PartOfSpeechType.NN))).isTrue();
        assertThat(DependencyPosPredicates.isNounB(pos(null, PartOfSpeechType.NNS))).isTrue();
        assertThat(DependencyPosPredicates.isNounB(pos(null, PartOfSpeechType.PRP$))).isFalse();
        assertThat(DependencyPosPredicates.isNounB(pos(null, null))).isFalse();
    }

    @Test
    void recognisesTheDependentAsAnAdjective() {
        assertThat(DependencyPosPredicates.isAdjectiveB(pos(null, PartOfSpeechType.JJ))).isTrue();
        assertThat(DependencyPosPredicates.isAdjectiveB(pos(null, PartOfSpeechType.JJR))).isFalse();
        assertThat(DependencyPosPredicates.isAdjectiveB(pos(null, null))).isFalse();
    }

    /** Builds a dependency with the given (possibly null) governor/dependent POS. */
    private static TypedDependency pos(final PartOfSpeechType governor, final PartOfSpeechType dependent) {
        final TypedDependency td = new TypedDependency();
        td.setGovernorPos(governor);
        td.setDependentPos(dependent);
        return td;
    }
}
