package com.automata.hypothesis;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.automata.agentcontext.AgentContext;
import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.request.Request;
import com.automata.vulnerability.Vulnerability;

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

// One test idea of an agent context: tested by an agent or the human, with a lifecycle, a history, a lock that only
// the human controls, a budget, score parts, an observation and a conclusion. The requests and the vulnerabilities
// (the classes) are given at creation and never change; they fix the complexity.
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Hypothesis {

	public static final int DEFAULT_TOOL_CALL_BUDGET = 200;

	public static final int MAX_THESIS_LENGTH = 2000;

	public static final int MAX_NEXT_STEP_LENGTH = 1000;

	public static final int MAX_REASON_LENGTH = 1000;

	public static final int MAX_OBSERVATION_LENGTH = 5000;

	public static final int MAX_CONCLUSION_LENGTH = 5000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	private AgentContext agentContext;

	@Column(nullable = false, length = MAX_THESIS_LENGTH)
	private String thesis;

	@ManyToMany
	@Builder.Default
	private Set<Request> requests = new HashSet<>();

	@ManyToMany
	@Builder.Default
	private Set<Vulnerability> vulnerabilities = new HashSet<>();

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private Complexity complexity;

	@ManyToOne
	private Hypothesis parent;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	@Builder.Default
	private HypothesisStatus status = HypothesisStatus.OPEN;

	// set only while the hypothesis is PARKED
	@Enumerated(EnumType.STRING)
	private ParkReason parkReason;

	@Column(length = MAX_CONCLUSION_LENGTH)
	private String conclusion;

	// the reason of the last status change
	@Column(length = MAX_REASON_LENGTH)
	private String reason;

	@Column(length = MAX_NEXT_STEP_LENGTH)
	private String nextStep;

	@Column(nullable = false)
	@Builder.Default
	private boolean locked = false;

	@Column(nullable = false)
	@Builder.Default
	private int toolCallBudget = DEFAULT_TOOL_CALL_BUDGET;

	@Column(nullable = false)
	@Builder.Default
	private int toolCallsUsed = 0;

	// the four parts of the score, 0 to 1; no total is stored
	private Double impact;

	private Double likelihood;

	private Double novelty;

	private Double cost;

	@Column(length = MAX_OBSERVATION_LENGTH)
	private String observation;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private ActorType creatorType;

	private String creatorLabel;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant creationDate;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	// SIMPLE: one endpoint and one class; COMPLEX: several endpoints and one class; EXTREME: several classes
	public static Complexity complexityOf(int requests, int vulnerabilities) {
		if (vulnerabilities >= 2)
			return Complexity.EXTREME;
		return requests >= 2 ? Complexity.COMPLEX : Complexity.SIMPLE;
	}

	public void setCreator(ActorType type, AgentLabel label) {
		this.creatorType = type;
		this.creatorLabel = label == null ? null : label.name();
	}

}
