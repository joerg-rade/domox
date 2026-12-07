package domox.dom.crc.service;

import domox.dom.crc.model.ClassType;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Guardrail for {@link PatternCatalogue} — the analysis-pattern catalogue (P10 / P11).
 *
 * <p>It pins three things: that the <em>shipped</em> catalogue parses at all (a malformed resource
 * would stop the application at start-up), that each pattern carries the keys the appliers read, and
 * that the mechanical/judgement split is what the passes assume — P11 is mechanical (so
 * {@code SkillNormalisation} runs it), P10 is a judgement (so the agent does).</p>
 *
 * <p>The pure parser is tested on plain text, so a future catalogue format change fails here rather
 * than at boot.</p>
 */
class PatternCatalogueTest {

    /** The shipped catalogue — constructed the way the application constructs it (from the classpath). */
    private final PatternCatalogue catalogue = new PatternCatalogue();

    // --- the parser ---

    @Test
    void parse_readsThePropertiesBlock() {
        // given
        final String markdown = "# title\n\nprose\n\n```properties\nfoo.root = Foo\nfoo.mechanical = true\n```\n";

        // when
        final Properties properties = PatternCatalogue.parse(markdown);

        // then
        assertThat(properties.getProperty("foo.root")).isEqualTo("Foo");
        assertThat(properties.getProperty("foo.mechanical")).isEqualTo("true");
    }

    @Test
    void parse_ignoresAPropertiesLineInsideTheProse() {
        // given — a line that looks like a key but sits outside the fenced block
        final String markdown = "not.a.key = nope\n\n```properties\nreal = yes\n```\n";

        // when
        final Properties properties = PatternCatalogue.parse(markdown);

        // then
        assertThat(properties.getProperty("not.a.key")).isNull();
        assertThat(properties.getProperty("real")).isEqualTo("yes");
    }

    @Test
    void parse_withoutAPropertiesBlock_throws() {
        assertThatThrownBy(() -> PatternCatalogue.parse("# no block here\n\njust prose\n"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no ```properties block");
    }

    // --- the shipped catalogue ---

    @Test
    void theShippedCatalogue_parses() {
        // when / then — a missing or malformed resource fails here, not at boot
        assertThat(catalogue.patterns())
                .containsExactlyInAnyOrder(PatternCatalogue.SERVICE_TYPE, PatternCatalogue.PET_STATE,
                        PatternCatalogue.PRODUCT_TYPE, PatternCatalogue.PRODUCT_STATE);
    }

    @Test
    void serviceType_isMechanical_withTheExpectedShape() {
        // when / then — the mechanical pattern SkillNormalisation applies itself
        assertThat(catalogue.isMechanical(PatternCatalogue.SERVICE_TYPE)).isTrue();
        assertThat(catalogue.root(PatternCatalogue.SERVICE_TYPE)).isEqualTo("ServiceType");
        assertThat(catalogue.archetype(PatternCatalogue.SERVICE_TYPE)).isEqualTo(ClassType.DESCRIPTION);
        assertThat(catalogue.headNouns(PatternCatalogue.SERVICE_TYPE)).containsExactly("service");
        assertThat(catalogue.base(PatternCatalogue.SERVICE_TYPE)).isEqualTo("Service");
        assertThat(catalogue.reason(PatternCatalogue.SERVICE_TYPE)).isNotBlank();
    }

    @Test
    void petState_isAJudgement_withHostAndAssociation() {
        // when / then — the judgement pattern the agent applies over MCP
        assertThat(catalogue.isMechanical(PatternCatalogue.PET_STATE)).isFalse();
        assertThat(catalogue.root(PatternCatalogue.PET_STATE)).isEqualTo("PetState");
        assertThat(catalogue.archetype(PatternCatalogue.PET_STATE)).isEqualTo(ClassType.MOMENT_INTERVAL);
        assertThat(catalogue.host(PatternCatalogue.PET_STATE)).isEqualTo("Pet");
        assertThat(catalogue.association(PatternCatalogue.PET_STATE)).isEqualTo("Pet has PetState");
        assertThat(catalogue.reason(PatternCatalogue.PET_STATE)).isNotBlank();
    }

    @Test
    void productType_isMechanical_withTheExpectedShape() {
        // when / then — P12, the mechanical product pattern SkillNormalisation applies itself
        assertThat(catalogue.isMechanical(PatternCatalogue.PRODUCT_TYPE)).isTrue();
        assertThat(catalogue.root(PatternCatalogue.PRODUCT_TYPE)).isEqualTo("ProductType");
        assertThat(catalogue.archetype(PatternCatalogue.PRODUCT_TYPE)).isEqualTo(ClassType.DESCRIPTION);
        assertThat(catalogue.headNouns(PatternCatalogue.PRODUCT_TYPE)).containsExactly("product");
        assertThat(catalogue.base(PatternCatalogue.PRODUCT_TYPE)).isEqualTo("Product");
        assertThat(catalogue.reason(PatternCatalogue.PRODUCT_TYPE)).isNotBlank();
    }

    @Test
    void productState_isAJudgement_withHostAndAssociation() {
        // when / then — P13, the judgement product pattern the agent applies over MCP
        assertThat(catalogue.isMechanical(PatternCatalogue.PRODUCT_STATE)).isFalse();
        assertThat(catalogue.root(PatternCatalogue.PRODUCT_STATE)).isEqualTo("ProductState");
        assertThat(catalogue.archetype(PatternCatalogue.PRODUCT_STATE)).isEqualTo(ClassType.MOMENT_INTERVAL);
        assertThat(catalogue.host(PatternCatalogue.PRODUCT_STATE)).isEqualTo("Product");
        assertThat(catalogue.association(PatternCatalogue.PRODUCT_STATE)).isEqualTo("Product has ProductState");
        assertThat(catalogue.reason(PatternCatalogue.PRODUCT_STATE)).isNotBlank();
    }

    @Test
    void mechanicalPatterns_listsOnlyTheRuleDecidableOnes() {
        // when / then — P11 and P12 are mechanical, P10 and P13 are not (sorted by name)
        assertThat(catalogue.mechanicalPatterns())
                .containsExactly(PatternCatalogue.PRODUCT_TYPE, PatternCatalogue.SERVICE_TYPE);
    }

    // --- the failure modes ---

    @Test
    void anUnknownPattern_throws() {
        assertThatThrownBy(() -> catalogue.root("not-a-pattern"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not-a-pattern.root");
    }
}
