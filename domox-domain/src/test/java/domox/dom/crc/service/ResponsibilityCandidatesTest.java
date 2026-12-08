package domox.dom.crc.service;

import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ResponsibilityCdd;
import domox.dom.crc.model.ResponsibilityParameter;
import domox.dom.crc.repository.ResponsibilityCddRepository;
import domox.dom.rules.NlpProperties;
import domox.dom.rules.RuleMatch;
import org.apache.causeway.applib.services.factory.FactoryService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link ResponsibilityCandidates} — the operation's parameter list
 * ({@link ResponsibilityCandidates#addParameter}) and its UML return type
 * ({@link ResponsibilityCandidates#outputTypeFor}, the FIX-3b verb→return-type mapping).
 *
 * <p>Phase 2 runs over the same matches more than once (per document, and again after a re-analysis),
 * and {@code findOrCreate} returns the <em>existing</em> operation, so appending blindly would
 * duplicate every parameter on every pass. These cases pin that idempotence.</p>
 */
@ExtendWith(MockitoExtension.class)
class ResponsibilityCandidatesTest {

    @Mock
    private RepositoryService repositoryService;

    @Mock
    private FactoryService factoryService;

    @Mock
    private ResponsibilityCddRepository responsibilityCddRepository;

    @Mock
    private NlpProperties nlpProperties;

    private ResponsibilityCandidates classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new ResponsibilityCandidates(
                repositoryService, factoryService, responsibilityCddRepository, nlpProperties);
    }

    @Test
    void addsTheParameterToTheOperationAndPersistsIt() {
        // given
        when(factoryService.detachedEntity(ResponsibilityParameter.class))
                .thenAnswer(invocation -> new ResponsibilityParameter());
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");

        // when
        final ResponsibilityParameter parameter = classUnderTest.addParameter(browse, "pet", "Pet");

        // then
        assertThat(parameter.getCandidateName()).isEqualTo("pet");
        assertThat(parameter.getType()).isEqualTo("Pet");
        assertThat(parameter.responsibilityCdd).isSameAs(browse);
        assertThat(browse.inputTypeList).containsExactly(parameter);
        verify(repositoryService).persist(parameter);
    }

    /** A re-run must not add a second parameter of the same name. */
    @Test
    void doesNotAddTheSameParameterTwice() {
        // given — the operation already carries "pet"
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");
        final ResponsibilityParameter existing = new ResponsibilityParameter("pet", "Pet");
        browse.inputTypeList.add(existing);

        // when
        final ResponsibilityParameter parameter = classUnderTest.addParameter(browse, "pet", "Pet");

        // then
        assertThat(parameter).isSameAs(existing);
        assertThat(browse.inputTypeList).hasSize(1);
        verify(factoryService, never()).detachedEntity(any());
    }

    /**
     * The parser emits the same noun both capitalised and not ({@code Product} / {@code product}), so
     * the same object must not reach the parameter list twice under two spellings.
     */
    @Test
    void doesNotAddTheSameParameterTwiceInADifferentCase() {
        // given — the operation already carries "Product"
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");
        final ResponsibilityParameter existing = new ResponsibilityParameter("Product", "Product");
        browse.inputTypeList.add(existing);

        // when — a later match states the same noun lower-cased
        final ResponsibilityParameter parameter = classUnderTest.addParameter(browse, "product", "Product");

        // then
        assertThat(parameter).isSameAs(existing);
        assertThat(browse.inputTypeList).hasSize(1);
        verify(factoryService, never()).detachedEntity(any());
    }

    @Test
    void ignoresANullOperationOrANullName() {
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");

        assertThat(classUnderTest.addParameter(null, "pet", "Pet")).isNull();
        assertThat(classUnderTest.addParameter(browse, null, "Pet")).isNull();
        assertThat(browse.inputTypeList).isEmpty();
    }

    // ============ the verb→return-type mapping (FIX-3b, UML_GAP_FIX_PLAN.md §13.2) ============

    /** An output/notify verb returns something to read. */
    @Test
    void anOutputVerbReturnsString() {
        // given
        when(nlpProperties.getSystemOutputVerbs()).thenReturn(List.of("display", "show", "browse"));

        // when / then
        assertThat(classUnderTest.outputTypeFor("browse", null)).isEqualTo("String");
        assertThat(classUnderTest.outputTypeFor("Show", null)).isEqualTo("String");
    }

    /** A receive verb returns the class it receives — the class the operation is attached to. */
    @Test
    void aReceiveVerbReturnsTheReceivedClass() {
        // given
        final ClassCdd payment = new ClassCdd();
        payment.setCandidateName("Payment");
        when(nlpProperties.getReceiveVerbs()).thenReturn(List.of("receive", "obtain"));

        // when / then
        assertThat(classUnderTest.outputTypeFor("receive", payment)).isEqualTo("Payment");
    }

    /** A receive verb on an orphan operation has no received class to name. */
    @Test
    void aReceiveVerbWithoutAnOwnerHasNoReturnType() {
        // given
        when(nlpProperties.getReceiveVerbs()).thenReturn(List.of("receive"));

        // when / then
        assertThat(classUnderTest.outputTypeFor("receive", null)).isNull();
    }

    /** Every other verb renders no return type — deliberately not "void". */
    @Test
    void anyOtherVerbHasNoReturnType() {
        // given
        when(nlpProperties.getSystemOutputVerbs()).thenReturn(List.of("show"));
        when(nlpProperties.getReceiveVerbs()).thenReturn(List.of("receive"));

        // when / then
        assertThat(classUnderTest.outputTypeFor("process", new ClassCdd())).isNull();
        assertThat(classUnderTest.outputTypeFor(null, new ClassCdd())).isNull();
    }

    /**
     * The regression that aborted a corpus load: {@link #anyOtherVerbHasNoReturnType()} is the
     * common case, and the {@code outputtype} column is {@code NOT NULL}, so {@code create} must not
     * store the mapping's {@code null} answer — doing so failed the <em>whole</em> analysis phase with
     * {@code null value in column "outputtype" of relation "responsibilitycdd" violates not-null
     * constraint} at the first plain-verb operation ({@code groom}).
     */
    @Test
    void createStoresAStorableReturnTypeForAPlainVerb() {
        // given — "groom" is neither a receive verb nor an output verb
        when(nlpProperties.getReceiveVerbs()).thenReturn(List.of("receive"));
        when(nlpProperties.getSystemOutputVerbs()).thenReturn(List.of("show"));
        when(factoryService.detachedEntity(ResponsibilityCdd.class))
                .thenAnswer(invocation -> new ResponsibilityCdd());

        // when
        final ResponsibilityCdd groom = classUnderTest.create("groom", null, null);

        // then — nothing null reaches the NOT NULL column, and the rendering is unchanged
        assertThat(storedOutputType(groom)).isNotBlank();
        assertThat(groom.toPlantUmlString()).isEqualTo("groom()");
    }

    // ============ the listing, the lookups and the delegating overloads ============

    @Test
    void listAll_ordersByRuleMatchCountDescending() {
        // given — the operation with more rule matches is the one a reviewer should see first
        final ResponsibilityCdd quiet = new ResponsibilityCdd("browse", List.of(), "void");
        final ResponsibilityCdd busy = new ResponsibilityCdd("groom", List.of(), "void");
        busy.setRuleMatches(List.of(new RuleMatch(), new RuleMatch()));
        when(repositoryService.allInstances(ResponsibilityCdd.class)).thenReturn(List.of(quiet, busy));

        // when / then
        assertThat(classUnderTest.listAll()).containsExactly(busy, quiet);
    }

    @Test
    void findByCandidateName_delegatesToTheRepository() {
        // given
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");
        when(responsibilityCddRepository.findByCandidateName("browse")).thenReturn(browse);

        // when / then
        assertThat(classUnderTest.findByCandidateName("browse")).isSameAs(browse);
    }

    @Test
    void findByCandidateNameScopedToAModel_usesTheModelScopedLookup() {
        // given
        final DomainModel model = new DomainModel();
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");
        when(responsibilityCddRepository.findByCandidateNameAndDomainModel("browse", model))
                .thenReturn(browse);

        // when / then
        assertThat(classUnderTest.findByCandidateName("browse", model)).isSameAs(browse);
    }

    /** Without a model there is nothing to scope to, so the plain lookup is used. */
    @Test
    void findByCandidateNameScopedToAModel_fallsBackToThePlainLookup() {
        // given
        final ResponsibilityCdd browse = new ResponsibilityCdd("browse", List.of(), "void");
        when(responsibilityCddRepository.findByCandidateName("browse")).thenReturn(browse);

        // when / then
        assertThat(classUnderTest.findByCandidateName("browse", null)).isSameAs(browse);
    }

    /** Every shorter {@code create} form is the full one with the evidence it does not have omitted. */
    @Test
    void theShorterCreateFormsDelegateToTheFullOne() {
        // given
        when(factoryService.detachedEntity(ResponsibilityCdd.class))
                .thenAnswer(invocation -> new ResponsibilityCdd());
        final DomainModel model = new DomainModel();

        // when
        final ResponsibilityCdd unattached = classUnderTest.create("browse");
        final ResponsibilityCdd owned = classUnderTest.create("groom", model);

        // then — the model-scoped form joins the model's own operation list
        assertThat(unattached.getCandidateName()).isEqualTo("browse");
        assertThat(owned.domainModel).isSameAs(model);
        assertThat(model.responsibilityList).containsExactly(owned);
    }

    /** A re-run must return the existing operation, never a second one of the same name. */
    @Test
    void findOrCreate_returnsTheExistingOperationRatherThanCreatingAnother() {
        // given — "browse" is already in the model
        final ResponsibilityCdd existing = new ResponsibilityCdd("browse", List.of(), "void");
        when(responsibilityCddRepository.findByCandidateName("browse")).thenReturn(existing);

        // when / then
        assertThat(classUnderTest.findOrCreate("browse", null, null, null)).isSameAs(existing);
        verify(factoryService, never()).detachedEntity(any());
    }

    @Test
    void theShorterFindOrCreateFormsDelegateToTheFullOne() {
        // given
        when(factoryService.detachedEntity(ResponsibilityCdd.class))
                .thenAnswer(invocation -> new ResponsibilityCdd());
        final DomainModel model = new DomainModel();

        // when
        final ResponsibilityCdd unattached = classUnderTest.findOrCreate("browse");
        final ResponsibilityCdd owned = classUnderTest.findOrCreate("groom", model);
        final ResponsibilityCdd ownedWithoutOwner = classUnderTest.findOrCreate("feed", null, model);

        // then
        assertThat(unattached.getCandidateName()).isEqualTo("browse");
        assertThat(model.responsibilityList).containsExactly(owned, ownedWithoutOwner);
    }

    /**
     * An unbound catalogue (which is what a unit test without configuration has) means "no match" —
     * not a {@link NullPointerException} out of the verb lookup.
     */
    @Test
    void anUnboundCatalogueIsTreatedAsNoMatch() {
        // given
        when(nlpProperties.getReceiveVerbs()).thenReturn(null);
        when(nlpProperties.getSystemOutputVerbs()).thenReturn(null);

        // when / then
        assertThat(classUnderTest.outputTypeFor("browse", null)).isNull();
    }

    /** Reads the write-only {@code outputType} field — there is no {@code getOutputType()}. */
    private static String storedOutputType(final ResponsibilityCdd operation) {
        try {
            final Field field = ResponsibilityCdd.class.getDeclaredField("outputType");
            field.setAccessible(true);
            return (String) field.get(operation);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("cannot read outputType", e);
        }
    }

    /** The mapping reaches the operation `create` builds, and thus the PlantUML rendering. */
    @Test
    void createSetsTheReturnTypeFromTheVerb() {
        // given
        when(nlpProperties.getSystemOutputVerbs()).thenReturn(List.of("browse"));
        when(factoryService.detachedEntity(ResponsibilityCdd.class))
                .thenAnswer(invocation -> new ResponsibilityCdd());

        // when
        final ResponsibilityCdd browse = classUnderTest.create("browse", null, null);

        // then — the non-void return type reaches the rendered operation line (there is no
        // getOutputType(): the field is write-only, and the UML rendering is the contract)
        assertThat(browse.toPlantUmlString()).isEqualTo("browse(): String");
    }

    /**
     * FIX-3d ({@code UML_GAP_FIX_PLAN.md} §13.8) splits the two classes apart: the operation is
     * <em>owned</em> by the actor, while a receive verb is <em>typed</em> by the object it receives —
     * {@code "the customer receives the payment"} is {@code Customer.receive(): Payment}, not
     * {@code Customer.receive(): Customer}.
     */
    @Test
    void createAttachesTheOperationToTheOwnerButTypesItFromTheReceivedClass() {
        // given
        final ClassCdd customer = new ClassCdd();
        customer.setCandidateName("Customer");
        final ClassCdd payment = new ClassCdd();
        payment.setCandidateName("Payment");
        when(nlpProperties.getReceiveVerbs()).thenReturn(List.of("receive"));
        when(factoryService.detachedEntity(ResponsibilityCdd.class))
                .thenAnswer(invocation -> new ResponsibilityCdd());

        // when
        final ResponsibilityCdd receive = classUnderTest.create("receive", customer, payment, null);

        // then
        assertThat(receive.classCdd).isSameAs(customer);
        assertThat(customer.responsibilityList).containsExactly(receive);
        assertThat(receive.toPlantUmlString()).isEqualTo("receive(): Payment");
    }
}
