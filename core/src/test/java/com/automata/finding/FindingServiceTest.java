package com.automata.finding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.automata.agentcontext.AgentContext;
import com.automata.finding.common.dto.FindingCreationRequest;
import com.automata.finding.common.dto.FindingPatchRequest;
import com.automata.finding.common.dto.FindingReviewRequest;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.host.Host;
import com.automata.host.HostRepository;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.job.domain.model.HttpJob;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.repository.HttpJobRepository;
import com.automata.request.Request;
import com.automata.request.RequestRepository;
import com.automata.vulnerability.Vulnerability;
import com.automata.vulnerability.VulnerabilityRepository;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class FindingServiceTest {

	@Mock
	FindingRepository findingRepo;
	@Mock
	RequestRepository requestRepo;
	@Mock
	HttpJobRepository jobRepo;
	@Mock
	VulnerabilityRepository vulnerabilityRepo;
	@Mock
	HostRepository hostRepo;
	@Mock
	HypothesisRepository hypothesisRepo;

	@InjectMocks
	FindingService service;

	Host host = Host.of(1L);

	@BeforeEach
	void saves() {
		org.mockito.Mockito.lenient().when(findingRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
	}

	private Vulnerability vulnerability(Long id) {
		Vulnerability v = new Vulnerability();
		v.setId(id);
		return v;
	}

	private void knowsHostAndVulnerability() {
		when(hostRepo.findById(1L)).thenReturn(Optional.of(host));
		when(vulnerabilityRepo.findById(5L)).thenReturn(Optional.of(vulnerability(5L)));
	}

	private FindingCreationRequest creation(Set<Long> requestIds, Set<Long> jobIds, Long hypothesisId, FindingStatus status,
			List<String> steps) {
		return new FindingCreationRequest(requestIds, jobIds, List.of(77L), hypothesisId, 1L, 5L, 7.5, "CVSS:4.0", status, 8.0,
				"evidence", "impact", List.of("logged in"), steps, "reasoning", true, FindingCreator.USER, "desc");
	}

	private FindingCreationRequest simple() {
		return creation(null, null, null, FindingStatus.SUGGESTED, List.of("step 1"));
	}

	private Finding stored() {
		return Finding.builder().id(9L).host(host).vulnerability(vulnerability(5L)).status(FindingStatus.SUGGESTED).evidence("e")
				.impact("i").reproductionSteps(new java.util.ArrayList<>(List.of("a"))).createdBy(FindingCreator.USER).build();
	}

	private static FindingPatchRequest patch() {
		return new FindingPatchRequest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), false,
				null, null, null, null, null);
	}

	// ---- createFinding

	@Test
	void createSavesEveryFieldOfTheNewStructure() {
		knowsHostAndVulnerability();
		Request r1 = Request.of(10L);
		NarrowHttpJob job = new NarrowHttpJob();
		job.setId(3L);
		when(requestRepo.findAllById(any())).thenReturn(List.of(r1));
		when(jobRepo.findAllById(any())).thenReturn(List.of(job));

		Finding f = service.createFinding(creation(Set.of(10L), Set.of(3L), null, FindingStatus.CONFIRMED, List.of("s1", "s2")));

		assertEquals(host, f.getHost());
		assertEquals(Set.of(r1), f.getRequests());
		assertEquals(Set.<HttpJob>of(job), f.getJobs());
		assertEquals(List.of(77L), f.getCaidoRequestIds());
		assertEquals("CVSS:4.0", f.getSeverityVector());
		assertEquals("impact", f.getImpact());
		assertEquals(List.of("logged in"), f.getPreconditions());
		assertEquals(List.of("s1", "s2"), f.getReproductionSteps());
		assertEquals("reasoning", f.getFinderReasoning());
		assertTrue(f.isStateChanging());
		assertEquals(FindingStatus.CONFIRMED, f.getStatus());
		assertNull(f.getAgentContext());
	}

	@Test
	void aFindingWithNoRequestAndNoJobIsAccepted() {
		knowsHostAndVulnerability();

		Finding f = service.createFinding(simple());

		assertTrue(f.getRequests().isEmpty());
		assertTrue(f.getJobs().isEmpty());
		verify(requestRepo, never()).findAllById(any());
	}

	@Test
	void confirmedNeedsNothingMoreThanSuggestedBecauseTheStepsAreAlwaysRequired() {
		knowsHostAndVulnerability();

		assertEquals(FindingStatus.CONFIRMED,
				service.createFinding(creation(null, null, null, FindingStatus.CONFIRMED, List.of("s"))).getStatus());
	}

	@Test
	void createRefusesEveryMissingRequiredField() {
		FindingCreationRequest base = simple();
		List<FindingCreationRequest> bad = List.of(
				new FindingCreationRequest(null, null, null, null, null, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, null, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, null, 1, "e", "i", null, List.of("s"), null, false,
						FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, " ", "i", null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", null, null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", " ", null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null, null,
						null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of(), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s", " "), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s"), null, false, null, null));
		for (FindingCreationRequest request : bad)
			assertThrows(IllegalArgumentException.class, () -> service.createFinding(request));
		assertEquals(simple().hostId(), base.hostId());
		verify(findingRepo, never()).save(any());
	}

	@Test
	void createRefusesBlankPreconditionsAndTooLongTexts() {
		for (FindingCreationRequest request : List.of(
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", List.of(" "),
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i".repeat(2001), null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, "v".repeat(256), FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s"), null, false, FindingCreator.USER, null),
				new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, null, FindingStatus.SUGGESTED, 1, "e", "i", null,
						List.of("s"), "r".repeat(2001), false, FindingCreator.USER, null)))
			assertThrows(IllegalArgumentException.class, () -> service.createFinding(request));
	}

	@Test
	void createAcceptsTheLimitsOfTheTexts() {
		knowsHostAndVulnerability();

		Finding f = service.createFinding(new FindingCreationRequest(null, null, null, null, 1L, 5L, 1, "v".repeat(255),
				FindingStatus.SUGGESTED, 1, "e", "i".repeat(2000), null, List.of("s"), "r".repeat(2000), false, FindingCreator.USER, null));

		assertEquals(2000, f.getImpact().length());
	}

	@Test
	void createSeverityAndConfidenceAtTheBoundariesAndOutside() {
		knowsHostAndVulnerability();
		for (double value : new double[] { 0.0, 10.0 }) {
			Finding f = service.createFinding(new FindingCreationRequest(null, null, null, null, 1L, 5L, value, null,
					FindingStatus.SUGGESTED, value, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null));
			assertEquals(value, f.getSeverity());
			assertEquals(value, f.getConfidence());
		}
		for (double value : new double[] { -0.1, 10.1 }) {
			assertThrows(IllegalArgumentException.class, () -> service.createFinding(new FindingCreationRequest(null, null, null, null, 1L,
					5L, value, null, FindingStatus.SUGGESTED, 1, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null)));
			assertThrows(IllegalArgumentException.class, () -> service.createFinding(new FindingCreationRequest(null, null, null, null, 1L,
					5L, 1, null, FindingStatus.SUGGESTED, value, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null)));
		}
	}

	@Test
	void createWithUnknownHostRequestsJobsOrVulnerabilityIsNotFoundAndTheMessageNamesTheSortedIds() {
		when(hostRepo.findById(1L)).thenReturn(Optional.empty());
		assertEquals("Host not found", assertThrows(EntityNotFoundException.class, () -> service.createFinding(simple())).getMessage());

		when(hostRepo.findById(1L)).thenReturn(Optional.of(host));
		when(requestRepo.findAllById(any())).thenReturn(List.of(Request.of(10L)));
		assertEquals("Request not found: [11, 12]", assertThrows(EntityNotFoundException.class,
				() -> service.createFinding(creation(Set.of(10L, 12L, 11L), null, null, FindingStatus.SUGGESTED, List.of("s")))).getMessage());

		when(jobRepo.findAllById(any())).thenReturn(List.of());
		assertEquals("Job not found: [3, 4]", assertThrows(EntityNotFoundException.class,
				() -> service.createFinding(creation(null, Set.of(4L, 3L), null, FindingStatus.SUGGESTED, List.of("s")))).getMessage());

		when(vulnerabilityRepo.findById(5L)).thenReturn(Optional.empty());
		assertEquals("Vulnerability not found", assertThrows(EntityNotFoundException.class, () -> service.createFinding(simple())).getMessage());
	}

	@Test
	void noCheckThatTheRequestsBelongToTheHostOfTheFinding() {
		knowsHostAndVulnerability();
		Request other = Request.of(10L);
		other.setHost(Host.of(99L));
		when(requestRepo.findAllById(any())).thenReturn(List.of(other));

		Finding f = service.createFinding(creation(Set.of(10L), null, null, FindingStatus.SUGGESTED, List.of("s")));

		assertEquals(1, f.getRequests().size());
	}

	// ---- the hypothesis link

	private Hypothesis hypothesisOf(long id, long contextId, long hostId) {
		return Hypothesis.builder().id(id).agentContext(AgentContext.builder().id(contextId).host(Host.of(hostId)).build()).build();
	}

	@Test
	void anAgentsFindingLinksAHypothesisOfItsOwnContextOnly() {
		knowsHostAndVulnerability();
		AgentContext context = AgentContext.builder().id(3L).host(host).build();
		when(hypothesisRepo.findById(6L)).thenReturn(Optional.of(hypothesisOf(6L, 3L, 1L)));
		when(hypothesisRepo.findById(7L)).thenReturn(Optional.of(hypothesisOf(7L, 4L, 1L)));
		when(hypothesisRepo.findById(8L)).thenReturn(Optional.empty());

		Finding f = service.createFinding(creation(null, null, 6L, FindingStatus.SUGGESTED, List.of("s")), context);

		assertEquals(6L, f.getHypothesis().getId());
		assertEquals(context, f.getAgentContext());
		for (long foreign : new long[] { 7L, 8L })
			assertEquals("Hypothesis not found", assertThrows(EntityNotFoundException.class,
					() -> service.createFinding(creation(null, null, foreign, FindingStatus.SUGGESTED, List.of("s")), context)).getMessage());
	}

	@Test
	void aPersonsFindingLinksAHypothesisWhoseContextIsOnTheFindingsHost() {
		knowsHostAndVulnerability();
		when(hypothesisRepo.findById(6L)).thenReturn(Optional.of(hypothesisOf(6L, 3L, 1L)));
		when(hypothesisRepo.findById(7L)).thenReturn(Optional.of(hypothesisOf(7L, 4L, 2L)));
		when(hypothesisRepo.findById(8L)).thenReturn(Optional.empty());

		assertEquals(6L, service.createFinding(creation(null, null, 6L, FindingStatus.SUGGESTED, List.of("s"))).getHypothesis().getId());
		assertThrows(IllegalArgumentException.class,
				() -> service.createFinding(creation(null, null, 7L, FindingStatus.SUGGESTED, List.of("s"))));
		assertThrows(EntityNotFoundException.class,
				() -> service.createFinding(creation(null, null, 8L, FindingStatus.SUGGESTED, List.of("s"))));
	}

	// ---- patch

	@Test
	void patchLeavesWhatItDoesNotMention() {
		Finding f = stored();
		f.setSeverity(5);
		f.setPreconditions(List.of("p"));
		f.setRequests(new HashSet<>(Set.of(Request.of(1L))));

		service.patchFinding(f, patch());

		assertEquals(5, f.getSeverity());
		assertEquals(List.of("p"), f.getPreconditions());
		assertEquals(1, f.getRequests().size());
		assertEquals(List.of("a"), f.getReproductionSteps());
	}

	@Test
	void patchChangesTheScalarsAndTheFlagsClearTheNullableOnes() {
		Finding f = stored();
		f.setSeverityVector("v");
		f.setAiDescription("d");
		f.setFinderReasoning("r");
		f.setHypothesis(Hypothesis.builder().id(6L).build());

		service.patchFinding(f, new FindingPatchRequest(Optional.of(3.5), Optional.of(FindingStatus.CONFIRMED), Optional.of(2.0),
				Optional.of("new evidence"), Optional.of("new impact"), Optional.empty(), true, Optional.empty(), true, Optional.empty(),
				true, Optional.of(true), Optional.empty(), true, null, null, null, null, null));

		assertEquals(3.5, f.getSeverity());
		assertEquals(FindingStatus.CONFIRMED, f.getStatus());
		assertEquals(2.0, f.getConfidence());
		assertEquals("new evidence", f.getEvidence());
		assertEquals("new impact", f.getImpact());
		assertNull(f.getSeverityVector());
		assertNull(f.getAiDescription());
		assertNull(f.getFinderReasoning());
		assertNull(f.getHypothesis());
		assertTrue(f.isStateChanging());
	}

	@Test
	void aListThatIsSentReplacesTheWholeListAndAnEmptyOneClearsIt() {
		Finding f = stored();
		f.setRequests(new HashSet<>(Set.of(Request.of(1L), Request.of(2L))));
		f.setJobs(new HashSet<>());
		f.setCaidoRequestIds(List.of(1L, 2L));
		f.setPreconditions(List.of("old"));
		Request three = Request.of(3L);
		when(requestRepo.findAllById(any())).thenReturn(List.of(three));

		service.patchFinding(f, new FindingPatchRequest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(),
				Optional.empty(), false, List.of(3L), List.of(), List.of(), List.of("new"), List.of("x", "y")));

		assertEquals(Set.of(three), f.getRequests());
		assertTrue(f.getJobs().isEmpty());
		assertEquals(List.of(), f.getCaidoRequestIds());
		assertEquals(List.of("new"), f.getPreconditions());
		assertEquals(List.of("x", "y"), f.getReproductionSteps());
	}

	@Test
	void patchRefusesEmptyOrBlankStepsBlankTextsRangesAndUnknownLinks() {
		Finding f = stored();
		assertThrows(IllegalArgumentException.class, () -> service.patchFinding(f, withSteps(List.of())));
		assertThrows(IllegalArgumentException.class, () -> service.patchFinding(f, withSteps(List.of("a", " "))));
		assertThrows(IllegalArgumentException.class, () -> service.patchFinding(f, new FindingPatchRequest(Optional.of(11.0),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), Optional.empty(), false, null, null, null, null, null)));
		assertThrows(IllegalArgumentException.class, () -> service.patchFinding(f, new FindingPatchRequest(Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.of(" "), Optional.empty(), Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), Optional.empty(), false, null, null, null, null, null)));
		assertThrows(IllegalArgumentException.class, () -> service.patchFinding(f, new FindingPatchRequest(Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(" "), Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), Optional.empty(), false, null, null, null, null, null)));
		assertEquals(List.of("a"), f.getReproductionSteps());

		when(requestRepo.findAllById(any())).thenReturn(List.of());
		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(f, new FindingPatchRequest(Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), Optional.empty(), false, List.of(9L), null, null, null, null)));
	}

	private static FindingPatchRequest withSteps(List<String> steps) {
		return new FindingPatchRequest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), false,
				null, null, null, null, steps);
	}

	@Test
	void patchOfTheHypothesisFollowsTheRulesOfCreation() {
		Finding own = stored();
		own.setAgentContext(AgentContext.builder().id(3L).host(host).build());
		when(hypothesisRepo.findById(6L)).thenReturn(Optional.of(hypothesisOf(6L, 3L, 1L)));
		when(hypothesisRepo.findById(7L)).thenReturn(Optional.of(hypothesisOf(7L, 4L, 1L)));

		service.patchFinding(own, new FindingPatchRequest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(),
				Optional.of(6L), false, null, null, null, null, null));
		assertEquals(6L, own.getHypothesis().getId());

		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(own, new FindingPatchRequest(Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), Optional.of(7L), false, null, null, null, null, null)));
	}

	@Test
	void patchByIdOfAnUnknownFindingIsNotFound() {
		when(findingRepo.findById(99L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(99L, patch()));
	}

	// ---- review: only the verdict, the comment and the time; the status is independent

	@Test
	void reviewSetsOnlyTheVerdictTheCommentAndTheTimeForBothVerdictsFromBothStatuses() {
		for (FindingStatus status : FindingStatus.values())
			for (HumanVerdict verdict : HumanVerdict.values()) {
				Finding f = stored();
				f.setStatus(status);
				when(findingRepo.findById(9L)).thenReturn(Optional.of(f));

				service.reviewFinding(9L, new FindingReviewRequest(verdict, "comment"));

				assertEquals(status, f.getStatus(), status + " " + verdict);
				assertEquals(verdict, f.getHumanVerdict());
				assertEquals("comment", f.getHumanComment());
				assertTrue(f.getReviewedAt() != null);
			}
	}

	@Test
	void reviewWithoutVerdictOrOfAnUnknownFindingIsRefused() {
		assertThrows(IllegalArgumentException.class, () -> service.reviewFinding(9L, new FindingReviewRequest(null, "c")));
		when(findingRepo.findById(99L)).thenReturn(Optional.empty());
		assertThrows(EntityNotFoundException.class, () -> service.reviewFinding(99L, new FindingReviewRequest(HumanVerdict.TRUE_POSITIVE, "c")));
	}

	@Test
	void aStatusChangeNeverNeedsAVerdictAndAVerdictedFindingCanStillBePatchedByAPerson() {
		Finding f = stored();
		f.setHumanVerdict(HumanVerdict.FALSE_POSITIVE);

		service.patchFinding(f, new FindingPatchRequest(Optional.empty(), Optional.of(FindingStatus.CONFIRMED), Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), Optional.empty(), false, null, null, null, null, null));

		assertEquals(FindingStatus.CONFIRMED, f.getStatus());
		assertEquals(HumanVerdict.FALSE_POSITIVE, f.getHumanVerdict());
	}

	// ---- reads and delete

	@Test
	void getFindingAndDelete() {
		Finding f = stored();
		when(findingRepo.findById(9L)).thenReturn(Optional.of(f));
		when(findingRepo.findById(99L)).thenReturn(Optional.empty());

		assertEquals(f, service.getFinding(9L));
		assertThrows(EntityNotFoundException.class, () -> service.getFinding(99L));
		service.deleteFinding(9L);
		verify(findingRepo).delete(f);
		assertThrows(EntityNotFoundException.class, () -> service.deleteFinding(99L));
	}

}
