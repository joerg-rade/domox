package domox.dom.rules.catalog;

import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link GeneralizationCatalog} — the configuration-driven vocabulary consumed by
 * TDR38/39/40: it is loaded from {@link NlpProperties} at init, answers its four predicates
 * case-insensitively, and can be extended programmatically.
 *
 * <p>The lemmas used here are deliberately non-words: the catalog registers them into the
 * <em>static</em> {@code GeneralizationVocabulary}, which other tests in the same JVM share.</p>
 */
class GeneralizationCatalogTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        nlpProperties = new NlpProperties();
        nlpProperties.setCopulaBeVerbs(List.of("zzbe", "zzis"));
        nlpProperties.setIndefiniteArticles(List.of("zzan"));
        nlpProperties.setKindTypeSortTerms(List.of("zzkind", "zztype"));
        nlpProperties.setGeneralizationStopAdjectives(List.of("zzgeneric"));
    }

    private GeneralizationCatalog initialised() {
        final GeneralizationCatalog catalog = new GeneralizationCatalog(nlpProperties);
        catalog.init();
        return catalog;
    }

    @Test
    void initLoadsEveryVocabularyFromTheConfiguration() {
        final GeneralizationCatalog catalog = initialised();

        assertThat(catalog.isBeVerb("zzis")).isTrue();
        assertThat(catalog.isIndefiniteArticle("zzan")).isTrue();
        assertThat(catalog.isKindTypeOrSort("zzkind")).isTrue();
        assertThat(catalog.isStopAdjective("zzgeneric")).isTrue();
    }

    @Test
    void thePredicatesAreCaseInsensitiveAndRejectUnknownAndNullLemmas() {
        final GeneralizationCatalog catalog = initialised();

        assertThat(catalog.isBeVerb("ZZIS")).isTrue();
        assertThat(catalog.isIndefiniteArticle("ZZAN")).isTrue();
        assertThat(catalog.isStopAdjective("ZZGENERIC")).isTrue();

        assertThat(catalog.isBeVerb("walks")).isFalse();
        assertThat(catalog.isIndefiniteArticle("zzthe")).isFalse();
        assertThat(catalog.isStopAdjective("zzspecific")).isFalse();
        assertThat(catalog.isKindTypeOrSort("zzcolour")).isFalse();

        assertThat(catalog.isBeVerb(null)).isFalse();
        assertThat(catalog.isIndefiniteArticle(null)).isFalse();
        assertThat(catalog.isStopAdjective(null)).isFalse();
        assertThat(catalog.isKindTypeOrSort(null)).isFalse();
    }

    @Test
    void aKindTypeOrSortTermMatchesAsASubstringOfTheLemma() {
        final GeneralizationCatalog catalog = initialised();

        assertThat(catalog.isKindTypeOrSort("zztypewriter")).isTrue();
        assertThat(catalog.isKindTypeOrSort("ZZKIND")).isTrue();
    }

    @Test
    void theAddersExtendTheVocabularyAndRejectNullAndDuplicates() {
        final GeneralizationCatalog catalog = initialised();

        assertThat(catalog.addBeVerb("zzseems")).isTrue();
        assertThat(catalog.isBeVerb("zzseems")).isTrue();
        assertThat(catalog.addBeVerb("zzseems")).isFalse();
        assertThat(catalog.addBeVerb(null)).isFalse();

        assertThat(catalog.addIndefiniteArticle("zzsome")).isTrue();
        assertThat(catalog.addIndefiniteArticle("zzsome")).isFalse();
        assertThat(catalog.addIndefiniteArticle(null)).isFalse();

        assertThat(catalog.addKindTypeSortTerm("zzform")).isTrue();
        assertThat(catalog.isKindTypeOrSort("zzform")).isTrue();
        assertThat(catalog.addKindTypeSortTerm("zzform")).isFalse();
        assertThat(catalog.addKindTypeSortTerm(null)).isFalse();

        assertThat(catalog.addStopAdjective("zzminor")).isTrue();
        assertThat(catalog.isStopAdjective("zzminor")).isTrue();
        assertThat(catalog.addStopAdjective("zzminor")).isFalse();
        assertThat(catalog.addStopAdjective(null)).isFalse();
    }

    @Test
    void initToleratesAMissingConfigurationList() {
        nlpProperties.setCopulaBeVerbs(null);
        nlpProperties.setIndefiniteArticles(null);
        nlpProperties.setKindTypeSortTerms(null);
        nlpProperties.setGeneralizationStopAdjectives(null);

        assertThatCode(this::initialised).doesNotThrowAnyException();
        assertThat(initialised().isBeVerb("zzis")).isFalse();
    }
}
