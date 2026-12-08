package domox.dom.rules.catalog;

import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link ActionCatalog} — the "non-domain verb" vocabulary that the action
 * rules consult: a verb configured in any of the ten {@link NlpProperties} verb lists is not a
 * domain action, and any other verb is.
 *
 * <p>Unlike the other catalogs this one keeps its set as an <em>instance</em> field, so the tests
 * do not need to reset any shared static registry.</p>
 */
class ActionCatalogTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        nlpProperties = new NlpProperties();
        nlpProperties.setAuxiliaryVerbs(List.of("zzhas"));
        nlpProperties.setModalVerbs(List.of("zzshall"));
        nlpProperties.setUserInputVerbs(List.of("zztypes"));
        nlpProperties.setSystemOutputVerbs(List.of("zzdisplays"));
        nlpProperties.setActionVerbs(List.of("zzcancel"));
        nlpProperties.setInputPastVerbs(List.of("zzentered"));
        nlpProperties.setOutputPastVerbs(List.of("zzshown"));
        nlpProperties.setReceiveVerbs(List.of("zzreceives"));
        nlpProperties.setControlFlowVerbs(List.of("zzif"));
        nlpProperties.setBlockedVerbs(List.of("zzmaybe"));
    }

    @Test
    void theConstructorLoadsEveryVerbListFromTheConfiguration() {
        final ActionCatalog catalog = new ActionCatalog(nlpProperties);

        assertThat(catalog.isDomainAction("zzhas")).isFalse();
        assertThat(catalog.isDomainAction("zzshall")).isFalse();
        assertThat(catalog.isDomainAction("zztypes")).isFalse();
        assertThat(catalog.isDomainAction("zzdisplays")).isFalse();
        assertThat(catalog.isDomainAction("zzcancel")).isFalse();
        assertThat(catalog.isDomainAction("zzentered")).isFalse();
        assertThat(catalog.isDomainAction("zzshown")).isFalse();
        assertThat(catalog.isDomainAction("zzreceives")).isFalse();
        assertThat(catalog.isDomainAction("zzif")).isFalse();
        assertThat(catalog.isDomainAction("zzmaybe")).isFalse();
    }

    @Test
    void anUnconfiguredVerbIsADomainActionAndTheTestIsCaseInsensitive() {
        final ActionCatalog catalog = new ActionCatalog(nlpProperties);

        assertThat(catalog.isDomainAction("zzapprove")).isTrue();
        assertThat(catalog.isDomainAction("ZZCANCEL")).isFalse();
        assertThat(catalog.isDomainAction("ZzMaybe")).isFalse();
    }

    @Test
    void theConstructorToleratesMissingVerbLists() {
        final NlpProperties empty = new NlpProperties();
        empty.setActionVerbs(null);
        empty.setBlockedVerbs(null);

        assertThatCode(() -> new ActionCatalog(empty)).doesNotThrowAnyException();
        assertThat(new ActionCatalog(empty).isDomainAction("zzcancel")).isTrue();
    }
}
