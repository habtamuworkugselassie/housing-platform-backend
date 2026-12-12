package com.housingplatform.market.repository;

import com.housingplatform.market.domain.TenderQuestion;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TenderQuestionRepository extends JpaRepository<TenderQuestion, UUID> {
    List<TenderQuestion> findByTenderIdOrderByAskedAtAsc(UUID tenderId);
}
