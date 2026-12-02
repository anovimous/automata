package com.automata.intel;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.automata.agentcontext.AgentContext;
import com.automata.intel.common.enums.IntelIssuer;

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

// A short fact about the target that an agent (or a person) records and other agents read. It belongs to one
// context and attaches to nothing else. Nothing updates it.
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Intel {

	public static final int MAX_CONTENT_LENGTH = 250;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	private AgentContext agentContext;

	@Column(nullable = false, length = MAX_CONTENT_LENGTH)
	private String content;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private IntelIssuer issuer;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant creationDate;

}
