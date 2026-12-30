package com.billavenue.bbps.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.Complaint;

/**
 * Complaint audit store — minimal port of the legacy repository (the legacy
 * {@code findByCustomerMobile}/{@code findByTxnRefId} finders are not used by
 * any of the three slice-5 routes; add them back when a route needs them).
 */
@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, Long> {
}
