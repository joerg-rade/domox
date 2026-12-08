package domox.dom.rules.catalog;

import domox.dom.nlp.vocab.BasicAttributeVocabulary;
import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link BasicAttributeCatalog} — the "generic attribute" vocabulary the
 * TDR1–TDR13 attribute rules consult: it is loaded from {@link NlpProperties} at init, answers
 * {@link BasicAttributeCatalog#contains(String)} case-insensitively, and mirrors every entry into
 * the <em>static</em> {@code BasicAttributeVocabulary} the static predicates read.
 *
 * <p>The lemmas used here are deliberately non-words, and the static
 * {@code BasicAttributeVocabulary} — shared by every test in the same JVM — is reset before each
 * test so the assertions on it are isolated.</p>
 */
class BasicAttributeCatalogTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        BasicAttributeVocabulary.reset();
        nlpProperties = new NlpProperties();
        nlpProperties.setBasicAttributes(List.of("zzsize", "zzcolour"));
    }

    private BasicAttributeCatalog initialised() {
        final BasicAttributeCatalog catalog = new BasicAttributeCatalog(nlpProperties);
        catalog.init();
        return catalog;
    }

    @Test
    void initLoadsTheBasicAttributesFromTheConfigurationAndMirrorsThemIntoTheVocabulary() {
        final BasicAttributeCatalog catalog = initialised();

        assertThat(catalog.contains("zzsize")).isTrue();
        assertThat(catalog.contains("zzcolour")).isTrue();
        assertThat(BasicAttributeVocabulary.contains("zzsize")).isTrue();
        assertThat(BasicAttributeVocabulary.contains("zzcolour")).isTrue();
    }

    @Test
    void containsIsCaseInsensitiveAndRejectsUnknownAndNullLemmas() {
        final BasicAttributeCatalog catalog = initialised();

        assertThat(catalog.contains("ZZSIZE")).isTrue();
        assertThat(catalog.contains("ZzColour")).isTrue();
        assertThat(catalog.contains("zzweight")).isFalse();
        assertThat(catalog.contains(null)).isFalse();
    }

    @Test
    void addExtendsTheCatalogAndTheVocabularyAndRejectsNullAndDuplicates() {
        final BasicAttributeCatalog catalog = initialised();

        assertThat(catalog.add("zzweight")).isTrue();
        assertThat(catalog.contains("zzweight")).isTrue();
        assertThat(BasicAttributeVocabulary.contains("zzweight")).isTrue();

        assertThat(catalog.add("zzweight")).isFalse();
        assertThat(catalog.add(null)).isFalse();
    }

    @Test
    void isBasicAttributeIsCaseSensitiveUnlikeContains() {
        final BasicAttributeCatalog catalog = initialised();

        assertThat(catalog.isBasicAttribute("zzsize")).isTrue();
        assertThat(catalog.isBasicAttribute("ZZSIZE")).isFalse();
    }

    @Test
    void initToleratesAMissingConfigurationList() {
        nlpProperties.setBasicAttributes(null);

        assertThatCode(this::initialised).doesNotThrowAnyException();
        assertThat(initialised().contains("zzsize")).isFalse();
    }
}
