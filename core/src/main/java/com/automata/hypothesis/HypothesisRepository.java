package com.automata.hypothesis;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

@Repository
public interface HypothesisRepository extends JpaRepository<Hypothesis, Long>, JpaSpecificationExecutor<Hypothesis> {

	// Every change of a hypothesis, and the tickets that act on it, load it with this lookup inside their
	// transaction, so they are serialized on the row
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT h FROM Hypothesis h WHERE h.id = :id")
	Optional<Hypothesis> findByIdForUpdate(@Param("id") Long id);

	Optional<Hypothesis> findByIdAndAgentContextId(Long id, Long contextId);

	long countByAgentContextId(Long contextId);

	@Query("SELECT h.id FROM Hypothesis h WHERE h.parent.id = :parentId ORDER BY h.id")
	List<Long> findChildIds(@Param("parentId") Long parentId);

}
