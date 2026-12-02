package com.automata.hypothesis;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface HypothesisEventRepository extends JpaRepository<HypothesisEvent, Long> {

	Page<HypothesisEvent> findByHypothesisId(Long hypothesisId, Pageable pageable);

}
