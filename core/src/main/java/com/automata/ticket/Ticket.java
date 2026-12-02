package com.automata.ticket;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.hibernate.annotations.CreationTimestamp;

import com.automata.agentcontext.AgentContext;
import com.automata.hypothesis.Hypothesis;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.tenant.Tenant;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// How an agent asks a person something without stopping its work. The core stores it and returns it: it never
// matches a request against an approval (the pattern is only stored) and never decides how long an approval holds.
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Ticket {

	public static final int MAX_DESCRIPTION_LENGTH = 2000;

	public static final int MAX_RISK_LENGTH = 1000;

	public static final int MAX_ANSWER_TEXT_LENGTH = 2000;

	public static final int MAX_PATH_LENGTH = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	private AgentContext agentContext;

	// optional, of the same context
	@ManyToOne
	private Hypothesis hypothesis;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private TicketType type;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	@Builder.Default
	private TicketStatus status = TicketStatus.WAITING;

	@Column(nullable = false, length = MAX_DESCRIPTION_LENGTH)
	private String description;

	@Column(length = MAX_RISK_LENGTH)
	private String risk;

	// the pattern of an APPROVE_ACTION: the method and the path in Automata's variable format (4@INT, 2@GUID)
	@Enumerated(EnumType.STRING)
	private Method method;

	@Column(length = MAX_PATH_LENGTH)
	private String path;

	// the requests of a SCOPE_EXPANSION
	@ManyToMany
	@Builder.Default
	private Set<Request> requests = new HashSet<>();

	// the tenant of a CREDENTIAL ticket
	@ManyToOne
	private Tenant tenant;

	@Enumerated(EnumType.STRING)
	private TicketAnswer answer;

	@Column(length = MAX_ANSWER_TEXT_LENGTH)
	private String answerText;

	// the label of the agent that raised it
	@Column(nullable = false)
	private String raisedBy;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant creationDate;

	private Instant answeredAt;

	// read from the context when the ticket is created; empty: it does not expire
	private Instant expiresAt;

}
