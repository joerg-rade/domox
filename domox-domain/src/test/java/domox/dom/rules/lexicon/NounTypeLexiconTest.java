package domox.dom.rules.lexicon;

import domox.dom.nlp.vocab.BasicAttributeVocabulary;
import domox.dom.rules.NlpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit guardrail for {@link NounTypeLexicon} — the structured noun-to-{@link NounType} taxonomy
 * loaded from {@code domox.nlp.noun-types.*}: each configured list lands in its own category, the
 * lookup is case-insensitive, and the lexicon can be extended programmatically.
 *
 * <p>The lemmas are deliberately non-words: the lexicon registers them into the <em>static</em>
 * {@code NounTypeVocabulary} (and, for generic attributes, {@code BasicAttributeVocabulary}), which
 * other tests in the same JVM share.</p>
 */
class NounTypeLexiconTest {

    private NlpProperties nlpProperties;

    @BeforeEach
    void setUp() {
        nlpProperties = new NlpProperties();
        nlpProperties.setBasicAttributes(List.of("zzcolour"));
        nlpProperties.setNounTypeGenericAttributes(List.of("zzweight"));
        nlpProperties.setNounTypeRoleNouns(List.of("zzcustomer"));
        nlpProperties.setNounTypeDomainEntities(List.of("zzorder"));
        nlpProperties.setNounTypeAbstractConcepts(List.of("zzloyalty"));
        nlpProperties.setNounTypeLocations(List.of("zzwarehouse"));
        nlpProperties.setNounTypeTemporals(List.of("zzdeadline"));
        nlpProperties.setNounTypeCollections(List.of("zzcatalogue"));
    }

    private NounTypeLexicon initialised() {
        final NounTypeLexicon lexicon = new NounTypeLexicon(nlpProperties);
        lexicon.init();
        return lexicon;
    }

    @Test
    void initMapsEveryConfiguredLemmaToItsNounType() {
        final NounTypeLexicon lexicon = initialised();

        assertThat(lexicon.classify("zzcolour")).isEqualTo(NounType.GENERIC_ATTRIBUTE);
        assertThat(lexicon.classify("zzweight")).isEqualTo(NounType.GENERIC_ATTRIBUTE);
        assertThat(lexicon.classify("zzcustomer")).isEqualTo(NounType.ROLE_NOUN);
        assertThat(lexicon.classify("zzorder")).isEqualTo(NounType.DOMAIN_ENTITY);
        assertThat(lexicon.classify("zzloyalty")).isEqualTo(NounType.ABSTRACT_CONCEPT);
        assertThat(lexicon.classify("zzwarehouse")).isEqualTo(NounType.LOCATION);
        assertThat(lexicon.classify("zzdeadline")).isEqualTo(NounType.TEMPORAL);
        assertThat(lexicon.classify("zzcatalogue")).isEqualTo(NounType.COLLECTION);
    }

    @Test
    void classifyIsCaseInsensitiveAndReturnsNullForAnUnknownOrNullLemma() {
        final NounTypeLexicon lexicon = initialised();

        assertThat(lexicon.classify("ZZCUSTOMER")).isEqualTo(NounType.ROLE_NOUN);
        assertThat(lexicon.classify("zzunknown")).isNull();
        assertThat(lexicon.classify(null)).isNull();
    }

    @Test
    void theLexiconViewCarriesEveryEntry() {
        final NounTypeLexicon lexicon = initialised();

        assertThat(lexicon.getLexicon())
                .hasSize(8)
                .containsEntry("zzorder", NounType.DOMAIN_ENTITY);
    }

    @Test
    void addExtendsTheLexiconAndRejectsNullAndDuplicates() {
        final NounTypeLexicon lexicon = initialised();

        assertThat(lexicon.add("zzinvoice", NounType.DOMAIN_ENTITY)).isTrue();
        assertThat(lexicon.classify("ZZINVOICE")).isEqualTo(NounType.DOMAIN_ENTITY);
        assertThat(lexicon.add("zzinvoice", NounType.DOMAIN_ENTITY)).isFalse();

        assertThat(lexicon.add(null, NounType.DOMAIN_ENTITY)).isFalse();
        assertThat(lexicon.add("zzsomething", null)).isFalse();
    }

    /**
     * A generic attribute is additionally registered into the <em>static</em>
     * {@link BasicAttributeVocabulary} — the flat vocabulary the TDR rules ask at runtime — while
     * the structured categories only live in the lexicon.
     */
    @Test
    void addRegistersAGenericAttributeInTheFlatBasicAttributeVocabulary() {
        final NounTypeLexicon lexicon = initialised();

        assertThat(lexicon.add("zzhue", NounType.GENERIC_ATTRIBUTE)).isTrue();

        assertThat(BasicAttributeVocabulary.contains("zzhue")).isTrue();
        assertThat(lexicon.classify("zzhue")).isEqualTo(NounType.GENERIC_ATTRIBUTE);
    }

    @Test
    void initToleratesMissingConfigurationLists() {
        nlpProperties.setBasicAttributes(null);
        nlpProperties.setNounTypeGenericAttributes(null);
        nlpProperties.setNounTypeRoleNouns(null);
        nlpProperties.setNounTypeDomainEntities(null);
        nlpProperties.setNounTypeAbstractConcepts(null);
        nlpProperties.setNounTypeLocations(null);
        nlpProperties.setNounTypeTemporals(null);
        nlpProperties.setNounTypeCollections(null);

        assertThatCode(this::initialised).doesNotThrowAnyException();
        assertThat(initialised().getLexicon()).isEmpty();
    }
}
