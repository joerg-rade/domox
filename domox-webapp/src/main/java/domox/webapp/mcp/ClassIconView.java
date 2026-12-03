package domox.webapp.mcp;

/**
 * One entry of the semantic-icon vocabulary ({@code ClassIcon}), as the icon-assignment pass sees it.
 *
 * @param faName   the FontAwesome name a reviewer assigns (e.g. {@code "user-tie"}) — the vocabulary
 *                 token, matched case-insensitively and tolerating a leading {@code fa-}
 * @param glyphHex the glyph's lowercase hex codepoint (e.g. {@code "f508"}) — what the D3 diagram
 *                 actually draws, carried in the payload as a hex string so the JSON stays ASCII-clean
 * @param meaning  a one-line statement of what the icon means, so a client can choose without guessing
 */
public record ClassIconView(
        String faName,
        String glyphHex,
        String meaning) {
}
