package domox.dom.rules.catalog;

import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link ActionVocabularyCatalog} — the positive action-verb / service-noun
 * vocabulary consumed by TDR38 (business actions) and TDR39 (service concepts).
 *
 * <p>The lemmas are deliberately non-words: the catalog registers them into the <em>static</em>
 * {@code ActionVocabulary}, which other tests in the same JVM share.</p>
 */
class ActionVocabularyCatalogTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        nlpProperties = new NlpProperties();
        nlpProperties.setActionVerbs(List.of("zzcancel", "zzapprove"));
        nlpProperties.setServiceNouns(List.of("zzgateway", "zzregistry"));
    }

    private ActionVocabularyCatalog initialised() {
        final ActionVocabularyCatalog catalog = new ActionVocabularyCatalog(nlpProperties);
        catalog.init();
        return catalog;
    }

    @Test
    void initLoadsTheActionVerbsAndServiceNounsFromTheConfiguration() {
        final ActionVocabularyCatalog catalog = initialised();

        assertThat(catalog.isActionVerb("zzcancel")).isTrue();
        assertThat(catalog.isServiceNoun("zzgateway")).isTrue();
    }

    @Test
    void thePredicatesAreCaseInsensitiveAndRejectUnknownAndNullLemmas() {
        final ActionVocabularyCatalog catalog = initialised();

        assertThat(catalog.isActionVerb("ZZAPPROVE")).isTrue();
        assertThat(catalog.isServiceNoun("ZZREGISTRY")).isTrue();

        assertThat(catalog.isActionVerb("zzwaits")).isFalse();
        assertThat(catalog.isServiceNoun("zzbasket")).isFalse();
        assertThat(catalog.isActionVerb(null)).isFalse();
        assertThat(catalog.isServiceNoun(null)).isFalse();
    }

    @Test
    void theAddersExtendTheVocabularyAndRejectNullAndDuplicates() {
        final ActionVocabularyCatalog catalog = initialised();

        assertThat(catalog.addResponsibilityVerb("zzsubmit")).isTrue();
        assertThat(catalog.isActionVerb("zzsubmit")).isTrue();
        assertThat(catalog.addResponsibilityVerb("zzsubmit")).isFalse();
        assertThat(catalog.addResponsibilityVerb(null)).isFalse();

        assertThat(catalog.addServiceNoun("zzbroker")).isTrue();
        assertThat(catalog.isServiceNoun("zzbroker")).isTrue();
        assertThat(catalog.addServiceNoun("zzbroker")).isFalse();
        assertThat(catalog.addServiceNoun(null)).isFalse();
    }

    @Test
    void initToleratesAMissingConfigurationList() {
        nlpProperties.setActionVerbs(null);
        nlpProperties.setServiceNouns(null);

        assertThatCode(this::initialised).doesNotThrowAnyException();
        assertThat(initialised().isActionVerb("zzcancel")).isFalse();
    }
}
