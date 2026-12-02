package com.automata.finding;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.AgentContext;
import com.automata.finding.common.dto.FindingCreationRequest;
import com.automata.finding.common.dto.FindingFilter;
import com.automata.finding.common.dto.FindingPatchRequest;
import com.automata.finding.common.dto.FindingReviewRequest;
import com.automata.host.Host;
import com.automata.host.HostRepository;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.job.domain.model.HttpJob;
import com.automata.job.repository.HttpJobRepository;
import com.automata.request.Request;
import com.automata.request.RequestRepository;
import com.automata.vulnerability.Vulnerability;
import com.automata.vulnerability.VulnerabilityRepository;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FindingService {

	private final FindingRepository findingRepo;

	private final RequestRepository requestRepo;

	private final HttpJobRepository jobRepo;

	private final VulnerabilityRepository vulnerabilityRepo;

	private final HostRepository hostRepo;

	private final HypothesisRepository hypothesisRepo;

	@Transactional(readOnly = true)
	public Finding getFinding(Long findingId) {
		return findingRepo.findById(findingId)
				.orElseThrow(() -> new EntityNotFoundException("Finding not found"));
	}

	@Transactional(readOnly = true)
	public Page<Finding> getFindings(FindingFilter filter, Pageable pageable) {
		Specification<Finding> spec = FindingUtils.buildSpecification(filter);
		return findingRepo.findAll(spec, pageable);
	}

	@Transactional(readOnly = true)
	public Page<Finding> getFindings(Specification<Finding> spec, Pageable pageable) {
		return findingRepo.findAll(spec, pageable);
	}

	@Transactional
	public Finding createFinding(FindingCreationRequest request) {
		return this.createFinding(request, null);
	}

	// the fields the database cannot do without
	private static void requireFields(FindingCreationRequest request) {
		if (request.hostId() == null)
			throw new IllegalArgumentException("hostId is required");
		if (request.vulnerabilityId() == null)
			throw new IllegalArgumentException("vulnerabilityId is required");
		if (request.status() == null)
			throw new IllegalArgumentException("status is required");
		if (request.createdBy() == null)
			throw new IllegalArgumentException("createdBy is required");
		if (request.evidence() == null || request.evidence().isBlank())
			throw new IllegalArgumentException("evidence is required");
		if (request.impact() == null || request.impact().isBlank())
			throw new IllegalArgumentException("impact is required");
		requireReproductionSteps(request.reproductionSteps());
	}

	// The context is the one of the agent that creates the finding, null for the findings of users
	@Transactional
	public Finding createFinding(FindingCreationRequest request, AgentContext agentContext) {

		requireFields(request);

		validateSeverity(request.severity());
		validateConfidence(request.confidence());
		requireMaxLength("impact", request.impact(), Finding.MAX_IMPACT_LENGTH);
		requireMaxLength("severityVector", request.severityVector(), Finding.MAX_SEVERITY_VECTOR_LENGTH);
		requireMaxLength("finderReasoning", request.finderReasoning(), Finding.MAX_FINDER_REASONING_LENGTH);
		requireNoBlankEntries("preconditions", request.preconditions());

		Host host = hostRepo.findById(request.hostId()).orElseThrow(() -> new EntityNotFoundException("Host not found"));

		Set<Request> requests = resolveRequests(request.requestIds());

		Set<HttpJob> jobs = resolveJobs(request.jobIds());

		Vulnerability vulnerability = vulnerabilityRepo.findById(request.vulnerabilityId())
				.orElseThrow(() -> new EntityNotFoundException("Vulnerability not found"));

		Hypothesis hypothesis = request.hypothesisId() == null ? null
				: resolveHypothesis(request.hypothesisId(), agentContext, host);

		Finding finding = Finding.builder().requests(requests).host(host).jobs(jobs)
				.caidoRequestIds(copy(request.caidoRequestIds())).hypothesis(hypothesis).vulnerability(vulnerability)
				.severity(request.severity()).severityVector(request.severityVector()).status(request.status())
				.confidence(request.confidence()).evidence(request.evidence()).impact(request.impact())
				.preconditions(copy(request.preconditions())).reproductionSteps(copy(request.reproductionSteps()))
				.finderReasoning(request.finderReasoning()).stateChanging(request.stateChanging())
				.createdBy(request.createdBy()).aiDescription(request.aiDescription()).agentContext(agentContext)
				.build();

		return findingRepo.save(finding);

	}

	@Transactional
	public void patchFinding(Long findingId, FindingPatchRequest patch) {

		Finding finding = findingRepo.findById(findingId)
				.orElseThrow(() -> new EntityNotFoundException("Finding not found"));

		this.patchFinding(finding, patch);

	}

	@Transactional
	public void patchFinding(Finding finding, FindingPatchRequest patch) {

		patch.severity().ifPresent(s -> {
			validateSeverity(s);
			finding.setSeverity(s);
		});

		patch.confidence().ifPresent(c -> {
			validateConfidence(c);
			finding.setConfidence(c);
		});

		patch.status().ifPresent(finding::setStatus);

		patch.evidence().ifPresent(evidence -> {
			if (evidence.isBlank())
				throw new IllegalArgumentException("evidence must not be blank");
			finding.setEvidence(evidence);
		});

		patch.impact().ifPresent(impact -> {
			if (impact.isBlank())
				throw new IllegalArgumentException("impact must not be blank");
			requireMaxLength("impact", impact, Finding.MAX_IMPACT_LENGTH);
			finding.setImpact(impact);
		});

		if (patch.setSeverityVectorNull())
			finding.setSeverityVector(null);
		else
			patch.severityVector().ifPresent(vector -> {
				requireMaxLength("severityVector", vector, Finding.MAX_SEVERITY_VECTOR_LENGTH);
				finding.setSeverityVector(vector);
			});

		if (patch.setAiDescriptionNull())
			finding.setAiDescription(null);
		else
			patch.aiDescription().ifPresent(finding::setAiDescription);

		if (patch.setFinderReasoningNull())
			finding.setFinderReasoning(null);
		else
			patch.finderReasoning().ifPresent(reasoning -> {
				requireMaxLength("finderReasoning", reasoning, Finding.MAX_FINDER_REASONING_LENGTH);
				finding.setFinderReasoning(reasoning);
			});

		patch.stateChanging().ifPresent(finding::setStateChanging);

		// a list that is sent replaces the whole list
		if (patch.requestIds() != null)
			finding.setRequests(resolveRequests(patch.requestIds()));

		if (patch.jobIds() != null)
			finding.setJobs(resolveJobs(patch.jobIds()));

		if (patch.caidoRequestIds() != null)
			finding.setCaidoRequestIds(copy(patch.caidoRequestIds()));

		if (patch.preconditions() != null) {
			requireNoBlankEntries("preconditions", patch.preconditions());
			finding.setPreconditions(copy(patch.preconditions()));
		}

		if (patch.reproductionSteps() != null) {
			requireReproductionSteps(patch.reproductionSteps());
			finding.setReproductionSteps(copy(patch.reproductionSteps()));
		}

		if (patch.setHypothesisNull())
			finding.setHypothesis(null);
		else
			patch.hypothesisId().ifPresent(
					id -> finding.setHypothesis(resolveHypothesis(id, finding.getAgentContext(), finding.getHost())));

		findingRepo.save(finding);

	}

	// Sets only the verdict, the comment and the time: the status is not touched, a verdict and a status are independent
	@Transactional
	public void reviewFinding(Long findingId, FindingReviewRequest request) {

		if (request.verdict() == null)
			throw new IllegalArgumentException("verdict is required");

		Finding finding = findingRepo.findById(findingId)
				.orElseThrow(() -> new EntityNotFoundException("Finding not found"));

		finding.setHumanVerdict(request.verdict());
		finding.setHumanComment(request.comment());
		finding.setReviewedAt(Instant.now());

		findingRepo.save(finding);

	}

	@Transactional
	public void deleteFinding(Long findingId) {

		Finding finding = findingRepo.findById(findingId)
				.orElseThrow(() -> new EntityNotFoundException("Finding not found"));

		findingRepo.delete(finding);

	}

	// No check that the requests belong to the host of the finding
	private Set<Request> resolveRequests(Collection<Long> requestIds) {

		if (requestIds == null || requestIds.isEmpty())
			return new HashSet<>();

		Set<Long> ids = new LinkedHashSet<>(requestIds);
		List<Request> requests = requestRepo.findAllById(ids);

		Set<Long> missing = new TreeSet<>(ids);
		requests.forEach(request -> missing.remove(request.getId()));
		if (!missing.isEmpty())
			throw new EntityNotFoundException("Request not found: " + missing);

		return new HashSet<>(requests);

	}

	private Set<HttpJob> resolveJobs(Collection<Long> jobIds) {

		if (jobIds == null || jobIds.isEmpty())
			return new HashSet<>();

		Set<Long> ids = new LinkedHashSet<>(jobIds);
		List<HttpJob> jobs = jobRepo.findAllById(ids);

		Set<Long> missing = new TreeSet<>(ids);
		jobs.forEach(job -> missing.remove(job.getId()));
		if (!missing.isEmpty())
			throw new EntityNotFoundException("Job not found: " + missing);

		return new HashSet<>(jobs);

	}

	// An agent's finding links a hypothesis of its own context. A person's finding (no context) links any
	// hypothesis whose context is on the host of the finding.
	private Hypothesis resolveHypothesis(Long hypothesisId, AgentContext agentContext, Host host) {

		Hypothesis hypothesis = hypothesisRepo.findById(hypothesisId)
				.orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));

		if (agentContext != null) {
			if (!hypothesis.getAgentContext().getId().equals(agentContext.getId()))
				throw new EntityNotFoundException("Hypothesis not found");
		} else if (!hypothesis.getAgentContext().getHost().getId().equals(host.getId()))
			throw new IllegalArgumentException("The hypothesis is not one of the finding's host");

		return hypothesis;

	}

	private static <T> List<T> copy(List<T> list) {
		return list == null ? null : new java.util.ArrayList<>(list);
	}

	private static void requireReproductionSteps(List<String> steps) {
		if (steps == null || steps.isEmpty())
			throw new IllegalArgumentException("reproductionSteps is required: at least one step");
		requireNoBlankEntries("reproductionSteps", steps);
	}

	private static void requireNoBlankEntries(String name, List<String> entries) {
		if (entries != null && entries.stream().anyMatch(entry -> entry == null || entry.isBlank()))
			throw new IllegalArgumentException(name + " must not have a blank entry");
	}

	private static void requireMaxLength(String name, String value, int maxLength) {
		if (value != null && value.length() > maxLength)
			throw new IllegalArgumentException(name + " is too long, the limit is " + maxLength + " characters");
	}

	private void validateSeverity(double severity) {
		if (severity < 0.0 || severity > 10.0)
			throw new IllegalArgumentException("Severity must be between 0.0 and 10.0");
	}

	private void validateConfidence(double confidence) {
		if (confidence < 0.0 || confidence > 10.0)
			throw new IllegalArgumentException("Confidence must be between 0.0 and 10.0");
	}

}
