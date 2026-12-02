package com.automata.hypothesis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.automata.agentcontext.AgentContext;
import com.automata.hypothesis.common.dto.AgentHypothesisPatchRequest;
import com.automata.hypothesis.common.dto.HypothesisDetailedResponse;
import com.automata.hypothesis.common.dto.HypothesisPatchRequest;
import com.automata.hypothesis.common.dto.HypothesisSummaryResponse;
import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.request.Request;
import com.automata.vulnerability.Vulnerability;

class HypothesisMapperTest {

	private static Vulnerability vuln(long id) {
		Vulnerability v = new Vulnerability();
		v.setId(id);
		return v;
	}

	private static Hypothesis hypothesis() {
		Hypothesis parent = Hypothesis.builder().id(1L).build();
		Hypothesis h = Hypothesis.builder().id(5L).agentContext(AgentContext.builder().id(9L).build()).thesis("t")
				.requests(Set.of(Request.of(12L), Request.of(10L))).vulnerabilities(Set.of(vuln(3L)))
				.complexity(Complexity.COMPLEX).parent(parent).nextStep("n").impact(0.5).observation("o").conclusion("c")
				.reason("r").parkReason(ParkReason.OTHER).build();
		h.setCreator(ActorType.AGENT, AgentLabel.HUNTER);
		return h;
	}

	@Test
	void summaryHasSortedIdsAndTheContextIdOnlyForTheHuman() {
		HypothesisSummaryResponse human = HypothesisMapper.toSummaryResponse(hypothesis(), true);
		HypothesisSummaryResponse agent = HypothesisMapper.toSummaryResponse(hypothesis(), false);

		assertEquals(List.of(10L, 12L), human.requestIds());
		assertEquals(List.of(3L), human.vulnerabilityIds());
		assertEquals(1L, human.parentId());
		assertEquals(200, human.toolCallBudget());
		assertEquals(9L, human.contextId());
		assertNull(agent.contextId());
	}

	@Test
	void detailAddsTheTextsTheChildrenAndTheCreator() {
		HypothesisDetailedResponse detail = HypothesisMapper.toDetailedResponse(hypothesis(), List.of(7L, 8L), false);

		assertEquals("o", detail.observation());
		assertEquals("c", detail.conclusion());
		assertEquals("r", detail.reason());
		assertEquals(List.of(7L, 8L), detail.childIds());
		assertEquals(ActorType.AGENT, detail.creatorType());
		assertEquals("HUNTER", detail.creatorLabel());
		assertNull(detail.contextId());
		assertEquals(9L, HypothesisMapper.toDetailedResponse(hypothesis(), List.of(), true).contextId());
	}

	@Test
	void aTopLevelHypothesisHasNoParent() {
		Hypothesis h = hypothesis();
		h.setParent(null);

		assertNull(HypothesisMapper.toSummaryResponse(h, false).parentId());
	}

	@Test
	void eventResponseCopiesTheEvent() {
		HypothesisEvent e = HypothesisEvent.builder().id(2L).actorType(ActorType.SYSTEM).kind(HypothesisEventKind.STATUS_CHANGED)
				.fromValue("PARKED").toValue("OPEN").reason("ticket answered").build();

		var response = HypothesisMapper.toEventResponse(e);

		assertEquals(HypothesisEventKind.STATUS_CHANGED, response.kind());
		assertEquals("ticket answered", response.reason());
		assertNull(response.actorLabel());
	}

	@Test
	void theHumanPatchNeverCarriesAnObservationOrUsage() {
		HypothesisPatchCommand command = HypothesisMapper.toCommand(new HypothesisPatchRequest(Optional.of("x"), false,
				Optional.empty(), false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), false,
				Optional.of(5)));

		assertEquals("x", command.nextStep().orElseThrow());
		assertEquals(5, command.toolCallBudget().orElseThrow());
		assertTrue(command.observation().isEmpty());
		assertTrue(command.toolCallsUsed().isEmpty());
	}

	@Test
	void theAgentPatchKeepsEveryFieldAndTreatsANullOptionalAsEmpty() {
		HypothesisPatchCommand command = HypothesisMapper.toCommand(new AgentHypothesisPatchRequest(null, true, Optional.of(0.2),
				false, null, false, null, false, null, false, null, Optional.of(3), Optional.of("seen"), false, AgentLabel.HUNTER));

		assertTrue(command.nextStep().isEmpty());
		assertTrue(command.setNextStepNull());
		assertEquals(0.2, command.impact().orElseThrow());
		assertEquals(3, command.toolCallsUsed().orElseThrow());
		assertEquals("seen", command.observation().orElseThrow());
	}

}
