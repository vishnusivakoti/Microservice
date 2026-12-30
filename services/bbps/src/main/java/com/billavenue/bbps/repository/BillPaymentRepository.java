package com.billavenue.bbps.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.BillPayment;

/**
 * Bill payment repository — legacy-identical query surface
 * ({@code findByUserId} = slice-8 /transactions,
 * {@code findByTxnRefId} = txn-status lookup (slice 4),
 * {@code findByCustomerMobileOrderByCreatedAtDesc} = mobile transactions
 * (slice 10)).
 */
@Repository
public interface BillPaymentRepository extends JpaRepository<BillPayment, Long> {
    List<BillPayment> findByUserId(Long userId);
    Optional<BillPayment> findByTxnRefId(String txnRefId);

    /**
     * Slice 10 / row 33 — legacy derived query name and semantics kept, but
     * the fetch joins are required: this app runs with
     * {@code open-in-view=false} (legacy ran with the Boot default {@code
     * true}), and the controller hands raw entities to Jackson <b>after</b>
     * the session closed — {@code user} and {@code inputParams} must be
     * loaded eagerly or serialization dies with a LazyInitializationException.
     * {@code DISTINCT} collapses the collection-join row multiplication;
     * ordering stays on the parent entity.
     *
     * @param mobileNumber customer mobile (exact match, newest first)
     * @return the customer's payments with associations initialized
     */
    @Query("SELECT DISTINCT b FROM BillPayment b "
            + "LEFT JOIN FETCH b.user "
            + "LEFT JOIN FETCH b.inputParams "
            + "WHERE b.customerMobile = :mobileNumber "
            + "ORDER BY b.createdAt DESC")
    List<BillPayment> findByCustomerMobileOrderByCreatedAtDesc(@Param("mobileNumber") String mobileNumber);
}
