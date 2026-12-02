package com.automata.ticket;

import org.springframework.data.jpa.domain.Specification;

public abstract class TicketUtils {

	public static Specification<Ticket> buildSpecification(TicketFilter filter) {

		Specification<Ticket> spec = Specification.unrestricted();

		if (filter.contextId() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("agentContext").get("id"), filter.contextId()));

		if (filter.statuses() != null && !filter.statuses().isEmpty())
			spec = spec.and((root, query, cb) -> root.get("status").in(filter.statuses()));

		if (filter.type() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), filter.type()));

		if (filter.hypothesisId() != null)
			spec = spec.and((root, query, cb) -> cb.equal(root.get("hypothesis").get("id"), filter.hypothesisId()));

		if (filter.answers() != null && !filter.answers().isEmpty())
			spec = spec.and((root, query, cb) -> root.get("answer").in(filter.answers()));

		return spec;

	}

}
