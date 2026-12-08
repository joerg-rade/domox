package domox.dom.nlp;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit guardrail for {@link Sentence} — the title, the ordered typed-dependency list (with its
 * {@code previousTd}/{@code nextTd} neighbours) and the lazily-built syntax diagram.
 */
class SentenceTest {

    @Test
    void titleIsTheTextUpToTheFirstColon() {
        final Sentence plain = new Sentence();
        assertThat(plain.title()).isEmpty();

        final Sentence withColon = new Sentence();
        withColon.setText("Create order: the customer places an order");
        assertThat(withColon.title()).isEqualTo("Create order");

        final Sentence withoutColon = new Sentence();
        withoutColon.setText("  the customer places an order  ");
        assertThat(withoutColon.title()).isEqualTo("the customer places an order");
    }

    @Test
    void addTypedDependencyKeepsTheListOrderedByDependentIndex() {
        final Sentence sentence = new Sentence();
        sentence.addTypedDependency(dependency(5));
        sentence.addTypedDependency(dependency(1));
        sentence.addTypedDependency(dependency(3));

        assertThat(sentence.getTypedDependencies())
                .extracting(TypedDependency::getDependentIndex)
                .containsExactly(1, 3, 5);
    }

    @Test
    void exposesTheNeighbouringDependencies() {
        final Sentence sentence = new Sentence();
        final TypedDependency first = dependency(1);
        final TypedDependency second = dependency(2);
        sentence.addTypedDependency(first);
        sentence.addTypedDependency(second);

        assertThat(sentence.previousTd(first)).isNull();
        assertThat(sentence.nextTd(first)).isSameAs(second);
        assertThat(sentence.previousTd(second)).isSameAs(first);
        assertThat(sentence.nextTd(second)).isNull();
        assertThat(sentence.previousTd(dependency(99))).isNull();
        assertThat(sentence.nextTd(dependency(99))).isNull();
    }

    @Test
    void diagramIsBuiltOnDemand() {
        final Sentence sentence = new Sentence();
        assertThat(sentence.hasDiagram()).isFalse();
        assertThat(sentence.getDiagram()).isNull();

        sentence.updateImageFromBytes(new byte[] {1, 2, 3}, "sentence.pdf");

        assertThat(sentence.hasDiagram()).isTrue();
        assertThat(sentence.getDiagram()).isNotNull();
    }

    private static TypedDependency dependency(final int dependentIndex) {
        final TypedDependency td = new TypedDependency();
        td.setDependentIndex(dependentIndex);
        return td;
    }
}
