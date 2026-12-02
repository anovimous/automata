package com.automata.agentcontext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import com.automata.agentcontext.common.dto.AiFindingCreationRequest;
import com.automata.finding.Finding;
import com.automata.finding.FindingService;
import com.automata.finding.common.dto.FindingCreationRequest;
import com.automata.finding.common.dto.FindingFilter;
import com.automata.finding.common.dto.FindingPatchRequest;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.finding.common.exception.InvalidFindingStateException;
import com.automata.job.service.HttpJobQueryService;
import com.automata.host.Host;
import com.automata.request.Request;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class AgentContextFindingServiceTest {

	private static final UUID UUID_OF_CONTEXT = UUID.fromString("11111111-1111-1111-1111-111111111111");

	@Mock
	AgentContextService contextService;
	@Mock
	FindingService findingService;
	@Mock
	HttpJobQueryService jobQueryService;

	@InjectMocks
	AgentContextFindingService service;

	private final AgentContext context = AgentContext.builder().id(1L).uuid(UUID_OF_CONTEXT).host(Host.of(2L)).build();

	private AiFindingCreationRequest creation(Set<Long> requestIds, Set<Long> jobIds) {
		return new AiFindingCreationRequest(2L, 5L, 7.5, FindingStatus.SUGGESTED, 8.0, "evidence", "impact", List.of("step 1"),
				requestIds, jobIds, List.of(77L), 6L, "CVSS:4.0", List.of("logged in"), "description", "reasoning", true);
	}

	private AiFindingCreationRequest creation() {
		return creation(Set.of(10L), null);
	}

	private Finding finding(FindingCreator createdBy, AgentContext findingContext, HumanVerdict verdict) {
		return Finding.builder().id(3L).host(Host.of(2L)).requests(Set.of(Request.of(10L))).createdBy(createdBy)
				.agentContext(findingContext).humanVerdict(verdict).build();
	}

	private void contextFound() {
		when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenReturn(context);
	}

	// ---- createFinding

	@Test
	void createFindingForcesTheAiCreatorAndLinksTheContextAndPassesEveryField() {
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		Finding created = Finding.builder().id(3L).build();
		when(findingService.createFinding(any(), eq(context))).thenReturn(created);

		Finding result = service.createFinding(UUID_OF_CONTEXT, creation());

		assertSame(created, result);
		ArgumentCaptor<FindingCreationRequest> captor = ArgumentCaptor.forClass(FindingCreationRequest.class);
		verify(findingService).createFinding(captor.capture(), eq(context));
		FindingCreationRequest sent = captor.getValue();
		assertEquals(FindingCreator.AI, sent.createdBy());
		assertEquals(Set.of(10L), sent.requestIds());
		assertEquals(2L, sent.hostId());
		assertEquals(6L, sent.hypothesisId());
		assertEquals(List.of(77L), sent.caidoRequestIds());
		assertEquals("impact", sent.impact());
		assertEquals(List.of("step 1"), sent.reproductionSteps());
		assertEquals(List.of("logged in"), sent.preconditions());
		assertEquals("reasoning", sent.finderReasoning());
		assertEquals(true, sent.stateChanging());
		assertEquals(7.5, sent.severity());
		verify(jobQueryService, never()).getJobOfContext(any(), any());
	}

	@Test
	void stateChangingDefaultsToFalseAndAFindingMayHaveNoRequestAtAll() {
		contextFound();
		when(findingService.createFinding(any(), eq(context))).thenReturn(Finding.builder().id(3L).build());
		AiFindingCreationRequest request = new AiFindingCreationRequest(2L, 5L, 7.5, FindingStatus.SUGGESTED, 8.0, "e", "i",
				List.of("s"), null, null, null, null, null, null, null, null, null);

		service.createFinding(UUID_OF_CONTEXT, request);

		ArgumentCaptor<FindingCreationRequest> captor = ArgumentCaptor.forClass(FindingCreationRequest.class);
		verify(findingService).createFinding(captor.capture(), eq(context));
		assertEquals(false, captor.getValue().stateChanging());
		verify(contextService, never()).isRequestInContext(any(), any());
	}

	@Test
	void theHostMustBeTheHostOfTheContext() {
		contextFound();
		AiFindingCreationRequest other = new AiFindingCreationRequest(99L, 5L, 7.5, FindingStatus.SUGGESTED, 8.0, "e", "i",
				List.of("s"), null, null, null, null, null, null, null, null, null);

		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.createFinding(UUID_OF_CONTEXT, other));

		assertEquals("hostId must be the host of the context", e.getMessage());
		verify(findingService, never()).createFinding(any(), any());
	}

	@Test
	void createFindingOnARequestOutsideTheContextIsNotFound() {
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(false);

		assertThrows(EntityNotFoundException.class, () -> service.createFinding(UUID_OF_CONTEXT, creation()));
		verify(findingService, never()).createFinding(any(), any());
	}

	@Test
	void everyRequestMustBeReadableNotOnlyTheFirst() {
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		when(contextService.isRequestInContext(context, 11L)).thenReturn(false);

		assertThrows(EntityNotFoundException.class,
				() -> service.createFinding(UUID_OF_CONTEXT, creation(new java.util.LinkedHashSet<>(List.of(10L, 11L)), null)));
	}

	@Test
	void everyJobMustBeAnAiJobOfTheContextAndNeedNotHaveTargetedARequestOfTheFinding() {
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		when(findingService.createFinding(any(), eq(context))).thenReturn(Finding.builder().id(3L).build());

		service.createFinding(UUID_OF_CONTEXT, creation(Set.of(10L), new java.util.LinkedHashSet<>(List.of(8L, 9L))));

		verify(jobQueryService).getJobOfContext(UUID_OF_CONTEXT, 8L);
		verify(jobQueryService).getJobOfContext(UUID_OF_CONTEXT, 9L);
		verify(jobQueryService, never()).getJobOfRequest(any(), any());
	}

	@Test
	void createFindingWithAJobOfAnotherContextIsNotFound() {
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		when(jobQueryService.getJobOfContext(UUID_OF_CONTEXT, 8L)).thenThrow(new EntityNotFoundException("Job not found"));

		assertThrows(EntityNotFoundException.class, () -> service.createFinding(UUID_OF_CONTEXT, creation(Set.of(10L), Set.of(8L))));
		verify(findingService, never()).createFinding(any(), any());
	}

	@Test
	void createFindingRequiresTheMandatoryFields() {
		List<String> steps = List.of("s");
		List<AiFindingCreationRequest> invalid = List.of(
				new AiFindingCreationRequest(null, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, "e", "i", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, null, 1.0, FindingStatus.SUGGESTED, 1.0, "e", "i", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, null, FindingStatus.SUGGESTED, 1.0, "e", "i", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, null, "e", "i", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, null, 1.0, "e", "i", steps, null, null, null, null, null, null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, " ", "i", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, "e", null, steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, "e", " ", steps, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, "e", "i", null, null, null, null, null, null,
						null, null, null, null),
				new AiFindingCreationRequest(2L, 5L, 1.0, FindingStatus.SUGGESTED, 1.0, "e", "i", List.of(), null, null, null, null,
						null, null, null, null, null));

		for (AiFindingCreationRequest request : invalid)
			assertThrows(IllegalArgumentException.class, () -> service.createFinding(UUID_OF_CONTEXT, request));

		verify(findingService, never()).createFinding(any(), any());
	}

	// ---- getFindings

	@Test
	@SuppressWarnings("unchecked")
	void getFindingsRestrictsTheQueryToTheRequestsAndSetsOfTheContext() {
		contextFound();
		when(contextService.getRequestItemIds(context)).thenReturn(List.of(10L));
		when(contextService.getEqualitySetItemIds(context)).thenReturn(List.of(30L));
		Pageable pageable = PageRequest.of(0, 20);
		Page<Finding> page = new PageImpl<>(List.of());
		when(findingService.getFindings(any(Specification.class), eq(pageable))).thenReturn(page);

		assertSame(page, service.getFindings(UUID_OF_CONTEXT, new FindingFilter(null, null, null, null, null, null, null, null, null),
				pageable));

		verify(contextService).getRequestItemIds(context);
		verify(contextService).getEqualitySetItemIds(context);
		verify(findingService).getFindings(any(Specification.class), eq(pageable));
	}

	@Test
	void getFindingsOfAnUnknownContextIsNotFound() {
		when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenThrow(new EntityNotFoundException("AgentContext not found"));

		assertThrows(EntityNotFoundException.class,
				() -> service.getFindings(UUID_OF_CONTEXT,
						new FindingFilter(null, null, null, null, null, null, null, null, null), PageRequest.of(0, 20)));
	}

	// ---- getFinding

	@Test
	void getFindingOfAReadableRequestIsReturned() {
		Finding finding = finding(FindingCreator.USER, null, null);
		when(findingService.getFinding(3L)).thenReturn(finding);
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);

		assertSame(finding, service.getFinding(UUID_OF_CONTEXT, 3L));
	}

	@Test
	void getFindingOfARequestOutsideTheContextIsNotFound() {
		when(findingService.getFinding(3L)).thenReturn(finding(FindingCreator.USER, null, null));
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(false);

		EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
				() -> service.getFinding(UUID_OF_CONTEXT, 3L));
		assertEquals("Finding not found", ex.getMessage());
	}

	@Test
	void aFindingWithSeveralRequestsIsVisibleWhenAnyOneIsReadable() {
		Finding finding = Finding.builder().id(3L).host(Host.of(2L)).requests(Set.of(Request.of(10L), Request.of(11L)))
				.createdBy(FindingCreator.USER).build();
		when(findingService.getFinding(3L)).thenReturn(finding);
		contextFound();
		org.mockito.Mockito.lenient().when(contextService.isRequestInContext(context, 10L)).thenReturn(false);
		when(contextService.isRequestInContext(context, 11L)).thenReturn(true);

		assertSame(finding, service.getFinding(UUID_OF_CONTEXT, 3L));
	}

	@Test
	void aFindingWithNoRequestIsVisibleOnlyToTheContextsOfItsHost() {
		Finding ofTheHost = Finding.builder().id(3L).host(Host.of(2L)).createdBy(FindingCreator.USER).build();
		Finding ofAnotherHost = Finding.builder().id(4L).host(Host.of(99L)).createdBy(FindingCreator.USER).build();
		when(findingService.getFinding(3L)).thenReturn(ofTheHost);
		when(findingService.getFinding(4L)).thenReturn(ofAnotherHost);
		contextFound();

		assertSame(ofTheHost, service.getFinding(UUID_OF_CONTEXT, 3L));
		assertThrows(EntityNotFoundException.class, () -> service.getFinding(UUID_OF_CONTEXT, 4L));
	}

	@Test
	void getFindingThatDoesNotExistIsNotFound() {
		when(findingService.getFinding(3L)).thenThrow(new EntityNotFoundException("Finding not found"));

		assertThrows(EntityNotFoundException.class, () -> service.getFinding(UUID_OF_CONTEXT, 3L));
	}

	// ---- patchFinding

	private final FindingPatchRequest patch = new FindingPatchRequest(Optional.of(6.0), Optional.empty(), Optional.empty(),
			Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
			Optional.empty(), Optional.empty(), false, null, null, null, null, null);

	private static FindingPatchRequest linking(List<Long> requestIds, List<Long> jobIds) {
		return new FindingPatchRequest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), false,
				requestIds, jobIds, null, null, null);
	}

	private Finding visible(Finding finding) {
		when(findingService.getFinding(3L)).thenReturn(finding);
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		return finding;
	}

	@Test
	void patchFindingOfTheAgentOfTheContextIsApplied() {
		Finding finding = visible(finding(FindingCreator.AI, context, null));

		service.patchFinding(UUID_OF_CONTEXT, 3L, patch);

		verify(findingService).patchFinding(finding, patch);
	}

	@Test
	void aPatchThatLinksRequestsAndJobsIsCheckedLikeACreation() {
		Finding finding = visible(finding(FindingCreator.AI, context, null));
		when(contextService.isRequestInContext(context, 11L)).thenReturn(false);
		FindingPatchRequest unreadable = linking(List.of(11L), null);

		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, unreadable));

		FindingPatchRequest foreignJob = linking(null, List.of(8L));
		when(jobQueryService.getJobOfContext(UUID_OF_CONTEXT, 8L)).thenThrow(new EntityNotFoundException("Job not found"));
		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, foreignJob));
		verify(findingService, never()).patchFinding(eq(finding), any());

		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		service.patchFinding(UUID_OF_CONTEXT, 3L, linking(List.of(10L), List.of()));
		verify(findingService).patchFinding(eq(finding), any());
	}

	@Test
	void patchFindingOfAnotherContextIsAConflict() {
		AgentContext other = AgentContext.builder().id(2L).uuid(UUID.randomUUID()).build();
		visible(finding(FindingCreator.AI, other, null));

		assertThrows(InvalidFindingStateException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, patch));
		verify(findingService, never()).patchFinding(any(Finding.class), any());
	}

	@Test
	void patchFindingOfAUserIsAConflict() {
		visible(finding(FindingCreator.USER, null, null));

		assertThrows(InvalidFindingStateException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, patch));
		verify(findingService, never()).patchFinding(any(Finding.class), any());
	}

	@Test
	void patchFindingWithoutAContextIsAConflict() {
		visible(finding(FindingCreator.AI, null, null));

		assertThrows(InvalidFindingStateException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, patch));
	}

	@Test
	void patchFindingReviewedByAHumanIsAConflict() {
		visible(finding(FindingCreator.AI, context, HumanVerdict.FALSE_POSITIVE));

		assertThrows(InvalidFindingStateException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, patch));
		verify(findingService, never()).patchFinding(any(Finding.class), any());
	}

	@Test
	void patchFindingOutsideTheContextIsNotFound() {
		when(findingService.getFinding(3L)).thenReturn(finding(FindingCreator.AI, context, null));
		contextFound();
		when(contextService.isRequestInContext(context, 10L)).thenReturn(false);

		assertThrows(EntityNotFoundException.class, () -> service.patchFinding(UUID_OF_CONTEXT, 3L, patch));
		verify(findingService, never()).patchFinding(any(Finding.class), any());
	}

}
