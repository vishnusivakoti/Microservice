package com.billavenue.bbps.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.billavenue.bbps.entity.BillFetch;

/**
 * Bill fetch audit repository — legacy-identical query surface
 * ({@code findByUserId} is the slice-9 history entry point).
 */
@Repository
public interface BillFetchRepository extends JpaRepository<BillFetch, Long> {

    List<BillFetch> findByUserId(Long userId);
}
