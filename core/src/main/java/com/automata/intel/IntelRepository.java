package com.automata.intel;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IntelRepository extends JpaRepository<Intel, Long> {

	// The order is fixed by the queries: a sort of the caller is ignored
	@Query("SELECT i FROM Intel i WHERE i.agentContext.id = :contextId ORDER BY i.creationDate DESC, i.id DESC")
	Page<Intel> findOfContext(@Param("contextId") Long contextId, Pageable pageable);

	// The intel of the other contexts of a host, never the one of the context asking
	@Query("SELECT i FROM Intel i WHERE i.agentContext.host.id = :hostId AND i.agentContext.id <> :contextId "
			+ "ORDER BY i.creationDate DESC, i.id DESC")
	Page<Intel> findOfOtherContextsOfHost(@Param("hostId") Long hostId, @Param("contextId") Long contextId,
			Pageable pageable);

	long countByAgentContextId(Long contextId);

}
