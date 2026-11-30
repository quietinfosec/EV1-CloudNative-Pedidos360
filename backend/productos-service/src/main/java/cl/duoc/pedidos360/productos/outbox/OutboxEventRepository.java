package cl.duoc.pedidos360.productos.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, Long> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@jakarta.persistence.QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select e from OutboxEventEntity e where e.status = 'PENDING' and e.availableAt <= :now " +
           "and not exists (select p.id from OutboxEventEntity p where p.aggregateId = e.aggregateId " +
           "and p.destination = e.destination and p.id < e.id and p.status <> 'SENT') order by e.id")
    List<OutboxEventEntity> findReady(@Param("now") Instant now, org.springframework.data.domain.Pageable pageable);
    // Serializa la asignación de IDs de outbox hasta el commit del productor.
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Producto p where p.id = :id")
    java.util.Optional<cl.duoc.pedidos360.productos.entity.Producto> lockAggregate(@Param("id") Long id);
    boolean existsByEventIdAndDestination(UUID eventId, String destination);
}
