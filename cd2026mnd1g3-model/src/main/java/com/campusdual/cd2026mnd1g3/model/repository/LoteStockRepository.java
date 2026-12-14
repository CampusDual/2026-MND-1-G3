package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoteStockRepository extends JpaRepository<LoteStockEntity, Long> {
    List<LoteStockEntity> findByMedicamentoId(Long medicamentoId);
    java.util.Optional<LoteStockEntity> findByMedicamentoIdAndNumeroLoteIgnoreCase(Long medicamentoId, String numeroLote);
    List<LoteStockEntity> findByMedicamentoClinicaId(Long clinicaId);

    /** Lotes que caducan antes de {@code limite} (o ya caducaron) y todavía tienen existencias. */
    @org.springframework.data.jpa.repository.Query("""
            select l from LoteStockEntity l
            where l.fechaCaducidad <= :limite
              and (select coalesce(sum(m.cantidad), 0) from MovimientoInventarioEntity m where m.loteStock = l) > 0
            order by l.fechaCaducidad
            """)
    List<LoteStockEntity> findConStockQueCaducaAntesDe(
            @org.springframework.data.repository.query.Param("limite") java.time.LocalDate limite);
}
