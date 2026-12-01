package com.railway.station.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StationRepository extends JpaRepository<Station, Long> {

    Optional<Station> findByCode(String code);

    List<Station> findAllByOrderByCode();

    List<Station> findByCodeIn(Collection<String> codes);

    List<Station> findByCityIgnoreCaseOrderByName(String city);

    boolean existsByCode(String code);
}
