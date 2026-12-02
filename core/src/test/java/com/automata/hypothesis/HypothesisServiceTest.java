package com.automata.hypothesis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextService;
import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.hypothesis.common.exception.InvalidHypothesisStateException;
import com.automata.request.Request;
import com.automata.request.RequestRepository;
import com.automata.vulnerability.Vulnerability;
import com.automata.vulnerability.VulnerabilityRepository;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class HypothesisServiceTest {

	@Mock
	HypothesisRepository hypothesisRepo;
	@Mock
	HypothesisEventRepository eventRepo;
	@Mock
	RequestRepository requestRepo;
	@Mock
	VulnerabilityRepository vulnerabilityRepo;
	@Mock
	AgentContextService contextService;

	@InjectMocks
	HypothesisService service;

	AgentContext context = AgentContext.builder().id(1L).build();

	static final Actor HUNTER = Actor.agent(AgentLabel.HUNTER);

	@BeforeEach
	void saves() {
		org.mockito.Mockito.lenient().when(hypothesisRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
	}

	private static Vulnerability vuln(long id) {
		Vulnerability v = new Vulnerability();
		v.setId(id);
		return v;
	}

	private HypothesisCreateCommand command(List<Long> requests, List<Long> vulns) {
		return new HypothesisCreateCommand("thesis", requests, vulns, null, null, null, null, null, null, null);
	}

	private void knows(List<Long> requestIds, List<Long> vulnIds) {
		for (Long id : requestIds)
			when(contextService.isRequestInContext(context, id)).thenReturn(true);
		when(requestRepo.findAllById(any())).thenAnswer(inv -> ((Iterable<Long>) inv.getArgument(0)) == null ? List.of()
				: requestIds.stream().distinct().map(Request::of).toList());
		when(vulnerabilityRepo.findAllById(any())).thenReturn(vulnIds.stream().distinct().map(HypothesisServiceTest::vuln).toList());
	}

	private Hypothesis stored(HypothesisStatus status) {
		Hypothesis h = Hypothesis.builder().id(5L).agentContext(context).thesis("t").status(status)
				.complexity(Complexity.SIMPLE).build();
		when(hypothesisRepo.findByIdForUpdate(5L)).thenReturn(Optional.of(h));
		return h;
	}

	private HypothesisEvent lastEvent() {
		ArgumentCaptor<HypothesisEvent> captor = ArgumentCaptor.forClass(HypothesisEvent.class);
		verify(eventRepo, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
		return captor.getValue();
	}

	private static HypothesisPatchCommand patch() {
		return new HypothesisPatchCommand(Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.empty(), false);
	}

	private static HypothesisPatchCommand withNextStep(String next) {
		return new HypothesisPatchCommand(Optional.of(next), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.empty(), false);
	}

	private static HypothesisPatchCommand withUsed(int used) {
		return new HypothesisPatchCommand(Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.of(used), Optional.empty(), false);
	}

	private static HypothesisStatusCommand status(HypothesisStatus to, ParkReason park, String conclusion, String reason) {
		return new HypothesisStatusCommand(to, park, conclusion, reason);
	}

	// ---- create

	@Test
	void createSavesAnOpenHypothesisWithTheDefaultsTheCreatorAndACreatedEvent() {
		knows(List.of(10L), List.of(3L));

		Hypothesis h = service.create(context, command(List.of(10L), List.of(3L)), HUNTER);

		assertEquals(HypothesisStatus.OPEN, h.getStatus());
		assertEquals(Complexity.SIMPLE, h.getComplexity());
		assertEquals(200, h.getToolCallBudget());
		assertEquals(0, h.getToolCallsUsed());
		assertFalse(h.isLocked());
		assertEquals(ActorType.AGENT, h.getCreatorType());
		assertEquals("HUNTER", h.getCreatorLabel());
		HypothesisEvent event = lastEvent();
		assertEquals(HypothesisEventKind.CREATED, event.getKind());
		assertEquals("HUNTER", event.getActorLabel());
	}

	@Test
	void createComputesTheComplexityFromTheLinks() {
		assertEquals(Complexity.SIMPLE, Hypothesis.complexityOf(1, 1));
		assertEquals(Complexity.COMPLEX, Hypothesis.complexityOf(2, 1));
		assertEquals(Complexity.EXTREME, Hypothesis.complexityOf(1, 2));
		assertEquals(Complexity.EXTREME, Hypothesis.complexityOf(2, 2));

		knows(List.of(10L, 11L), List.of(3L));
		assertEquals(Complexity.COMPLEX, service.create(context, command(List.of(10L, 11L), List.of(3L)), HUNTER).getComplexity());
	}

	@Test
	void createDeduplicatesTheIdsBeforeCounting() {
		knows(List.of(10L, 10L), List.of(3L, 3L));

		Hypothesis h = service.create(context, command(List.of(10L, 10L), List.of(3L, 3L)), HUNTER);

		assertEquals(Complexity.SIMPLE, h.getComplexity());
		assertEquals(1, h.getRequests().size());
	}

	@Test
	void createByTheHumanHasNoLabel() {
		knows(List.of(10L), List.of(3L));

		Hypothesis h = service.create(context, command(List.of(10L), List.of(3L)), Actor.human());

		assertEquals(ActorType.HUMAN, h.getCreatorType());
		assertNull(h.getCreatorLabel());
	}

	@Test
	void createRefusesWhatIsMissingOrOutOfRange() {
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new HypothesisCreateCommand(" ", List.of(1L), List.of(1L), null, null, null, null, null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context, command(List.of(), List.of(1L)), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context, command(List.of(1L), List.of()), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new HypothesisCreateCommand("t", List.of(1L), List.of(1L), null, null, 1.5, null, null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new HypothesisCreateCommand("t", List.of(1L), List.of(1L), null, null, null, null, null, null, 0), HUNTER));
		assertThrows(IllegalArgumentException.class,
				() -> service.create(context, command(List.of(1L), List.of(1L)), new Actor(ActorType.AGENT, null)));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new HypothesisCreateCommand("t".repeat(2001), List.of(1L), List.of(1L), null, null, null, null, null, null, null),
				HUNTER));
		verify(hypothesisRepo, never()).save(any());
	}

	@Test
	void createAcceptsTheLimitsOfTheScoreAndTheThesis() {
		knows(List.of(10L), List.of(3L));

		Hypothesis h = service.create(context, new HypothesisCreateCommand("t".repeat(2000), List.of(10L), List.of(3L), null,
				"n".repeat(1000), 0.0, 1.0, 0.5, 0.25, 1), HUNTER);

		assertEquals(1.0, h.getLikelihood());
		assertEquals(1, h.getToolCallBudget());
	}

	@Test
	void createWithARequestNotReadableInTheContextIsNotFound() {
		when(contextService.isRequestInContext(context, 10L)).thenReturn(false);

		assertThrows(EntityNotFoundException.class, () -> service.create(context, command(List.of(10L), List.of(3L)), HUNTER));
	}

	@Test
	void createWithUnknownVulnerabilitiesNamesTheSortedMissingIds() {
		when(contextService.isRequestInContext(context, 10L)).thenReturn(true);
		when(requestRepo.findAllById(any())).thenReturn(List.of(Request.of(10L)));
		when(vulnerabilityRepo.findAllById(any())).thenReturn(List.of(vuln(3L)));

		EntityNotFoundException e = assertThrows(EntityNotFoundException.class,
				() -> service.create(context, command(List.of(10L), List.of(9L, 3L, 4L)), HUNTER));

		assertEquals("Vulnerability not found: [4, 9]", e.getMessage());
	}

	@Test
	void createWithAParentOfAnotherContextIsNotFound() {
		knows(List.of(10L), List.of(3L));
		when(hypothesisRepo.findByIdAndAgentContextId(7L, 1L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.create(context,
				new HypothesisCreateCommand("t", List.of(10L), List.of(3L), 7L, null, null, null, null, null, null), HUNTER));
	}

	@Test
	void createWithAParentOfTheContextLinksIt() {
		knows(List.of(10L), List.of(3L));
		Hypothesis parent = Hypothesis.builder().id(7L).build();
		when(hypothesisRepo.findByIdAndAgentContextId(7L, 1L)).thenReturn(Optional.of(parent));

		Hypothesis h = service.create(context,
				new HypothesisCreateCommand("t", List.of(10L), List.of(3L), 7L, null, null, null, null, null, null), HUNTER);

		assertEquals(parent, h.getParent());
	}

	// ---- patch

	@Test
	void patchAsAgentChangesTheFieldsAndRecordsEventsOnlyForNextStepAndBudget() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setNextStep("old");

		service.patch(5L, new HypothesisPatchCommand(Optional.of("new"), false, Optional.of(0.9), false, Optional.of(0.1),
				false, Optional.of(0.2), false, Optional.of(0.3), false, Optional.of(300), Optional.of(12), Optional.of("seen"),
				false), HUNTER);

		assertEquals("new", h.getNextStep());
		assertEquals(0.9, h.getImpact());
		assertEquals(0.1, h.getLikelihood());
		assertEquals(0.2, h.getNovelty());
		assertEquals(0.3, h.getCost());
		assertEquals(300, h.getToolCallBudget());
		assertEquals(12, h.getToolCallsUsed());
		assertEquals("seen", h.getObservation());
		ArgumentCaptor<HypothesisEvent> events = ArgumentCaptor.forClass(HypothesisEvent.class);
		verify(eventRepo, org.mockito.Mockito.times(2)).save(events.capture());
		assertEquals(List.of(HypothesisEventKind.NEXT_STEP_CHANGED, HypothesisEventKind.BUDGET_CHANGED),
				events.getAllValues().stream().map(HypothesisEvent::getKind).toList());
		assertEquals("old", events.getAllValues().get(0).getFromValue());
		assertEquals("200", events.getAllValues().get(1).getFromValue());
		assertEquals("300", events.getAllValues().get(1).getToValue());
	}

	@Test
	void patchWithoutAChangeOfNextStepOrBudgetWritesNoEvent() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setNextStep("same");

		service.patch(5L, new HypothesisPatchCommand(Optional.of("same"), false, Optional.of(0.5), false, Optional.empty(),
				false, Optional.empty(), false, Optional.empty(), false, Optional.of(200), Optional.of(3), Optional.of("o"), false),
				HUNTER);

		verify(eventRepo, never()).save(any());
	}

	@Test
	void anObservationWrittenAgainReplacesTheText() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setObservation("first");

		service.patch(5L, new HypothesisPatchCommand(Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.of("second"), false),
				HUNTER);

		assertEquals("second", h.getObservation());
	}

	@Test
	void patchClearsANullableFieldWithItsFlag() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setNextStep("x");
		h.setImpact(0.5);
		h.setObservation("o");

		service.patch(5L, new HypothesisPatchCommand(Optional.empty(), true, Optional.empty(), true, Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.empty(), true), HUNTER);

		assertNull(h.getNextStep());
		assertNull(h.getImpact());
		assertNull(h.getObservation());
		assertEquals(HypothesisEventKind.NEXT_STEP_CHANGED, lastEvent().getKind());
	}

	@Test
	void patchOfALockedHypothesisByAnAgentIsRefusedWholeUnlessItCarriesOnlyToolCallsUsed() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setLocked(true);

		assertThrows(InvalidHypothesisStateException.class, () -> service.patch(5L, withNextStep("x"), HUNTER));
		assertThrows(InvalidHypothesisStateException.class, () -> service.patch(5L, patch(), HUNTER));
		assertThrows(InvalidHypothesisStateException.class, () -> service.patch(5L,
				new HypothesisPatchCommand(Optional.of("x"), false, Optional.empty(), false, Optional.empty(), false,
						Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.of(4), Optional.empty(), false),
				HUNTER));
		assertEquals(0, h.getToolCallsUsed());

		service.patch(5L, withUsed(4), HUNTER);

		assertEquals(4, h.getToolCallsUsed());
	}

	@Test
	void patchByTheHumanIsNeverRefusedForTheLockAndTheHumanCannotWriteAnObservation() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setLocked(true);

		service.patch(5L, withNextStep("by human"), Actor.human());

		assertEquals("by human", h.getNextStep());
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, withUsed(2), Actor.human()));
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, new HypothesisPatchCommand(Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), Optional.empty(), Optional.of("o"), false), Actor.human()));
	}

	@Test
	void patchRefusesValuesOutOfRange() {
		stored(HypothesisStatus.OPEN);

		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, new HypothesisPatchCommand(Optional.empty(), false,
				Optional.of(1.01), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.empty(), Optional.empty(), Optional.empty(), false), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, new HypothesisPatchCommand(Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.of(-0.1), false,
				Optional.empty(), Optional.empty(), Optional.empty(), false), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, new HypothesisPatchCommand(Optional.empty(), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.of(0), Optional.empty(), Optional.empty(), false), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, withUsed(-1), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.patch(5L, withNextStep("n".repeat(1001)), HUNTER));
	}

	@Test
	void patchOfAnUnknownHypothesisIsNotFound() {
		when(hypothesisRepo.findByIdForUpdate(9L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.patch(9L, patch(), HUNTER));
	}

	// ---- status

	@Test
	void claimAndReleaseNeedNoReasonAndWriteAStatusChangedEvent() {
		Hypothesis h = stored(HypothesisStatus.OPEN);

		service.changeStatus(5L, status(HypothesisStatus.IN_TEST, null, null, null), HUNTER);

		assertEquals(HypothesisStatus.IN_TEST, h.getStatus());
		HypothesisEvent event = lastEvent();
		assertEquals(HypothesisEventKind.STATUS_CHANGED, event.getKind());
		assertEquals("OPEN", event.getFromValue());
		assertEquals("IN_TEST", event.getToValue());
		assertNull(event.getParkReason());

		service.changeStatus(5L, status(HypothesisStatus.OPEN, null, null, null), HUNTER);
		assertEquals(HypothesisStatus.OPEN, h.getStatus());
	}

	@Test
	void everyOtherMoveNeedsAReasonForAgentsAndTheHuman() {
		stored(HypothesisStatus.IN_TEST);
		for (HypothesisStatus to : List.of(HypothesisStatus.CONCLUDED, HypothesisStatus.KILLED))
			assertThrows(IllegalArgumentException.class, () -> service.changeStatus(5L, status(to, null, null, " "), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.changeStatus(5L,
				status(HypothesisStatus.PARKED, ParkReason.OTHER, null, null), Actor.human()));
	}

	@Test
	void parkNeedsAParkReasonAndTheEventOfAParkCarriesIt() {
		Hypothesis h = stored(HypothesisStatus.IN_TEST);

		assertThrows(IllegalArgumentException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.PARKED, null, null, "why"), HUNTER));

		service.changeStatus(5L, status(HypothesisStatus.PARKED, ParkReason.MODEL_REFUSAL, null, "refused"), HUNTER);

		assertEquals(ParkReason.MODEL_REFUSAL, h.getParkReason());
		assertEquals("refused", h.getReason());
		assertEquals(ParkReason.MODEL_REFUSAL, lastEvent().getParkReason());
	}

	@Test
	void aParkReasonOrAConclusionOnAnotherMoveIsRefused() {
		stored(HypothesisStatus.IN_TEST);

		assertThrows(IllegalArgumentException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.KILLED, ParkReason.OTHER, null, "r"), HUNTER));
		assertThrows(IllegalArgumentException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.KILLED, null, "c", "r"), HUNTER));
	}

	@Test
	void concludeStoresTheOptionalConclusion() {
		Hypothesis h = stored(HypothesisStatus.IN_TEST);

		service.changeStatus(5L, status(HypothesisStatus.CONCLUDED, null, "Vulnerable", "reproduced"), HUNTER);

		assertEquals(HypothesisStatus.CONCLUDED, h.getStatus());
		assertEquals("Vulnerable", h.getConclusion());

		Hypothesis other = stored(HypothesisStatus.IN_TEST);
		service.changeStatus(5L, status(HypothesisStatus.CONCLUDED, null, null, "no text"), HUNTER);
		assertNull(other.getConclusion());
	}

	@Test
	void leavingParkedClearsTheParkReasonAndKeepsTheConclusionAndTheReason() {
		Hypothesis h = stored(HypothesisStatus.PARKED);
		h.setParkReason(ParkReason.WAITING_TICKET);
		h.setConclusion("kept");
		h.setReason("old reason");

		service.changeStatus(5L, status(HypothesisStatus.OPEN, null, null, "answered"), Actor.human());

		assertNull(h.getParkReason());
		assertEquals("kept", h.getConclusion());
		assertEquals("answered", h.getReason());
		assertNull(lastEvent().getParkReason());
	}

	@Test
	void theSystemMovesParkedToOpenOnlyForAWaitingTicketAndEvenWhenLocked() {
		Hypothesis h = stored(HypothesisStatus.PARKED);
		h.setParkReason(ParkReason.HUMAN);
		h.setLocked(true);

		assertThrows(InvalidHypothesisStateException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.OPEN, null, null, "ticket answered"), Actor.system()));

		h.setParkReason(ParkReason.WAITING_TICKET);
		service.changeStatus(5L, status(HypothesisStatus.OPEN, null, null, "ticket answered"), Actor.system());

		assertEquals(HypothesisStatus.OPEN, h.getStatus());
		assertEquals(ActorType.SYSTEM, lastEvent().getActorType());
	}

	@Test
	void theSystemMayAbandonALockedHypothesis() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setLocked(true);

		service.changeStatus(5L, status(HypothesisStatus.ABANDONED, null, null, "ticket expired"), Actor.system());

		assertEquals(HypothesisStatus.ABANDONED, h.getStatus());
	}

	@Test
	void aRefusedMoveIsAConflictThatNamesTheStatusesAndTheActor() {
		stored(HypothesisStatus.OPEN);

		InvalidHypothesisStateException e = assertThrows(InvalidHypothesisStateException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.CONCLUDED, null, "x", "r"), HUNTER));

		assertEquals("Cannot move a hypothesis from OPEN to CONCLUDED (agent)", e.getMessage());
		verify(eventRepo, never()).save(any());
	}

	@Test
	void anAgentMoveOnALockedHypothesisIsRefusedButTheHumanMayMoveIt() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setLocked(true);

		assertThrows(InvalidHypothesisStateException.class,
				() -> service.changeStatus(5L, status(HypothesisStatus.IN_TEST, null, null, null), HUNTER));

		service.changeStatus(5L, status(HypothesisStatus.IN_TEST, null, null, null), Actor.human());
		assertEquals(HypothesisStatus.IN_TEST, h.getStatus());
	}

	@Test
	void aMoveWithoutStatusIsRefusedAndAnAgentWithoutALabelToo() {
		stored(HypothesisStatus.OPEN);

		assertThrows(IllegalArgumentException.class, () -> service.changeStatus(5L, status(null, null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.changeStatus(5L,
				status(HypothesisStatus.IN_TEST, null, null, null), new Actor(ActorType.AGENT, null)));
	}

	@Test
	void reopenByTheHumanKeepsTheConclusionAndTheLastReason() {
		Hypothesis h = stored(HypothesisStatus.CONCLUDED);
		h.setConclusion("done");
		h.setReason("because");

		service.changeStatus(5L, status(HypothesisStatus.OPEN, null, null, "more to test"), Actor.human());

		assertEquals(HypothesisStatus.OPEN, h.getStatus());
		assertEquals("done", h.getConclusion());
		assertEquals("more to test", h.getReason());
	}

	// ---- lock

	@Test
	void lockAndUnlockWriteEventsAndAreIdempotent() {
		Hypothesis h = stored(HypothesisStatus.OPEN);

		service.lock(5L, Actor.human());
		assertTrue(h.isLocked());
		assertEquals(HypothesisEventKind.LOCKED, lastEvent().getKind());

		service.lock(5L, Actor.human());
		verify(eventRepo, org.mockito.Mockito.times(1)).save(any());

		service.unlock(5L, Actor.human());
		assertFalse(h.isLocked());
		assertEquals(HypothesisEventKind.UNLOCKED, lastEvent().getKind());

		service.unlock(5L, Actor.human());
		verify(eventRepo, org.mockito.Mockito.times(2)).save(any());
	}

	@Test
	void onlyTheHumanLocksOrUnlocks() {
		assertThrows(InvalidHypothesisStateException.class, () -> service.lock(5L, HUNTER));
		assertThrows(InvalidHypothesisStateException.class, () -> service.unlock(5L, Actor.system()));
		verify(hypothesisRepo, never()).findByIdForUpdate(any());
	}

	// ---- reads

	@Test
	void getOfContextIsNotFoundForAnotherContext() {
		when(hypothesisRepo.findByIdAndAgentContextId(5L, 1L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.getOfContext(context, 5L));
	}

	@Test
	void getOfContextReturnsTheHypothesisOfTheContext() {
		Hypothesis h = Hypothesis.builder().id(5L).build();
		when(hypothesisRepo.findByIdAndAgentContextId(5L, 1L)).thenReturn(Optional.of(h));

		assertEquals(h, service.getOfContext(context, 5L));
	}

	@Test
	void getOfAnUnknownIdIsNotFound() {
		when(hypothesisRepo.findById(9L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.get(9L));
	}

	@Test
	void setOfRequestsIsNotChangedByAPatch() {
		Hypothesis h = stored(HypothesisStatus.OPEN);
		h.setRequests(Set.of(Request.of(10L)));

		service.patch(5L, withNextStep("x"), HUNTER);

		assertEquals(1, h.getRequests().size());
	}

}
