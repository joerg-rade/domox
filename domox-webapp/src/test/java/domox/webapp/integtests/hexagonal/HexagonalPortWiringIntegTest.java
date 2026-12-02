package domox.webapp.integtests.hexagonal;

import static org.assertj.core.api.Assertions.assertThat;

import domox.adapter.diagram.KrokiDiagramAdapter;
import domox.adapter.layout.SfdpLayoutAdapter;
import domox.adapter.layout.SfdpProperties;
import domox.adapter.nlp.StanfordCoreNlpAdapter;
import domox.adapter.rdf.JenaRdfAdapter;
import domox.dom.crc.diagram.CandidateDiagrams;
import domox.dom.nlp.Sentences;
import domox.dom.requirements.CorpusIngestion;
import domox.dom.requirements.Corpora;
import domox.dom.requirements.OntologyDiagrams;
import domox.dom.requirements.Documents;
import domox.port.DiagramPort;
import domox.port.LayoutPort;
import domox.port.NlpPort;
import domox.port.RdfPort;
import domox.webapp.integtests.ApplicationIntegTestAbstract;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guards the hexagonal-architecture wiring: the webapp must provide Spring beans for the
 * domain-declared ports ({@link DiagramPort}, {@link NlpPort}, {@link RdfPort}, {@link LayoutPort}),
 * implemented by the adapter module.
 * <p>
 * Regression guard for the failure where the Spring context failed to boot with
 * "<em>Parameter 0 of constructor in {@link CandidateDiagrams} required a bean of type
 * {@code domox.port.DiagramPort} that could not be found</em>": once {@code domox-domain}
 * stopped depending on {@code domox-adapter}, the webapp had to declare that dependency
 * explicitly (it used to arrive transitively). Booting the full context here is the
 * real-world check — a missing or mis-wired port aborts the context before any test body runs.
 * <p>
 * <b>What this class cannot see.</b>  Autowiring a port proves it <em>resolves</em>, never that the
 * domain actually <em>calls</em> it — a bean nobody injects boots fine.  The sfdp {@link LayoutPort}
 * shipped complete, well-tested and injected nowhere with the whole context booting happily, so the
 * <em>used</em> half is guarded separately and offline by {@code scripts/check-port-wiring.py} (run by
 * {@code check.sh} and CI), which fails when no production class outside {@code domox.adapter}
 * references a {@code domox.port.*Port}.
 */
@Transactional
class HexagonalPortWiringIntegTest extends ApplicationIntegTestAbstract {

    @Autowired
    private DiagramPort diagramPort;

    @Autowired
    private NlpPort nlpPort;

    @Autowired
    private RdfPort rdfPort;

    @Autowired
    private LayoutPort layoutPort;

    @Autowired
    private SfdpProperties sfdpProperties;

    @Autowired
    private CandidateDiagrams candidateDiagrams;

    @Autowired
    private Documents documents;

    @Autowired
    private Sentences sentences;

    @Autowired
    private Corpora corpora;

    @Autowired
    private OntologyDiagrams ontologyDiagrams;

    @Autowired
    private CorpusIngestion corpusIngestion;

    @Test
    void diagramPort_isWiredToKrokiDiagramAdapter() {
        // the domain port must resolve to the adapter implementation, not be absent
        assertThat(diagramPort).isInstanceOf(KrokiDiagramAdapter.class);
    }

    @Test
    void nlpPort_isWiredToStanfordCoreNlpAdapter() {
        assertThat(nlpPort).isInstanceOf(StanfordCoreNlpAdapter.class);
    }

    @Test
    void rdfPort_isWiredToJenaRdfAdapter() {
        // proves the adapter module's @Component is component-scanned (DomainModule scans `domox`)
        assertThat(rdfPort).isInstanceOf(JenaRdfAdapter.class);
    }

    @Test
    void layoutPort_isWiredToSfdpLayoutAdapter() {
        // the fourth port: the assembled diagrams' box positions come from Graphviz `sfdp` through
        // this port.  It resolves here, but "resolves" is not "used" — see check-port-wiring.py,
        // which fails when no production class outside domox.adapter calls a port.
        assertThat(layoutPort).isInstanceOf(SfdpLayoutAdapter.class);
    }

    @Test
    void layoutProperties_bindTheEngineBinaryFromApplicationYml() {
        // settles "does domox.layout.* actually bind at runtime?": the property decides which engine
        // the port runs, and a blank value here would leave every diagram on the grid fallback with
        // no error anywhere.
        assertThat(sfdpProperties.getBinary()).isEqualTo("sfdp");
    }

    @Test
    void domainServices_dependingOnPorts_areManagedBeans() {
        // CorpusIngestion (NlpPort) and OntologyDiagrams (RdfPort) are the domain services that
        // inject the ports; if the wiring is broken the context would fail before these assertions.
        assertThat(candidateDiagrams).isNotNull();
        assertThat(documents).isNotNull();
        assertThat(sentences).isNotNull();
        assertThat(corpora).isNotNull();
        assertThat(ontologyDiagrams).isNotNull();
        assertThat(corpusIngestion).isNotNull();
    }

    }
