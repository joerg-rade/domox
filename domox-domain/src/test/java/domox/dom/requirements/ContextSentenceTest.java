package domox.dom.requirements;

import domox.dom.nlp.Sentence;
import org.apache.causeway.applib.annotation.Property;
import org.apache.causeway.applib.annotation.PropertyLayout;
import org.apache.causeway.applib.annotation.Snapshot;
import org.apache.causeway.applib.annotation.Where;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the row a candidate's <em>Context Sentences</em> tab renders — {@link ContextSentence}:
 * that the text it exposes is the sentence with the words the match reported marked, that it carries
 * the sentence itself (as the row's title, not as a second column of the tab), and that the defaults
 * the viewer reads hold before anything is set.
 * <p>
 * The row is the <em>pair</em> (candidate, sentence): one sentence is evidence for several candidates
 * and is highlighted differently in each, which is why it is a view model rather than the
 * {@link Sentence}.  The mapping that builds the rows is pinned by {@code ContextEvidenceTest}.
 */
class ContextSentenceTest {

    @Test
    void of_highlightsTheWordsTheSentenceMatchedOn_andCarriesTheSentence() {
        // given: the sentence writes the word as "Pets", while the matched lemma was "pet"
        final Sentence sentence = new Sentence();
        sentence.setText("Pets are groomed by a pet shop.");

        // when
        final ContextSentence row = ContextSentence.of(sentence, List.of("Pets"));

        // then
        assertThat(row.getText().html()).isEqualTo("<mark>Pets</mark> are groomed by a pet shop.");
        assertThat(row.getSentence()).isSameAs(sentence);
    }

    @Test
    void of_withoutTerms_showsTheSentenceUnmarked() {
        final Sentence sentence = new Sentence();
        sentence.setText("A pet shop.");

        assertThat(ContextSentence.of(sentence, List.of()).getText().html()).isEqualTo("A pet shop.");
    }

    @Test
    void title_isTheSentencesOwnTitle() {
        // the row reads exactly as the sentence does in the sentence list
        final Sentence sentence = new Sentence();
        sentence.setText("Source sentence : \" A pet shop . \"");

        assertThat(ContextSentence.of(sentence, List.of()).title()).isEqualTo("Source sentence");
    }

    @Test
    void title_ofARowWithoutASentenceIsEmpty() {
        // the viewer reads the title of a row it has just built — an unset row must not throw
        assertThat(new ContextSentence().title()).isEmpty();
    }

    @Test
    void text_ofARowWithoutTextIsEmptyMarkup() {
        // likewise the text cell: an unset row renders empty rather than null
        assertThat(new ContextSentence().getText().html()).isEmpty();
    }

    // --- what the snapshot carries: the row must survive its own memento ---------

    /**
     * The {@code sentence} must <em>not</em> be snapshotted.
     *
     * <p>It is an <em>entity</em>, and Causeway walks the snapshotted properties <em>outside</em> a
     * transaction — where an entity reference cannot be resolved to its identifier — so a memento that
     * carried it failed the whole page with a {@code NullPointerException} inside
     * {@code DataTable$SerializationProxy}.  The predicate the framework reads is
     * {@code OneToOneAssociation#isIncludedWithSnapshots()}, which is false exactly when this
     * annotation says {@link Snapshot#EXCLUDED}.</p>
     */
    @Test
    void sentence_isNotSnapshotted() {
        assertThat(propertyOf("getSentence").snapshot()).isEqualTo(Snapshot.EXCLUDED);
    }

    /**
     * {@code sentenceTitle} replaces it in the snapshot: a plain {@code String} that {@link
     * ContextSentence#of} fills, so the row still knows what it is once rebuilt from its memento.
     *
     * <p>Included explicitly, not left to the default: the two properties are the mirror image of each
     * other, and the pair of assertions below says so.</p>
     */
    @Test
    void sentenceTitle_isFilledByTheRowAndTravelsInTheSnapshot() {
        final Sentence sentence = new Sentence();
        sentence.setText("Source sentence : \" A pet shop . \"");
        final ContextSentence row = ContextSentence.of(sentence, List.of());

        assertThat(row.getSentenceTitle()).isEqualTo("Source sentence");
        assertThat(propertyOf("getSentenceTitle").snapshot()).isEqualTo(Snapshot.INCLUDED);
    }

    /** It is the memento's carrier for the title, not a member of its own to read. */
    @Test
    void sentenceTitle_isHiddenEverywhere() {
        assertThat(layoutOf("getSentenceTitle").hidden()).isEqualTo(Where.EVERYWHERE);
    }

    /**
     * The row a page renders after a reload — rebuilt from its memento, so only the snapshotted
     * properties set and the sentence absent — still titles itself, and asking it for the sentence
     * does not throw.  This is the state the crash was about.
     */
    @Test
    void title_survivesARowRebuiltFromItsMemento() {
        final ContextSentence restored = new ContextSentence();
        restored.setSentenceTitle("Source sentence");

        assertThat(restored.title()).isEqualTo("Source sentence");
        assertThat(restored.getSentence()).isNull();
    }

    @Test
    void sentence_isNotAColumnOfTheTab() {
        // the tab lists each sentence as its own (highlighted) text, so the sentence is not shown as a
        // column of that table; it stays a property — the row's title column is what opens the row
        final PropertyLayout layout = layoutOf("getSentence");

        assertThat(layout).isNotNull();
        assertThat(layout.hidden()).isEqualTo(Where.ALL_TABLES);
    }

    /** The {@link PropertyLayout} of the named getter, as the metamodel reads it. */
    private static PropertyLayout layoutOf(final String getter) {
        return annotationOn(getter, PropertyLayout.class);
    }

    /** The {@link Property} of the named getter, as the metamodel reads it. */
    private static Property propertyOf(final String getter) {
        return annotationOn(getter, Property.class);
    }

    private static <A extends java.lang.annotation.Annotation> A annotationOn(
            final String getter, final Class<A> annotationType) {
        try {
            final A annotation = ContextSentence.class.getMethod(getter).getAnnotation(annotationType);
            if (annotation == null) {
                throw new AssertionError("ContextSentence#" + getter + " has no @" + annotationType.getSimpleName());
            }
            return annotation;
        } catch (final NoSuchMethodException e) {
            throw new AssertionError("ContextSentence#" + getter + " is gone", e);
        }
    }
}
