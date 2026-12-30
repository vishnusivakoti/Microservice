package com.billavenue.bbps.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.Transaction;

/**
 * {@code transactions} repository — legacy-identical query surface
 * (BBPS-BACKEND {@code TransactionRepository}, slice 9). All five finder
 * methods are byte-for-byte the legacy derived queries, including the
 * {@code Containing} partial-match semantics the search routes rely on.
 */
@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    List<Transaction> findByUserIdOrderByTransactionDateDesc(Long userId);
    List<Transaction> findByTransactionRefId(String transactionRefId);
    List<Transaction> findByUserIdAndBillerIdContainingOrderByTransactionDateDesc(Long userId, String billerIdPattern);
    List<Transaction> findByUserIdAndTransactionRefIdContainingOrderByTransactionDateDesc(Long userId, String transactionRefId);
    List<Transaction> findByUserIdAndRequestIdContainingOrderByTransactionDateDesc(Long userId, String requestId);
}
