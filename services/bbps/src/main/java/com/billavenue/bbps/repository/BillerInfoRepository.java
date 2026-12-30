package com.billavenue.bbps.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.BillerInfo;

/**
 * Biller cache repository — legacy-identical query surface.
 */
@Repository
public interface BillerInfoRepository extends JpaRepository<BillerInfo, String> {

    Optional<BillerInfo> findByBillerId(String billerId);
}
