package domox.dom.fixtures;

import domox.dom.requirements.CorpusIngestion;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link LoadSampleFileFixture} — it is a thin fixture script whose only behaviour
 * is to delegate the corpus load to {@link CorpusIngestion#loadSampleFiles()}.
 */
class LoadSampleFileFixtureTest {

    /** Exposes the protected {@code execute} hook so the fixture can be driven directly. */
    static class ProbeFixture extends LoadSampleFileFixture {
        void run(final ExecutionContext context) {
            execute(context);
        }
    }

    @Test
    void executeDelegatesTheLoadToCorpusIngestion() throws Exception {
        final CorpusIngestion ingestion = mock(CorpusIngestion.class);
        when(ingestion.loadSampleFiles()).thenReturn(2);

        final ProbeFixture fixture = new ProbeFixture();
        fixture.setFriendlyName("probe");
        final Field field = LoadSampleFileFixture.class.getDeclaredField("corpusIngestion");
        field.setAccessible(true);
        field.set(fixture, ingestion);

        fixture.run(null);

        verify(ingestion).loadSampleFiles();
    }
}
