package com.stay.stays;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface StayRepository extends JpaRepository<Stay, UUID> {

    @Query("SELECT s FROM Stay s WHERE s.source = :source AND s.vibeTags LIKE %:vibe%")
    List<Stay> findBySourceAndVibe(@Param("source") String source, @Param("vibe") String vibe);

    List<Stay> findBySource(String source);

    @Query("SELECT s FROM Stay s WHERE s.id IN :ids")
    List<Stay> findAllByIdIn(@Param("ids") Collection<UUID> ids);
}
