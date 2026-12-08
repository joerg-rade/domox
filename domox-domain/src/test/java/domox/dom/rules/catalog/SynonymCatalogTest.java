package domox.dom.rules.catalog;

import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link SynonymCatalog} — the configuration-driven synonym-marker vocabulary
 * consumed by TDR41 (the defining constructions "X, also known as Y").
 *
 * <p>The lemmas are deliberately non-words: the catalog registers them into the <em>static</em>
 * {@code SynonymVocabulary}, which other tests in the same JVM share.</p>
 */
class SynonymCatalogTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        nlpProperties = new NlpProperties();
        nlpProperties.setSynonymMarkers(List.of("zztermed", "zzcalled"));
    }

    private SynonymCatalog initialised() {
        final SynonymCatalog catalog = new SynonymCatalog(nlpProperties);
        catalog.init();
        return catalog;
    }

    @Test
    void initLoadsTheSynonymMarkersFromTheConfiguration() {
        final SynonymCatalog catalog = initialised();

        assertThat(catalog.isSynonymMarker("zztermed")).isTrue();
        assertThat(catalog.isSynonymMarker("zzcalled")).isTrue();
    }

    @Test
    void thePredicateIsCaseInsensitiveAndRejectsUnknownAndNullLemmas() {
        final SynonymCatalog catalog = initialised();

        assertThat(catalog.isSynonymMarker("ZZTERMED")).isTrue();
        assertThat(catalog.isSynonymMarker("zzrenamed")).isFalse();
        assertThat(catalog.isSynonymMarker(null)).isFalse();
    }

    @Test
    void addSynonymMarkerExtendsTheVocabularyAndRejectsNullAndDuplicates() {
        final SynonymCatalog catalog = initialised();

        assertThat(catalog.addSynonymMarker("zzaliased")).isTrue();
        assertThat(catalog.isSynonymMarker("zzaliased")).isTrue();
        assertThat(catalog.addSynonymMarker("zzaliased")).isFalse();
        assertThat(catalog.addSynonymMarker(null)).isFalse();
    }

    @Test
    void initToleratesAMissingConfigurationList() {
        nlpProperties.setSynonymMarkers(null);

        assertThatCode(this::initialised).doesNotThrowAnyException();
        assertThat(initialised().isSynonymMarker("zztermed")).isFalse();
    }
}
