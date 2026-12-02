package com.automata.finding;

import java.util.Collection;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import com.automata.finding.common.dto.FindingFilter;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.job.domain.model.HttpJob;
import com.automata.request.Request;
import com.automata.request.equalityset.RequestEqualityRelation;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

public abstract class FindingUtils {

	public static Specification<Finding> buildSpecification(FindingFilter filter) {
		Specification<Finding> spec = Specification.unrestricted();
		if (filter.hostId() != null)
			spec = spec.and(hasHostId(filter.hostId()));
		if (filter.requestId() != null)
			spec = spec.and(hasRequestId(filter.requestId()));
		if (filter.jobId() != null)
			spec = spec.and(hasJobId(filter.jobId()));
		if (filter.hypothesisId() != null)
			spec = spec.and(hasHypothesisId(filter.hypothesisId()));
		if (filter.vulnerabilityId() != null)
			spec = spec.and(hasVulnerabilityId(filter.vulnerabilityId()));
		if (filter.status() != null)
			spec = spec.and(hasStatus(filter.status()));
		if (filter.humanVerdict() != null)
			spec = spec.and(hasHumanVerdict(filter.humanVerdict()));
		if (filter.createdBy() != null)
			spec = spec.and(hasCreatedBy(filter.createdBy()));
		if (filter.minSeverity() != null)
			spec = spec.and(hasMinSeverity(filter.minSeverity()));
		return spec;
	}

	/**
	 * What an agent of a context sees: a finding with any request that is a REQUEST item of the context or a member
	 * of one of its EQUALITY_SET items, or a finding with no request at all on the context's host. Membership is
	 * tested with subqueries, so a finding with several matching requests is listed once.
	 */
	public static Specification<Finding> visibleInContext(Collection<Long> requestItemIds,
			Collection<Long> equalitySetIds, Long hostId) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (!requestItemIds.isEmpty()) {
				Subquery<Long> direct = query.subquery(Long.class);
				Root<Finding> correlated = direct.correlate(root);
				Join<Finding, Request> requests = correlated.join("requests");
				direct.select(requests.get("id")).where(requests.get("id").in(requestItemIds));
				predicates.add(cb.exists(direct));
			}
			if (!equalitySetIds.isEmpty()) {
				Subquery<Long> members = query.subquery(Long.class);
				Root<RequestEqualityRelation> relation = members.from(RequestEqualityRelation.class);
				members.select(relation.get("request").get("id")).where(relation.get("set").get("id").in(equalitySetIds));
				Subquery<Long> viaSet = query.subquery(Long.class);
				Root<Finding> correlated = viaSet.correlate(root);
				Join<Finding, Request> requests = correlated.join("requests");
				viaSet.select(requests.get("id")).where(requests.get("id").in(members));
				predicates.add(cb.exists(viaSet));
			}
			predicates.add(cb.and(cb.isEmpty(root.get("requests")), cb.equal(root.get("host").get("id"), hostId)));
			return cb.or(predicates.toArray(new Predicate[0]));
		};
	}

	private static Specification<Finding> hasHostId(Long hostId) {
		return (root, query, cb) -> cb.equal(root.get("host").get("id"), hostId);
	}

	// membership subqueries, so a finding is never duplicated
	private static Specification<Finding> hasRequestId(Long requestId) {
		return (root, query, cb) -> {
			Subquery<Long> sub = query.subquery(Long.class);
			Root<Finding> correlated = sub.correlate(root);
			Join<Finding, Request> requests = correlated.join("requests");
			sub.select(requests.get("id")).where(cb.equal(requests.get("id"), requestId));
			return cb.exists(sub);
		};
	}

	private static Specification<Finding> hasJobId(Long jobId) {
		return (root, query, cb) -> {
			Subquery<Long> sub = query.subquery(Long.class);
			Root<Finding> correlated = sub.correlate(root);
			Join<Finding, HttpJob> jobs = correlated.join("jobs");
			sub.select(jobs.get("id")).where(cb.equal(jobs.get("id"), jobId));
			return cb.exists(sub);
		};
	}

	private static Specification<Finding> hasHypothesisId(Long hypothesisId) {
		return (root, query, cb) -> cb.equal(root.get("hypothesis").get("id"), hypothesisId);
	}

	private static Specification<Finding> hasVulnerabilityId(Long vulnerabilityId) {
		return (root, query, cb) -> cb.equal(root.get("vulnerability").get("id"), vulnerabilityId);
	}

	private static Specification<Finding> hasMinSeverity(Double minSeverity) {
		return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("severity"), minSeverity);
	}

	private static Specification<Finding> hasStatus(FindingStatus status) {
		return (root, query, cb) -> cb.equal(root.get("status"), status);
	}

	private static Specification<Finding> hasHumanVerdict(HumanVerdict humanVerdict) {
		return (root, query, cb) -> cb.equal(root.get("humanVerdict"), humanVerdict);
	}

	private static Specification<Finding> hasCreatedBy(FindingCreator createdBy) {
		return (root, query, cb) -> cb.equal(root.get("createdBy"), createdBy);
	}

}
