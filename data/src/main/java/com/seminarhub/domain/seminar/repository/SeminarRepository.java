package com.seminarhub.domain.seminar.repository;

import com.seminarhub.domain.seminar.domain.Seminar;
import com.seminarhub.domain.seminar.repository.querydsl.SeminarRepositoryCustom;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeminarRepository extends JpaRepository<Seminar, Long>, SeminarRepositoryCustom {

    Optional<Seminar> findByIdAndDeletedAtIsNull(Long id);

    List<Seminar> findAllByIdInAndDeletedAtIsNull(Collection<Long> ids);

    @Query("""
        select s.id
        from Seminar s
        where s.id in :ids
          and s.monitoringEventEligible = true
          and s.deletedAt is null
        """)
    Set<Long> findMonitoringEligibleIds(@Param("ids") Collection<Long> ids);
}
