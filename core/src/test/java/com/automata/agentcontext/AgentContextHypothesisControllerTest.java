package com.automata.agentcontext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
import com.automata.hypothesis.HypothesisEvent;
import com.automata.hypothesis.HypothesisPatchCommand;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.hypothesis.common.exception.InvalidHypothesisStateException;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class AgentContextHypothesisControllerTest {

	private static final UUID UUID_OF_CONTEXT = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String BASE = "/api/agent-contexts/uuid/" + UUID_OF_CONTEXT + "/hypotheses";

	@Mock
	AgentContextService contextService;

	@Mock
	HypothesisService hypothesisService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(1L).uuid(UUID_OF_CONTEXT).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new AgentContextHypothesisController(contextService, hypothesisService)).build();
		org.mockito.Mockito.lenient().when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenReturn(context);
	}

	private Hypothesis hypothesis(long id) {
		return Hypothesis.builder().id(id).agentContext(context).thesis("t").status(HypothesisStatus.OPEN)
				.complexity(Complexity.SIMPLE).build();
	}

	private static final String CREATE = "{\"thesis\":\"t\",\"requestIds\":[10],\"vulnerabilityIds\":[3],\"actor\":\"HUNTER\"}";

	@Test
	void createAnswers201WithLocationAndPassesTheActorLabel() throws Exception {
		when(hypothesisService.create(eq(context), any(), any())).thenReturn(hypothesis(5));

		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE)).andExpect(status().isCreated())
				.andExpect(header().string("Location", BASE + "/5"));

		ArgumentCaptor<HypothesisCreateCommand> command = ArgumentCaptor.forClass(HypothesisCreateCommand.class);
		ArgumentCaptor<Actor> actor = ArgumentCaptor.forClass(Actor.class);
		verify(hypothesisService).create(eq(context), command.capture(), actor.capture());
		assertEquals("t", command.getValue().thesis());
		assertEquals(List.of(10L), List.copyOf(command.getValue().requestIds()));
		assertEquals(Actor.agent(AgentLabel.HUNTER), actor.getValue());
	}

	@Test
	void createWithoutTheActorOrTheLinksOrTheThesisAnswers400AndReachesNothing() throws Exception {
		for (String body : List.of("{\"thesis\":\"t\",\"requestIds\":[10],\"vulnerabilityIds\":[3]}",
				"{\"thesis\":\"t\",\"requestIds\":[],\"vulnerabilityIds\":[3],\"actor\":\"HUNTER\"}",
				"{\"thesis\":\"t\",\"requestIds\":[10],\"actor\":\"HUNTER\"}",
				"{\"thesis\":\" \",\"requestIds\":[10],\"vulnerabilityIds\":[3],\"actor\":\"HUNTER\"}"))
			mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());

		verifyNoMoreInteractions(hypothesisService);
	}

	@Test
	void createWithAnUnknownActorLabelAnswers400() throws Exception {
		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
				.content(CREATE.replace("HUNTER", "REPORTER"))).andExpect(status().isBadRequest());
	}

	@Test
	void createWithARequestOutsideTheContextAnswers404() throws Exception {
		when(hypothesisService.create(eq(context), any(), any())).thenThrow(new EntityNotFoundException("Request not found"));

		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE)).andExpect(status().isNotFound());
	}

	@Test
	void listPassesTheFiltersFixesTheContextAndNeverShowsAContextId() throws Exception {
		when(hypothesisService.list(any(), any())).thenReturn(new PageImpl<>(List.of(hypothesis(5))));

		mvc.perform(get(BASE).param("status", "OPEN,IN_TEST").param("complexity", "SIMPLE").param("locked", "false")
				.param("parent", "2").param("vulnerabilityId", "3")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(5)).andExpect(jsonPath("$.content[0].contextId").doesNotExist());

		verify(contextService).getContextByUuid(UUID_OF_CONTEXT);
	}

	@Test
	void listCapsThePageSizeAt100() throws Exception {
		when(hypothesisService.list(any(), any())).thenReturn(new PageImpl<>(List.of()));

		mvc.perform(get(BASE).param("size", "500")).andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(hypothesisService).list(any(), pageable.capture());
		assertEquals(100, pageable.getValue().getPageSize());
	}

	@Test
	void listDefaultsToTwentyNewestFirst() throws Exception {
		when(hypothesisService.list(any(), any())).thenReturn(new PageImpl<>(List.of()));

		mvc.perform(get(BASE)).andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(hypothesisService).list(any(), pageable.capture());
		assertEquals(20, pageable.getValue().getPageSize());
		assertTrue(pageable.getValue().getSort().getOrderFor("creationDate").isDescending());
	}

	@Test
	void getReturnsTheDetailWithTheChildrenAndWithoutAContextId() throws Exception {
		Hypothesis h = hypothesis(5);
		h.setObservation("seen");
		when(hypothesisService.getOfContext(context, 5L)).thenReturn(h);
		when(hypothesisService.getChildIds(5L)).thenReturn(List.of(8L));

		mvc.perform(get(BASE + "/5")).andExpect(status().isOk()).andExpect(jsonPath("$.observation").value("seen"))
				.andExpect(jsonPath("$.childIds[0]").value(8)).andExpect(jsonPath("$.contextId").doesNotExist())
				.andExpect(jsonPath("$.agentContext").doesNotExist());
	}

	@Test
	void getOfAHypothesisOfAnotherContextAnswers404() throws Exception {
		when(hypothesisService.getOfContext(context, 5L)).thenThrow(new EntityNotFoundException("Hypothesis not found"));

		mvc.perform(get(BASE + "/5")).andExpect(status().isNotFound());
		mvc.perform(get(BASE + "/5/events")).andExpect(status().isNotFound());
		mvc.perform(patch(BASE + "/5").contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"HUNTER\"}"))
				.andExpect(status().isNotFound());
		mvc.perform(post(BASE + "/5/status").contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"IN_TEST\",\"actor\":\"HUNTER\"}")).andExpect(status().isNotFound());
	}

	@Test
	void eventsAreListedForAHypothesisOfTheContext() throws Exception {
		when(hypothesisService.getOfContext(context, 5L)).thenReturn(hypothesis(5));
		when(hypothesisService.listEvents(eq(5L), any())).thenReturn(new PageImpl<>(List.of(HypothesisEvent.builder().id(1L)
				.actorType(com.automata.hypothesis.common.enums.ActorType.AGENT).actorLabel("HUNTER")
				.kind(HypothesisEventKind.CREATED).toValue("OPEN").build())));

		mvc.perform(get(BASE + "/5/events")).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].kind").value("CREATED"))
				.andExpect(jsonPath("$.content[0].actorLabel").value("HUNTER"));
	}

	@Test
	void patchAnswers204AndPassesTheFieldsAndTheActor() throws Exception {
		when(hypothesisService.getOfContext(context, 5L)).thenReturn(hypothesis(5));

		mvc.perform(patch(BASE + "/5").contentType(MediaType.APPLICATION_JSON)
				.content("{\"nextStep\":\"try x\",\"toolCallsUsed\":4,\"observation\":\"seen\",\"setImpactNull\":true,\"actor\":\"STRATEGIST\"}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<HypothesisPatchCommand> command = ArgumentCaptor.forClass(HypothesisPatchCommand.class);
		verify(hypothesisService).patch(eq(5L), command.capture(), eq(Actor.agent(AgentLabel.STRATEGIST)));
		assertEquals("try x", command.getValue().nextStep().orElseThrow());
		assertEquals(4, command.getValue().toolCallsUsed().orElseThrow());
		assertEquals("seen", command.getValue().observation().orElseThrow());
		assertTrue(command.getValue().setImpactNull());
	}

	@Test
	void patchWithoutTheActorAnswers400() throws Exception {
		mvc.perform(patch(BASE + "/5").contentType(MediaType.APPLICATION_JSON).content("{\"nextStep\":\"x\"}"))
				.andExpect(status().isBadRequest());

		verifyNoMoreInteractions(hypothesisService);
	}

	@Test
	void patchOfALockedHypothesisAnswers409() throws Exception {
		when(hypothesisService.getOfContext(context, 5L)).thenReturn(hypothesis(5));
		when(hypothesisService.patch(eq(5L), any(), any())).thenThrow(new InvalidHypothesisStateException("locked"));

		mvc.perform(patch(BASE + "/5").contentType(MediaType.APPLICATION_JSON)
				.content("{\"nextStep\":\"x\",\"actor\":\"HUNTER\"}")).andExpect(status().isConflict());
	}

	@Test
	void statusAnswers204AndPassesTheMove() throws Exception {
		when(hypothesisService.getOfContext(context, 5L)).thenReturn(hypothesis(5));

		mvc.perform(post(BASE + "/5/status").contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"PARKED\",\"parkReason\":\"MODEL_REFUSAL\",\"reason\":\"refused\",\"actor\":\"CLASS_AGENT\"}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<HypothesisStatusCommand> command = ArgumentCaptor.forClass(HypothesisStatusCommand.class);
		verify(hypothesisService).changeStatus(eq(5L), command.capture(), eq(Actor.agent(AgentLabel.CLASS_AGENT)));
		assertEquals(new HypothesisStatusCommand(HypothesisStatus.PARKED, ParkReason.MODEL_REFUSAL, null, "refused"),
				command.getValue());
	}

	@Test
	void statusWithoutStatusOrActorAnswers400AndARefusedMoveAnswers409() throws Exception {
		mvc.perform(post(BASE + "/5/status").contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"HUNTER\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post(BASE + "/5/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"KILLED\"}"))
				.andExpect(status().isBadRequest());

		when(hypothesisService.getOfContext(context, 5L)).thenReturn(hypothesis(5));
		when(hypothesisService.changeStatus(eq(5L), any(), any())).thenThrow(new InvalidHypothesisStateException("no"));

		mvc.perform(post(BASE + "/5/status").contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"CONCLUDED\",\"actor\":\"HUNTER\"}")).andExpect(status().isConflict());
	}

	@Test
	void anUnknownContextAnswers404() throws Exception {
		doThrow(new EntityNotFoundException("AgentContext not found")).when(contextService).getContextByUuid(UUID_OF_CONTEXT);

		mvc.perform(get(BASE)).andExpect(status().isNotFound());
	}

	@Test
	void thereIsNoDeleteAndNoLockForAgents() throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(BASE + "/5"))
				.andExpect(status().is4xxClientError());
		for (var method : AgentContextHypothesisController.class.getDeclaredMethods())
			assertTrue(!method.getName().toLowerCase().contains("lock") && !method.getName().toLowerCase().contains("delete"));
	}

}
