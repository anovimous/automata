package com.automata.hypothesis;

import static com.automata.hypothesis.common.enums.ActorType.AGENT;
import static com.automata.hypothesis.common.enums.ActorType.HUMAN;
import static com.automata.hypothesis.common.enums.ActorType.SYSTEM;
import static com.automata.hypothesis.common.enums.HypothesisStatus.ABANDONED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.CONCLUDED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.IN_TEST;
import static com.automata.hypothesis.common.enums.HypothesisStatus.KILLED;
import static com.automata.hypothesis.common.enums.HypothesisStatus.OPEN;
import static com.automata.hypothesis.common.enums.HypothesisStatus.PARKED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.hypothesis.policy.HypothesisStateTransitions;

// The table of the plan, one row per allowed (from, to, actor); every other triple is refused
class HypothesisStateTransitionsTest {

	private record Move(HypothesisStatus from, HypothesisStatus to, ActorType actor) {
	}

	private static final Set<Move> ALLOWED = new HashSet<>();

	static {
		both(OPEN, IN_TEST);
		both(IN_TEST, OPEN);
		both(IN_TEST, CONCLUDED);
		ALLOWED.add(new Move(OPEN, CONCLUDED, HUMAN));
		both(OPEN, PARKED);
		both(IN_TEST, PARKED);
		for (HypothesisStatus from : new HypothesisStatus[] { OPEN, IN_TEST, PARKED }) {
			both(from, KILLED);
			ALLOWED.add(new Move(from, ABANDONED, HUMAN));
			ALLOWED.add(new Move(from, ABANDONED, SYSTEM));
		}
		ALLOWED.add(new Move(PARKED, OPEN, HUMAN));
		for (HypothesisStatus from : new HypothesisStatus[] { KILLED, ABANDONED, CONCLUDED })
			ALLOWED.add(new Move(from, OPEN, HUMAN));
	}

	private static void both(HypothesisStatus from, HypothesisStatus to) {
		ALLOWED.add(new Move(from, to, AGENT));
		ALLOWED.add(new Move(from, to, HUMAN));
	}

	@Test
	void everyTripleIsAllowedExactlyWhenTheTableSaysSo() {
		for (HypothesisStatus from : HypothesisStatus.values())
			for (HypothesisStatus to : HypothesisStatus.values())
				for (ActorType actor : ActorType.values()) {
					boolean expected = ALLOWED.contains(new Move(from, to, actor));
					// the park reason is irrelevant to these, except for the system's PARKED to OPEN, tested below
					boolean actual = HypothesisStateTransitions.isAllowed(from, to, actor, ParkReason.OTHER);
					assertEquals(expected, actual, from + " -> " + to + " by " + actor);
				}
	}

	@Test
	void theSystemMovesParkedToOpenOnlyForAWaitingTicket() {
		assertTrue(HypothesisStateTransitions.isAllowed(PARKED, OPEN, SYSTEM, ParkReason.WAITING_TICKET));

		for (ParkReason reason : ParkReason.values())
			if (reason != ParkReason.WAITING_TICKET)
				assertFalse(HypothesisStateTransitions.isAllowed(PARKED, OPEN, SYSTEM, reason), reason.name());
		assertFalse(HypothesisStateTransitions.isAllowed(PARKED, OPEN, SYSTEM, null));
	}

	@Test
	void theParkReasonDoesNotChangeWhatAHumanOrAnAgentMayDo() {
		for (ParkReason reason : ParkReason.values()) {
			assertTrue(HypothesisStateTransitions.isAllowed(PARKED, OPEN, HUMAN, reason));
			assertFalse(HypothesisStateTransitions.isAllowed(PARKED, OPEN, AGENT, reason));
		}
	}

	@Test
	void aSameStatusMoveAndMissingArgumentsAreRefused() {
		for (HypothesisStatus status : HypothesisStatus.values())
			assertFalse(HypothesisStateTransitions.isAllowed(status, status, HUMAN, null), status.name());
		assertFalse(HypothesisStateTransitions.isAllowed(null, OPEN, HUMAN, null));
		assertFalse(HypothesisStateTransitions.isAllowed(OPEN, null, HUMAN, null));
		assertFalse(HypothesisStateTransitions.isAllowed(OPEN, IN_TEST, null, null));
	}

	@Test
	void onlyTheHumanReopensAndOnlyTheHumanConcludesAnOpenHypothesis() {
		for (HypothesisStatus from : new HypothesisStatus[] { KILLED, ABANDONED, CONCLUDED }) {
			assertTrue(HypothesisStateTransitions.isAllowed(from, OPEN, HUMAN, null));
			assertFalse(HypothesisStateTransitions.isAllowed(from, OPEN, AGENT, null));
			assertFalse(HypothesisStateTransitions.isAllowed(from, OPEN, SYSTEM, null));
		}
		assertFalse(HypothesisStateTransitions.isAllowed(OPEN, CONCLUDED, AGENT, null));
	}

}
