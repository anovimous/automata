package com.automata.hypothesis;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.JoinType;

public abstract class HypothesisUtils {

	public static Specification<Hypothesis> buildSpecification(HypothesisFilter filter) {

		Specification<Hypothesis> spec = Specification.unrestricted();

		if (filter.contextId() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("agentContext").get("id"), filter.contextId()));

		if (filter.hostId() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("agentContext").get("host").get("id"), filter.hostId()));

		if (filter.statuses() != null && !filter.statuses().isEmpty())
			spec = spec.and((root, query, cb) -> root.get("status").in(filter.statuses()));

		if (filter.complexity() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("complexity"), filter.complexity()));

		if (filter.vulnerabilityId() != null)
			spec = spec.and((root, query, cb) -> {
				query.distinct(true);
				return cb.equal(root.join("vulnerabilities", JoinType.INNER).get("id"), filter.vulnerabilityId());
			});

		if (filter.parentId() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("parent").get("id"), filter.parentId()));

		if (filter.locked() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("locked"), filter.locked()));

		return spec;

	}

}
