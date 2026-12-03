package domox.dom.crc.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The semantic-icon vocabulary a reviewer assigns to a class: its invariants, and the lookup the MCP
 * {@code assignIconToClass} tool resolves a reviewer's token through.
 *
 * <p>Three facts are load-bearing and are pinned here rather than left to the eye:</p>
 * <ul>
 *   <li>every {@link ClassIcon#faName} is <b>unique</b> (case-insensitively, tolerating the {@code fa-}
 *       prefix) — {@code of(String)} builds its map from them, and a duplicate would silently make one
 *       constant unreachable;</li>
 *   <li>every {@link ClassIcon#glyph} lies in the Unicode <b>Private Use Area</b> (U+E000–U+F8FF), which
 *       is where FontAwesome keeps its icons — a glyph outside it would be drawn as an unrelated
 *       character by the very font the diagram loads;</li>
 *   <li>{@link ClassIcon#glyphHex()} is the <b>4-digit lowercase</b> form the diagram payload carries, and
 *       it round-trips back to the constant's own glyph.</li>
 * </ul>
 */
class ClassIconTest {

    /** The Unicode Private Use Area FontAwesome's glyphs live in. */
    private static final char PUA_FIRST = '\uE000';
    private static final char PUA_LAST = '\uF8FF';

    /**
     * Every {@code faName} is unique once normalised — the key {@link ClassIcon#of(String)} builds its
     * lookup from.  A duplicate would leave one constant with no token that reaches it.
     */
    @Test
    void everyFontAwesomeNameIsUnique() {
        final List<String> names = Arrays.stream(ClassIcon.values())
                .map(icon -> icon.faName.toLowerCase(Locale.ROOT))
                .toList();

        assertThat(names).doesNotHaveDuplicates();
    }

    /** Every glyph is in the Private Use Area, so only the FontAwesome font can draw it. */
    @Test
    void everyGlyphLiesInThePrivateUseArea() {
        assertThat(ClassIcon.values()).isNotEmpty().allSatisfy(icon ->
                assertThat(icon.glyph)
                        .as("the glyph of %s is a FontAwesome codepoint", icon.faName)
                        .isBetween(PUA_FIRST, PUA_LAST));
    }

    /** Every icon states what it means — the line the assignment dropdown and a tooltip spell. */
    @Test
    void everyIconStatesItsMeaning() {
        assertThat(ClassIcon.values()).allSatisfy(icon ->
                assertThat(icon.meaning).isNotBlank());
    }

    /**
     * {@code glyphHex()} is the 4-digit lowercase hex codepoint the diagram payload carries, and it is
     * exactly the constant's own glyph — the two are read at opposite ends of the pipeline (the payload
     * is written here, the glyph is drawn in the browser), so they must not be able to disagree.
     */
    @Test
    void glyphHexIsTheLowercaseFourDigitCodepointOfTheGlyph() {
        for (final ClassIcon icon : ClassIcon.values()) {
            final String hex = icon.glyphHex();
            assertThat(hex).as("the hex codepoint of %s", icon.faName).matches("[0-9a-f]{4}");
            assertThat(Integer.parseInt(hex, 16)).as("the hex codepoint of %s", icon.faName)
                    .isEqualTo((int) icon.glyph);
        }
    }

    /** The one glyph the render fixture tags its box with — pinned so the fixture and the enum agree. */
    @Test
    void userTieIsTheGlyphTheRenderFixtureDraws() {
        assertThat(ClassIcon.USER_TIE.faName).isEqualTo("user-tie");
        assertThat(ClassIcon.USER_TIE.glyphHex()).isEqualTo("f508");
    }

    /**
     * The lookup tolerates what a reviewer (or an MCP client) may send: either case, surrounding
     * whitespace, and the leading {@code fa-} FontAwesome's CSS classes carry.
     */
    @Test
    void ofAcceptsTheNameCaseInsensitivelyAndWithTheFontAwesomePrefix() {
        assertThat(ClassIcon.of("user-tie")).isEqualTo(ClassIcon.USER_TIE);
        assertThat(ClassIcon.of("USER-TIE")).isEqualTo(ClassIcon.USER_TIE);
        assertThat(ClassIcon.of("  User-Tie  ")).isEqualTo(ClassIcon.USER_TIE);
        assertThat(ClassIcon.of("fa-user-tie")).isEqualTo(ClassIcon.USER_TIE);
    }

    /**
     * A blank or unknown token resolves to {@code null}, so a caller can treat "no icon" and
     * "unrecognised icon" alike — which is what lets the assignment tool reject a bad token rather than
     * persist a name nothing can draw.
     */
    @Test
    void ofResolvesAnAbsentOrUnknownNameToNull() {
        assertThat(ClassIcon.of(null)).isNull();
        assertThat(ClassIcon.of("")).isNull();
        assertThat(ClassIcon.of("   ")).isNull();
        assertThat(ClassIcon.of("fa-")).isNull();
        assertThat(ClassIcon.of("no-such-icon")).isNull();
    }

    /** Every constant is offered, in declaration order — the vocabulary the dropdown lists. */
    @Test
    void choicesOffersEveryConstantInDeclarationOrder() {
        assertThat(ClassIcon.choices()).containsExactly(ClassIcon.values());
    }
}
