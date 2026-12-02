package com.automata.ticket;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.automata.ticket.common.enums.TicketStatus;

import jakarta.persistence.LockModeType;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

	Optional<Ticket> findByIdAndAgentContextId(Long id, Long contextId);

	// Taken after the lock of the hypothesis of the ticket, so the operations on one ticket are serialized too
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT t FROM Ticket t WHERE t.id = :id")
	Optional<Ticket> findByIdForUpdate(@Param("id") Long id);

	// Only the id, so that the ticket itself is not read before the locks are taken (empty without a hypothesis)
	@Query("SELECT t.hypothesis.id FROM Ticket t WHERE t.id = :id")
	Optional<Long> findHypothesisIdOfTicket(@Param("id") Long id);

	long countByHypothesisIdAndStatus(Long hypothesisId, TicketStatus status);

	long countByAgentContextId(Long contextId);

	// The waiting tickets whose time has passed, oldest first
	@Query("SELECT t.id FROM Ticket t WHERE t.status = :status AND t.expiresAt IS NOT NULL AND t.expiresAt <= :now ORDER BY t.id")
	List<Long> findDueIds(@Param("status") TicketStatus status, @Param("now") Instant now, Pageable pageable);

}
