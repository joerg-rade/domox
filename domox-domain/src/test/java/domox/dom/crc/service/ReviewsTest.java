package domox.dom.crc.service;
import domox.dom.AbstractEntity;
import domox.dom.crc.model.AttributeCdd;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.Review;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.ReviewStatus;
import domox.dom.crc.repository.ReviewRepository;
import domox.dom.rules.RuleMatch;
import org.apache.causeway.applib.services.factory.FactoryService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.services.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.lang.reflect.Field;
import java.sql.Timestamp;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewsTest {

    private Reviews classUnderTest;

    @Mock
    RepositoryService mockRepositoryService;

    @Mock
    FactoryService mockFactoryService;

    @Mock
    ReviewRepository mockReviewRepository;

    @Mock
    UserService mockUserService;

    @BeforeEach
    public void setUp() {
        classUnderTest = new Reviews(
                mockRepositoryService,
                mockFactoryService,
                mockReviewRepository,
                mockUserService);
    }

    @Test
    void create_attachesReviewToCandidateWithUserAndTimestamp() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        when(mockUserService.currentUserNameElseNobody()).thenReturn("testUser");

        final Review review = new Review();
        when(mockFactoryService.detachedEntity(Review.class)).thenReturn(review);

        // when
        final Review result = classUnderTest.create(candidate);

        // then
        assertThat(result.getCandidate()).isEqualTo(candidate);
        assertThat(result.getUser()).isEqualTo("testUser");
        assertThat(result.getCreatedAt()).as("createdAt must be set").isNotNull();
        assertThat(result.getStatus()).as("status must be null on creation").isNull();
        verify(mockRepositoryService).persist(review);
        assertThat(candidate.getReviews()).as("candidate must contain the new review").hasSize(1);
        assertThat(candidate.getReviews().getFirst()).isEqualTo(review);
    }

    @Test
    void approve_setsStatusApprovedAndClearsRationale() {
        // given — a review left behind by an earlier rejection, so the stale code is present
        final Review review = new Review();
        review.setCreatedAt(Timestamp.valueOf("2026-01-01 00:00:00"));
        review.setStatus(ReviewStatus.REJECTED);
        review.setRationale(ReviewRationale.NOT_RELEVANT);

        // when
        final Review result = classUnderTest.approve(review);

        // then — APPROVED must not carry a rejection rationale (the review table's invariant)
        assertThat(result.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(result.getRationale()).as("rationale should be null after approval").isNull();
        assertThat(result.getUpdatedAt()).as("updatedAt must be set").isNotNull();
        verify(mockRepositoryService).persist(review);
    }

    @Test
    void reject_setsStatusRejectedWithRationale() {
        // given
        final Review review = new Review();
        review.setCreatedAt(Timestamp.valueOf("2026-01-01 00:00:00"));

        // when
        final Review result = classUnderTest.reject(review, ReviewRationale.DUPLICATE);

        // then
        assertThat(result.getStatus()).isEqualTo(ReviewStatus.REJECTED);
        assertThat(result.getRationale()).isEqualTo(ReviewRationale.DUPLICATE);
        assertThat(result.getUpdatedAt()).as("updatedAt must be set").isNotNull();
        verify(mockRepositoryService).persist(review);
    }

    @Test
    void resubmit_clearsStatusAndRationale() {
        // given
        final Review review = new Review();
        review.setCreatedAt(Timestamp.valueOf("2026-01-01 00:00:00"));
        review.setStatus(ReviewStatus.REJECTED);
        review.setRationale(ReviewRationale.NOT_RELEVANT);
        review.setUpdatedAt(Timestamp.valueOf("2026-01-02 00:00:00"));

        // when
        final Review result = classUnderTest.resubmit(review);

        // then
        assertThat(result.getStatus()).as("status must be cleared on resubmit").isNull();
        assertThat(result.getRationale()).as("rationale must be cleared on resubmit").isNull();
        assertThat(result.getUpdatedAt()).as("updatedAt must be updated").isNotNull();
        verify(mockRepositoryService).persist(review);
    }

    // --- Automated (LLM/MCP) review workflow ---

    @Test
    void findOrCreateReviewForAgent_createsReviewOwnedByAgentUser() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        final Review review = new Review();
        when(mockFactoryService.detachedEntity(Review.class)).thenReturn(review);

        // when
        final Review result = classUnderTest.findOrCreateReviewForAgent(candidate);

        // then
        assertThat(result.getCandidate()).isEqualTo(candidate);
        assertThat(result.getUser()).isEqualTo(Reviews.AGENT_USER);
        assertThat(result.getCreatedAt()).as("createdAt must be set").isNotNull();
        assertThat(result.getStatus()).as("status must be null on fresh agent review").isNull();
        verify(mockRepositoryService).persist(review);
        assertThat(candidate.getReviews()).as("candidate must contain the agent review").hasSize(1);
    }

    @Test
    void findOrCreateReviewForAgent_reusesExistingReview() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        final Review review = new Review();
        when(mockFactoryService.detachedEntity(Review.class)).thenReturn(review);

        // when
        final Review first = classUnderTest.findOrCreateReviewForAgent(candidate);
        final Review second = classUnderTest.findOrCreateReviewForAgent(candidate);

        // then
        assertThat(second).as("second call must reuse the same review").isEqualTo(first);
        assertThat(candidate.getReviews()).as("only one review row must be created").hasSize(1);
        verify(mockRepositoryService, times(1)).persist(review);
    }

    @Test
    void approveAsAgent_reusesExistingAgentReview() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        final Review review = new Review();
        review.setUser(Reviews.AGENT_USER);
        review.setCreatedAt(Timestamp.valueOf("2026-01-01 00:00:00"));
        candidate.getReviews().add(review);

        // when
        final Review result = classUnderTest.approveAsAgent(candidate, "real class: named by TDR10");

        // then
        assertThat(result.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(result.getUser()).isEqualTo(Reviews.AGENT_USER);
        assertThat(result.getUpdatedAt()).as("updatedAt must be set").isNotNull();
        assertThat(candidate.getRationale())
                .as("the reason for the change must be recorded on the candidate")
                .isEqualTo("real class: named by TDR10");
        verify(mockRepositoryService).persist(review);
        assertThat(candidate.getReviews()).as("no duplicate review row").hasSize(1);
    }

    @Test
    void approveAsAgent_createsReviewWhenMissing() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        final Review review = new Review();
        when(mockFactoryService.detachedEntity(Review.class)).thenReturn(review);

        // when
        final Review result = classUnderTest.approveAsAgent(candidate, "real class");

        // then
        assertThat(result.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(result.getUser()).isEqualTo(Reviews.AGENT_USER);
        assertThat(candidate.getReviews()).as("must create exactly one review").hasSize(1);
        assertThat(candidate.getRationale()).as("the reason must survive a freshly created review")
                .isEqualTo("real class");
        verify(mockRepositoryService, atLeastOnce()).persist(review);
    }

    @Test
    void rejectAsAgent_reusesExistingAgentReview() {
        // given
        final AttributeCdd candidate = new AttributeCdd("speed", "int");
        final Review review = new Review();
        review.setUser(Reviews.AGENT_USER);
        review.setCreatedAt(Timestamp.valueOf("2026-01-01 00:00:00"));
        candidate.getReviews().add(review);

        // when
        final Review result = classUnderTest.rejectAsAgent(candidate, ReviewRationale.DUPLICATE, "duplicate of approved Candidate 12");

        // then
        assertThat(result.getStatus()).isEqualTo(ReviewStatus.REJECTED);
        assertThat(result.getRationale()).isEqualTo(ReviewRationale.DUPLICATE);
        assertThat(result.getUser()).isEqualTo(Reviews.AGENT_USER);
        assertThat(result.getUpdatedAt()).as("updatedAt must be set").isNotNull();
        assertThat(candidate.getRationale()).as("the free-text reason must be recorded on the candidate")
                .isEqualTo("duplicate of approved Candidate 12");
        verify(mockRepositoryService).persist(review);
    }

    @Test
    void findByUniqueId_returnsNullForUnknownId() {
        // given
        when(mockRepositoryService.allInstances(any())).thenReturn(List.of());

        // when / then
        assertThat(classUnderTest.findByUniqueId(123L)).as("unknown id must yield null").isNull();
    }

    // --- Workflow: next-unprocessed candidate (type-restricted) ---

    @Test
    void nextUnprocessedOfType_restrictsToTheGivenType() {
        // given: a lower-priority ClassCdd and a higher-priority AttributeCdd; when restricted
        // to ClassCdd the AttributeCdd must be ignored even though it would win the ordering
        final ClassCdd processedClass = new ClassCdd("Customer", List.of(), List.of(), List.of());
        setId(processedClass, 5L);
        final ClassCdd unprocessedClass = new ClassCdd("Order", List.of(), List.of(), List.of());
        setId(unprocessedClass, 20L);
        final AttributeCdd highPriorityProperty = new AttributeCdd("total", "double");
        highPriorityProperty.setRuleMatches(List.of(new RuleMatch(), new RuleMatch(), new RuleMatch()));
        setId(highPriorityProperty, 30L);

        when(mockReviewRepository.findProcessedCandidateIds()).thenReturn(List.of(5L));
        when(mockRepositoryService.allInstances(any())).thenReturn(List.of());
        when(mockRepositoryService.allInstances(ClassCdd.class)).thenReturn(List.of(processedClass, unprocessedClass));
        when(mockRepositoryService.allInstances(AttributeCdd.class)).thenReturn(List.of(highPriorityProperty));

        // when
        final Candidate result = classUnderTest.nextUnprocessedOfType(ClassCdd.class);

        // then: must pick the next ClassCdd, not the higher-priority AttributeCdd
        assertThat(result).as("must choose the next ClassCdd, never a different type").isEqualTo(unprocessedClass);
    }

    @Test
    void nextUnprocessed_considersEveryCandidateType() {
        // given: a lower-priority ClassCdd and a higher-priority AttributeCdd
        final ClassCdd cls = new ClassCdd("Order", List.of(), List.of(), List.of());
        setId(cls, 20L);
        final AttributeCdd highPriorityProperty = new AttributeCdd("total", "double");
        highPriorityProperty.setRuleMatches(List.of(new RuleMatch(), new RuleMatch()));
        setId(highPriorityProperty, 30L);

        when(mockReviewRepository.findProcessedCandidateIds()).thenReturn(List.of());
        when(mockRepositoryService.allInstances(any())).thenReturn(List.of());
        when(mockRepositoryService.allInstances(ClassCdd.class)).thenReturn(List.of(cls));
        when(mockRepositoryService.allInstances(AttributeCdd.class)).thenReturn(List.of(highPriorityProperty));

        // when (no type restriction, as used by the MCP pipeline)
        final Candidate result = classUnderTest.nextUnprocessed();

        // then: higher rule-match count across types must win
        assertThat(result).as("unrestricted lookup must consider every type").isEqualTo(highPriorityProperty);
    }

    // --- listings, lookups and the duplicate signal ---

    @Test
    void listAll_returnsEveryReview() {
        // given
        final Review one = new Review();
        final Review two = new Review();
        when(mockRepositoryService.allInstances(Review.class)).thenReturn(List.of(one, two));

        // when / then
        assertThat(classUnderTest.listAll()).containsExactly(one, two);
    }

    @Test
    void findByCandidate_queriesTheCandidatesOwnReviewsById() {
        // given
        final ClassCdd candidate = new ClassCdd("Customer", List.of(), List.of(), List.of());
        setId(candidate, 7L);
        final Review review = new Review();
        when(mockReviewRepository.findByCandidateId(7L)).thenReturn(List.of(review));

        // when / then
        assertThat(classUnderTest.findByCandidate(candidate)).containsExactly(review);
    }

    @Test
    void choices0FindByCandidate_offersEveryCandidateType() {
        // given
        final Candidate candidate = new ClassCdd("Customer", List.of(), List.of(), List.of());
        when(mockRepositoryService.allInstances(Candidate.class)).thenReturn(List.of(candidate));

        // when / then
        assertThat(classUnderTest.choices0FindByCandidate()).containsExactly(candidate);
    }

    /**
     * {@code findByUniqueId} walks every candidate subclass (there is no base table), so it must
     * tolerate the {@code null} id a not-yet-persisted row carries and must not match it by accident.
     */
    @Test
    void findByUniqueId_returnsTheOnlyCandidateWithThatId() {
        // given — one unsaved row (no id) and one saved row
        final ClassCdd unsaved = new ClassCdd("Basket", List.of(), List.of(), List.of());
        final ClassCdd saved = new ClassCdd("Order", List.of(), List.of(), List.of());
        setId(saved, 42L);
        candidatesLive(List.of(unsaved, saved));

        // when / then
        assertThat(classUnderTest.findByUniqueId(42L)).isSameAs(saved);
        assertThat(classUnderTest.findByUniqueId(43L)).as("no candidate carries that id").isNull();
    }

    /**
     * The duplicate signal the automated reviewer reads: <em>other</em> candidates whose name matches
     * (case-insensitively) and which are already approved.  A same-named candidate that is not yet
     * approved is not a duplicate, and the candidate itself is never its own duplicate.
     */
    @Test
    void findApprovedWithSameName_returnsOtherApprovedCandidatesWithTheSameName() {
        // given
        final ClassCdd candidate = new ClassCdd("Customer", List.of(), List.of(), List.of());
        setId(candidate, 1L);
        final ClassCdd approvedTwin = new ClassCdd("customer", List.of(), List.of(), List.of());
        setId(approvedTwin, 2L);
        approvedTwin.getReviews().add(approval());
        final ClassCdd unapprovedTwin = new ClassCdd("Customer", List.of(), List.of(), List.of());
        setId(unapprovedTwin, 3L);
        final ClassCdd unnamed = new ClassCdd(); // no name at all — no match, and no NPE either
        setId(unnamed, 4L);
        candidatesLive(List.of(candidate, approvedTwin, unapprovedTwin, unnamed));

        // when
        final List<Candidate> duplicates = classUnderTest.findApprovedWithSameName(candidate);

        // then
        assertThat(duplicates).containsExactly(approvedTwin);
    }

    /** A null candidate, one with no name and one whose name is blank have no duplicates to find. */
    @Test
    void findApprovedWithSameName_isEmptyForANullUnnamedOrBlankCandidate() {
        // given
        final ClassCdd unnamed = new ClassCdd();
        final ClassCdd blank = new ClassCdd();
        blank.setCandidateName("   ");

        // when / then
        assertThat(classUnderTest.findApprovedWithSameName(null)).isEmpty();
        assertThat(classUnderTest.findApprovedWithSameName(unnamed)).isEmpty();
        assertThat(classUnderTest.findApprovedWithSameName(blank)).isEmpty();
        // ...and none of the three reached the database
        verifyNoInteractions(mockRepositoryService);
    }

    /**
     * The reason write is skipped for a {@code null} candidate (the MCP boundary rejects one before
     * this point), so the failure comes from the review lookup — and nothing is written.
     */
    @Test
    void approveAsAgent_skipsTheReasonWriteForANullCandidate() {
        assertThatThrownBy(() -> classUnderTest.approveAsAgent(null, "reason"))
                .isInstanceOf(NullPointerException.class);

        verifyNoInteractions(mockRepositoryService);
    }

    /** A review that approved its candidate. */
    private static Review approval() {
        final Review review = new Review();
        review.setStatus(ReviewStatus.APPROVED);
        return review;
    }

    /**
     * Stubs the subclass walk: the given candidates live in the {@code ClassCdd} bucket, every other
     * subclass is empty.  Stubbing {@code any()} first matters — the LAST matching stub wins, so the
     * specific one must come second.
     */
    private void candidatesLive(final List<ClassCdd> candidates) {
        when(mockRepositoryService.allInstances(any())).thenReturn(List.of());
        when(mockRepositoryService.allInstances(ClassCdd.class)).thenReturn(candidates);
    }

    /** Assigns the private JPA {@code id} field (normally set by the sequence generator). */
    private static void setId(final Candidate candidate, final long id) {
        try {
            final Field field = AbstractEntity.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(candidate, id);
        } catch (final Exception e) {
            throw new RuntimeException("failed to set id on " + candidate, e);
        }
    }
}