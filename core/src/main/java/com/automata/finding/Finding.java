package com.automata.finding;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.automata.agentcontext.AgentContext;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.host.Host;
import com.automata.hypothesis.Hypothesis;
import com.automata.job.domain.model.HttpJob;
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

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Finding {

	// the lengths of the columns (see the Flyway migrations); longer values are refused before the database
	public static final int MAX_IMPACT_LENGTH = 2000;

	public static final int MAX_SEVERITY_VECTOR_LENGTH = 255;

	public static final int MAX_FINDER_REASONING_LENGTH = 2000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant creationDate;

	// The requests the finding is about: none is allowed. They are not checked against the host.
	@ManyToMany
	@Builder.Default
	private Set<Request> requests = new HashSet<>();

	// Set explicitly at creation, never derived from a request
	@ManyToOne(optional = false)
	private Host host;

	// The jobs that back the finding
	@ManyToMany
	@Builder.Default
	private Set<HttpJob> jobs = new HashSet<>();

	// The ids of the requests in Caido, which is outside Automata: not links
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb")
	private List<Long> caidoRequestIds;

	@ManyToOne
	private Hypothesis hypothesis;

	// The context whose agent created the finding, null for the findings of users
	@ManyToOne
	private AgentContext agentContext;

	@ManyToOne(optional = false)
	private Vulnerability vulnerability;

	@Column(nullable = false)
	private double severity;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private FindingStatus status;

	@Column(nullable = false)
	private double confidence;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String evidence;

	// the CVSS 4.0 vector
	@Column(length = MAX_SEVERITY_VECTOR_LENGTH)
	private String severityVector;

	@Column(nullable = false, length = MAX_IMPACT_LENGTH)
	private String impact;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb")
	private List<String> preconditions;

	// Always required, also for a finding that is not confirmed
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb", nullable = false)
	private List<String> reproductionSteps;

	@Column(length = MAX_FINDER_REASONING_LENGTH)
	private String finderReasoning;

	@Column(nullable = false)
	private boolean stateChanging;

	@Column(nullable = false)
	@Enumerated(EnumType.STRING)
	private FindingCreator createdBy;

	@Column(columnDefinition = "TEXT")
	private String aiDescription;

	@Enumerated(EnumType.STRING)
	private HumanVerdict humanVerdict;

	@Column(columnDefinition = "TEXT")
	private String humanComment;

	private Instant reviewedAt;

}
