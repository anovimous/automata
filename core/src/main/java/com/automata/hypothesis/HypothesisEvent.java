package com.automata.hypothesis;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.ParkReason;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// One line of the history of a hypothesis
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HypothesisEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	private Hypothesis hypothesis;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private ActorType actorType;

	private String actorLabel;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private HypothesisEventKind kind;

	@Column(length = Hypothesis.MAX_NEXT_STEP_LENGTH)
	private String fromValue;

	@Column(length = Hypothesis.MAX_NEXT_STEP_LENGTH)
	private String toValue;

	@Column(length = Hypothesis.MAX_REASON_LENGTH)
	private String reason;

	// set only on the event of a move to PARKED, so every past park keeps its structured reason
	@Enumerated(EnumType.STRING)
	private ParkReason parkReason;

}
