package com.automata.agentcontext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.request.common.enums.Method;
import com.automata.testsupport.Mvc;
import com.automata.ticket.Ticket;
import com.automata.ticket.TicketCreateCommand;
import com.automata.ticket.TicketService;
import com.automata.ticket.common.exception.InvalidTicketStateException;
import com.automata.ticket.common.enums.TicketType;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class AgentContextTicketControllerTest {

	private static final UUID UUID_OF_CONTEXT = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String BASE = "/api/agent-contexts/uuid/" + UUID_OF_CONTEXT + "/tickets";

	@Mock
	AgentContextService contextService;

	@Mock
	TicketService ticketService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(1L).uuid(UUID_OF_CONTEXT).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new AgentContextTicketController(contextService, ticketService)).build();
		org.mockito.Mockito.lenient().when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenReturn(context);
	}

	private Ticket ticket(long id) {
		return Ticket.builder().id(id).agentContext(context).type(TicketType.QUESTION).description("d").raisedBy("HUNTER").build();
	}

	@Test
	void createAnswers201WithLocationAndPassesTheCommandAndTheLabel() throws Exception {
		when(ticketService.create(eq(context), any(), eq(AgentLabel.HUNTER))).thenReturn(ticket(5));

		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(
				"{\"type\":\"APPROVE_ACTION\",\"description\":\"d\",\"risk\":\"r\",\"method\":\"POST\",\"path\":\"/x/1@INT\",\"hypothesisId\":5,\"actor\":\"HUNTER\"}"))
				.andExpect(status().isCreated()).andExpect(header().string("Location", BASE + "/5"));

		ArgumentCaptor<TicketCreateCommand> command = ArgumentCaptor.forClass(TicketCreateCommand.class);
		verify(ticketService).create(eq(context), command.capture(), eq(AgentLabel.HUNTER));
		assertEquals(new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", "r", Method.POST, "/x/1@INT", null, null, 5L), command.getValue());
	}

	@Test
	void createWithoutTypeDescriptionOrActorAnswers400AndReachesNothing() throws Exception {
		for (String body : List.of("{\"description\":\"d\",\"actor\":\"HUNTER\"}", "{\"type\":\"INFRA\",\"actor\":\"HUNTER\"}",
				"{\"type\":\"INFRA\",\"description\":\" \",\"actor\":\"HUNTER\"}", "{\"type\":\"INFRA\",\"description\":\"d\"}",
				"{\"type\":\"LUNCH\",\"description\":\"d\",\"actor\":\"HUNTER\"}", "{\"type\":\"INFRA\",\"description\":\"d\",\"actor\":\"HUMAN\"}"))
			mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());

		verifyNoInteractions(ticketService);
	}

	@Test
	void theRulesOfTheServiceAreShown() throws Exception {
		when(ticketService.create(any(), any(), any())).thenThrow(new IllegalArgumentException("path must start with /"));

		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
				.content("{\"type\":\"INFRA\",\"description\":\"d\",\"actor\":\"HUNTER\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void listPassesTheFiltersFixesTheContextAndCapsThePage() throws Exception {
		when(ticketService.list(any(), any())).thenReturn(new PageImpl<>(List.of(ticket(5))));

		mvc.perform(get(BASE).param("status", "WAITING,ANSWERED").param("type", "APPROVE_ACTION").param("hypothesisId", "5")
				.param("answer", "APPROVED,APPROVED_WITH_LIMITS").param("size", "500")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(5)).andExpect(jsonPath("$.content[0].contextId").doesNotExist());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(ticketService).list(any(), pageable.capture());
		assertEquals(100, pageable.getValue().getPageSize());
		assertTrue(pageable.getValue().getSort().getOrderFor("creationDate").isDescending());
		verify(contextService).getContextByUuid(UUID_OF_CONTEXT);
	}

	@Test
	void listDefaultsToTwenty() throws Exception {
		when(ticketService.list(any(), any())).thenReturn(new PageImpl<>(List.of()));

		mvc.perform(get(BASE)).andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(ticketService).list(any(), pageable.capture());
		assertEquals(20, pageable.getValue().getPageSize());
	}

	@Test
	void getReturnsTheTicketAndAnotherContextsAnswers404() throws Exception {
		when(ticketService.getOfContext(context, 5L)).thenReturn(ticket(5));
		when(ticketService.getOfContext(context, 6L)).thenThrow(new EntityNotFoundException("Ticket not found"));

		mvc.perform(get(BASE + "/5")).andExpect(status().isOk()).andExpect(jsonPath("$.raisedBy").value("HUNTER"))
				.andExpect(jsonPath("$.contextId").doesNotExist());
		mvc.perform(get(BASE + "/6")).andExpect(status().isNotFound());
	}

	@Test
	void withdrawAnswers204ForATicketOfTheContextAndNeedsTheLabel() throws Exception {
		when(ticketService.getOfContext(context, 5L)).thenReturn(ticket(5));

		mvc.perform(post(BASE + "/5/withdraw").contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"CLASS_AGENT\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(post(BASE + "/5/withdraw").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());

		verify(ticketService).withdraw(5L, Actor.agent(AgentLabel.CLASS_AGENT));
	}

	@Test
	void withdrawOfATicketOfAnotherContextAnswers404AndNothingIsWithdrawn() throws Exception {
		when(ticketService.getOfContext(context, 6L)).thenThrow(new EntityNotFoundException("Ticket not found"));

		mvc.perform(post(BASE + "/6/withdraw").contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"HUNTER\"}"))
				.andExpect(status().isNotFound());

		verify(ticketService, org.mockito.Mockito.never()).withdraw(any(), any());
	}

	@Test
	void withdrawOfATicketThatIsNotWaitingAnswers409() throws Exception {
		when(ticketService.getOfContext(context, 5L)).thenReturn(ticket(5));
		when(ticketService.withdraw(eq(5L), any())).thenThrow(new InvalidTicketStateException("answered"));

		mvc.perform(post(BASE + "/5/withdraw").contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"HUNTER\"}"))
				.andExpect(status().isConflict());
	}

	// A standalone MockMvc answers an unmapped URL with an exception (the application answers 404), so the proof
	// that agents cannot answer is that the controller maps no answer route
	@Test
	void agentsHaveNoAnswerRoute() {
		for (var method : AgentContextTicketController.class.getDeclaredMethods())
			assertTrue(!method.getName().toLowerCase().contains("answer"), method.getName());
	}

}
