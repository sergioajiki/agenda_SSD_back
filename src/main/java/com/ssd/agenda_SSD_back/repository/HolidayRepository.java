package com.ssd.agenda_SSD_back.repository;

import com.ssd.agenda_SSD_back.entity.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    List<Holiday> findByDateBetweenOrderByDate(LocalDate from, LocalDate to);

    Optional<Holiday> findByDate(LocalDate date);

    /** Apaga direto no banco (sem carregar as entidades), para a troca do ano. */
    @Modifying
    @Query("delete from Holiday h where h.date between :from and :to")
    int deleteByDateBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Pares [ano, quantidade], do ano mais antigo ao mais novo. */
    @Query("select year(h.date), count(h) from Holiday h group by year(h.date) order by year(h.date)")
    List<Object[]> countByYear();
}
