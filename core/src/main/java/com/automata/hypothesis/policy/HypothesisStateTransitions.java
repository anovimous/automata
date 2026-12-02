package com.automata.hypothesis.policy;

import static com.automata.hypothesis.common.enums.HypothesisStatus.ABANDONED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.CONCLUDED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.IN_TEST;
import static com.automata.hypothesis.common.enums.HypothesisStatus.KILLED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.OPEN;
import static com.automata.hypothesis.common.enums.HypothesisStatus.PARKED;

import java.util.Set;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;

/**
 * The table of the status moves of a hypothesis and who may make each one: an agent (a scoped route), the human
 * or the system (the core's own work, such as the expiry of a ticket). Everything else is refused. It only decides,
 * it never changes anything, and it knows nothing about the lock.
 */
public final class HypothesisStateTransitions {

	private HypothesisStateTransitions() {
	}

	private static final Set<HypothesisStatus> LIVE = Set.of(OPEN, IN_TEST, PARKED);

	private static final Set<HypothesisStatus> FINISHED = Set.of(KILLED, ABANDONED, CONCLUDED);

	/**
	 * @param parkReason the park reason the hypothesis has now; the system moves PARKED to OPEN only when it is
	 *                   WAITING_TICKET
	 */
	public static boolean isAllowed(HypothesisStatus from, HypothesisStatus to, ActorType actor, ParkReason parkReason) {

		if (from == null || to == null || actor == null)
			return false;

		boolean agent = actor == ActorType.AGENT;
		boolean human = actor == ActorType.HUMAN;
		boolean system = actor == ActorType.SYSTEM;

		// claim
		if (from == OPEN && to == IN_TEST)
			return agent || human;

		// release the claim
		if (from == IN_TEST && to == OPEN)
			return agent || human;

		if (to == CONCLUDED) {
			if (from == IN_TEST)
				return agent || human;
			return from == OPEN && human;
		}

		if (to == PARKED)
			return (from == OPEN || from == IN_TEST) && (agent || human);

		if (to == KILLED)
			return LIVE.contains(from) && (agent || human);

		if (to == ABANDONED)
			return LIVE.contains(from) && (human || system);

		if (to == OPEN) {
			if (from == PARKED)
				return human || (system && parkReason == ParkReason.WAITING_TICKET);
			// reopen
			return FINISHED.contains(from) && human;
		}

		return false;
	}

}
