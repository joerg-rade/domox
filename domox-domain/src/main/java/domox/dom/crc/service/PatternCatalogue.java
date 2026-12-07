package domox.dom.crc.service;

import domox.DomainModule;
import domox.dom.crc.model.ClassType;
import jakarta.annotation.Priority;
import jakarta.inject.Named;
import org.apache.causeway.applib.annotation.DomainService;
import org.apache.causeway.applib.annotation.PriorityPrecedence;
import org.apache.causeway.applib.annotation.Programmatic;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * The <b>analysis-pattern catalogue</b>: the machine-readable description of the normalisation
 * patterns P10–P13, read from one Markdown resource and handed to the two things that apply
 * them — {@link SkillNormalisation} (the mechanical half, Phase 2e) and {@code ModelAuthoringMcpTools}
 * (the judgement half, over MCP).
 *
 * <p><b>Why a resource and not constants.</b>  A pattern is described in prose and applied in code,
 * and the two drift the moment they are separate: the catalogue is the single file both read, so the
 * guidance an agent is given and the rule the pass runs cannot disagree.  The prose is for the reader,
 * the fenced {@code ```properties} block is for the code — one file, one source of truth.</p>
 *
 * <p><b>Why the domain owns it.</b>  {@code SkillNormalisation} is a domain service and a domain
 * module cannot read a resource that lives in the webapp, so the catalogue ships in
 * {@code domox-domain/src/main/resources}.  The webapp still serves it over MCP (as
 * {@code domox://skills/pattern-catalogue}), because a dependency's classpath resource is on the
 * webapp's classpath too.</p>
 *
 * <p><b>Fail-fast, not defaulted.</b>  A missing or malformed catalogue stops the application at
 * start-up rather than silently normalising nothing — an absent rule would look like a model that
 * needed no change.</p>
 *
 * <p>Pure parsing ({@link #parse(String)}) is static so it can be tested on plain text without a
 * Spring context; the queries are instance methods so the file is read once.</p>
 */
@DomainService
@Named(DomainModule.NAMESPACE + ".PatternCatalogue")
@Priority(PriorityPrecedence.EARLY)
public class PatternCatalogue {

    /** The classpath location of the catalogue — the one place the path is written. */
    public static final String RESOURCE = "domox/patterns/pattern-catalogue.md";

    /** The P11 pattern: a kind of service is a {@code Description}, not a subclass. */
    public static final String SERVICE_TYPE = "service-type";

    /** The P10 pattern: a {@code Pet}'s state is an {@code Observation} of the pet, not a subtype. */
    public static final String PET_STATE = "pet-state";

    /** The P12 pattern: a kind of product is a {@code Description}, not a subclass. */
    public static final String PRODUCT_TYPE = "product-type";

    /** The P13 pattern: a {@code Product}'s qualifier is an {@code Observation} of the product, not a subtype. */
    public static final String PRODUCT_STATE = "product-state";

    /** Every pattern the catalogue describes. */
    private static final Set<String> PATTERNS =
            Set.of(SERVICE_TYPE, PET_STATE, PRODUCT_TYPE, PRODUCT_STATE);

    private static final String ROOT = "root";
    private static final String ARCHETYPE = "archetype";
    private static final String MECHANICAL = "mechanical";
    private static final String HEAD_NOUNS = "head-nouns";
    private static final String BASE = "base";
    private static final String HOST = "host";
    private static final String ASSOCIATION = "association";
    private static final String REASON = "reason";

    private final Properties properties;

    public PatternCatalogue() {
        this.properties = load();
    }

    // ------------------------------------------------------------------
    // the queries the appliers read
    // ------------------------------------------------------------------

    /** Every pattern the catalogue describes, in no particular order. */
    @Programmatic
    public Set<String> patterns() {
        return PATTERNS;
    }

    /**
     * The patterns {@link SkillNormalisation} applies itself — those whose {@code mechanical} flag is
     * {@code true}, sorted so a run's order is stable.  The rest are the agent's, over MCP.
     */
    @Programmatic
    public List<String> mechanicalPatterns() {
        return PATTERNS.stream().filter(this::isMechanical).sorted().toList();
    }

    /** The candidate name of the abstraction class the pattern declares — {@code ServiceType}. */
    @Programmatic
    public String root(final String pattern) {
        return required(pattern, ROOT);
    }

    /** The Coad archetype the declared root is classified as. */
    @Programmatic
    public ClassType archetype(final String pattern) {
        final String value = required(pattern, ARCHETYPE);
        try {
            return ClassType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Pattern '" + pattern + "' names an unknown archetype '" + value + "'", e);
        }
    }

    /** Whether {@link SkillNormalisation} applies this pattern itself ({@code true}) or the agent does. */
    @Programmatic
    public boolean isMechanical(final String pattern) {
        return Boolean.parseBoolean(required(pattern, MECHANICAL).trim());
    }

    /** The head nouns that recognise a member of a mechanical pattern — {@code [service]}. */
    @Programmatic
    public List<String> headNouns(final String pattern) {
        return Arrays.stream(required(pattern, HEAD_NOUNS).split(","))
                .map(noun -> noun.trim().toLowerCase(Locale.ROOT))
                .filter(noun -> !noun.isEmpty())
                .toList();
    }

    /**
     * The base concept a mechanical pattern's members are kinds <em>of</em>, left un-re-parented —
     * {@code Service} for P11.  {@code null} when the pattern declares none.
     */
    @Programmatic
    public String base(final String pattern) {
        return optional(pattern, BASE);
    }

    /** The class a judgement pattern's root is linked to — {@code Pet} for P10.  {@code null} when none. */
    @Programmatic
    public String host(final String pattern) {
        return optional(pattern, HOST);
    }

    /** The label of the association that links a judgement pattern's root to its host.  {@code null} when none. */
    @Programmatic
    public String association(final String pattern) {
        return optional(pattern, ASSOCIATION);
    }

    /** Why the pattern exists, as the reason recorded on everything the pattern changes. */
    @Programmatic
    public String reason(final String pattern) {
        return required(pattern, REASON);
    }

    // ------------------------------------------------------------------
    // loading and parsing
    // ------------------------------------------------------------------

    /**
     * Parses the catalogue from its Markdown text: the body of the first {@code ```properties} fenced
     * block, read as a {@link Properties} document.  Pure and static, so it is testable on plain text.
     *
     * @throws IllegalStateException when the text carries no {@code ```properties} block
     */
    public static Properties parse(final String markdown) {
        final String[] lines = markdown.split("\n", -1);
        int start = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().equalsIgnoreCase("```properties")) {
                start = i + 1;
                break;
            }
        }
        if (start < 0) {
            throw new IllegalStateException(
                    RESOURCE + " has no ```properties block; the catalogue is unreadable");
        }
        final StringBuilder body = new StringBuilder();
        for (int i = start; i < lines.length; i++) {
            if (lines[i].trim().startsWith("```")) {
                break;
            }
            body.append(lines[i]).append('\n');
        }
        final Properties properties = new Properties();
        try {
            properties.load(new StringReader(body.toString()));
        } catch (IOException e) {
            throw new IllegalStateException("Could not parse the properties block of " + RESOURCE, e);
        }
        return properties;
    }

    private static Properties load() {
        try (InputStream in = PatternCatalogue.class.getResourceAsStream("/" + RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource " + RESOURCE);
            }
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + RESOURCE, e);
        }
    }

    private String required(final String pattern, final String key) {
        final String value = optional(pattern, key);
        if (value == null) {
            throw new IllegalStateException(
                    "pattern-catalogue.md has no '" + pattern + "." + key + "'");
        }
        return value;
    }

    private String optional(final String pattern, final String key) {
        return properties.getProperty(pattern + "." + key);
    }
}
