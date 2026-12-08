package domox.port;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit guardrail for {@link ExtendedDependencyFactory} — the sentence-to-dependency projection that
 * amends the parser's basic dependencies with each token's part-of-speech and lemma, plus the two
 * validation branches that reject a sentence with no dependencies or no tokens.
 */
class ExtendedDependencyFactoryTest {

    @Test
    void rejectsASentenceWithoutDependencies() {
        assertThatThrownBy(() -> new ExtendedDependencyFactory(new SentenceTO()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one dependency");
    }

    @Test
    void rejectsASentenceWithoutTokens() {
        final SentenceTO noTokens = sentence(List.of(dependency("nsubj", 2L, "creates", 1L, "customer")), List.of());
        assertThatThrownBy(() -> new ExtendedDependencyFactory(noTokens))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one dependency");
    }

    @Test
    void mapsPosAndLemmaFromTheMatchingTokens() {
        final SentenceTO to = sentence(
                List.of(dependency("nsubj", 2L, "creates", 1L, "customer")),
                List.of(token(1L, "customer", "NN", "customer"), token(2L, "creates", "VBZ", "create")));

        final List<ExtendedDependencyTO> dependencies = new ExtendedDependencyFactory(to).getDependencies();

        assertThat(dependencies).hasSize(1);
        final ExtendedDependencyTO dep = dependencies.getFirst();
        assertThat(dep.getDep()).isEqualTo("nsubj");
        assertThat(dep.getGovernor()).isEqualTo(2L);
        assertThat(dep.getGovernorGloss()).isEqualTo("creates");
        assertThat(dep.getGovernorPos()).isEqualTo("VBZ");
        assertThat(dep.getGovernorLemma()).isEqualTo("create");
        assertThat(dep.getDependent()).isEqualTo(1L);
        assertThat(dep.getDependentGloss()).isEqualTo("customer");
        assertThat(dep.getDependentPos()).isEqualTo("NN");
        assertThat(dep.getDependentLemma()).isEqualTo("customer");
    }

    @Test
    void fallsBackToEmptyPosAndLemmaWhenATokenIsMissing() {
        // The governor token (index 9) and the dependent token (index 8) are both absent.
        final SentenceTO to = sentence(
                List.of(dependency("nsubj", 9L, "ghost", 8L, "phantom")),
                List.of(token(0L, "real", "NN", "real")));

        final ExtendedDependencyTO dep = new ExtendedDependencyFactory(to).getDependencies().getFirst();

        assertThat(dep.getGovernorPos()).isEmpty();
        assertThat(dep.getGovernorLemma()).isEmpty();
        assertThat(dep.getDependentPos()).isEmpty();
        assertThat(dep.getDependentLemma()).isEmpty();
    }

    // ---------------------------------------------------------------- helpers

    private static BasicDependencyTO dependency(
            final String dep, final long governor, final String governorGloss,
            final long dependent, final String dependentGloss) {
        return new BasicDependencyTO(dep, governor, governorGloss, dependent, dependentGloss);
    }

    private static TokenTO token(final long index, final String word, final String pos, final String lemma) {
        return new TokenTO(index, word, word, lemma, 0L, 0L, pos, "", "", "", "", null, null);
    }

    private static SentenceTO sentence(final List<BasicDependencyTO> dependencies, final List<TokenTO> tokens) {
        return new SentenceTO(0L, "", List.of(), List.of(), dependencies, "", "", List.of(), "", null, tokens);
    }
}
