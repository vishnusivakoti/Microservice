package com.billavenue.bbps.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.ComplaintDisposition;

/**
 * Complaint-disposition reference store (Flyway V6, doc 3010–3043).
 */
@Repository
public interface ComplaintDispositionRepository extends JpaRepository<ComplaintDisposition, Long> {

    /** Doc table order — the order the frontend dropdown must show. */
    List<ComplaintDisposition> findAllByOrderBySortOrderAsc();
}
