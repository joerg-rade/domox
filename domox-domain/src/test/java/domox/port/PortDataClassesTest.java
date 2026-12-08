package domox.port;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The port transfer objects are Kotlin {@code data class}es: their value semantics
 * ({@code equals}/{@code hashCode}/{@code toString}) and their all-argument constructors are the
 * contract the adapter serialises against, so a regression there (an accidental plain class, a
 * dropped field) is worth a cheap guardrail.
 */
class PortDataClassesTest {

    @Test
    void extendedDependencyCarriesEveryField() {
        final ExtendedDependencyTO dep = new ExtendedDependencyTO(
                "nsubj", 2L, "creates", "VBZ", "create", 1L, "customer", "NN", "customer");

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
    void everyDataClassHasValueSemantics() {
        assertThat(new BasicDependencyTO()).isEqualTo(new BasicDependencyTO()).hasSameHashCodeAs(new BasicDependencyTO());
        assertThat(new ExtendedDependencyTO()).isEqualTo(new ExtendedDependencyTO()).hasSameHashCodeAs(new ExtendedDependencyTO());
        assertThat(new TokenTO()).isEqualTo(new TokenTO()).hasSameHashCodeAs(new TokenTO());
        assertThat(new TimexTO()).isEqualTo(new TimexTO()).hasSameHashCodeAs(new TimexTO());
        assertThat(new NerConfidenceTO()).isEqualTo(new NerConfidenceTO()).hasSameHashCodeAs(new NerConfidenceTO());
        assertThat(new EntityMentionTO()).isEqualTo(new EntityMentionTO()).hasSameHashCodeAs(new EntityMentionTO());
        assertThat(new CorefMentionTO()).isEqualTo(new CorefMentionTO()).hasSameHashCodeAs(new CorefMentionTO());
        assertThat(new DocumentTO()).isEqualTo(new DocumentTO()).hasSameHashCodeAs(new DocumentTO());
        assertThat(new SentenceTO()).isEqualTo(new SentenceTO()).hasSameHashCodeAs(new SentenceTO());
    }

    @Test
    void dataClassesRenderTheirTypeName() {
        assertThat(new BasicDependencyTO().toString()).contains("BasicDependencyTO");
        assertThat(new ExtendedDependencyTO().toString()).contains("ExtendedDependencyTO");
        assertThat(new TokenTO().toString()).contains("TokenTO");
        assertThat(new TimexTO().toString()).contains("TimexTO");
        assertThat(new NerConfidenceTO().toString()).contains("NerConfidenceTO");
        assertThat(new EntityMentionTO().toString()).contains("EntityMentionTO");
        assertThat(new CorefMentionTO().toString()).contains("CorefMentionTO");
        assertThat(new DocumentTO().toString()).contains("DocumentTO");
        assertThat(new SentenceTO().toString()).contains("SentenceTO");
    }

    @Test
    void documentAndSentenceExposeTheirLists() {
        final TokenTO token = new TokenTO(1L, "customer", "customer", "customer", 0L, 0L, "NN", "", "", "", "", null, null);
        final SentenceTO sentence = new SentenceTO(
                0L, "", List.of(), List.of(), List.of(), "", "", List.of(), "", null, List.of(token));
        final DocumentTO document = new DocumentTO(List.of(sentence));

        assertThat(document.getSentences()).containsExactly(sentence);
        assertThat(sentence.getTokens()).containsExactly(token);
        assertThat(new NerConfidenceTO(0L).getNUMBER()).isEqualTo(0L);
    }
}
