package cl.duoc.pedidos360.pedidos.outbox;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxMessage, Long> {
    // Locks remain held until the delivery outcome is committed. A crashed worker rolls back.
    @Query(value="select o.* from pedidos_outbox o where o.status = 'PENDING' and o.next_attempt_at <= :now " +
            "and not exists (select 1 from pedidos_outbox earlier where earlier.aggregate_id = o.aggregate_id " +
            "and earlier.destination = o.destination and earlier.id < o.id and earlier.status <> 'DELIVERED') " +
            "order by o.id limit 1 for update of o skip locked", nativeQuery=true)
    List<OutboxMessage> lockNext(@Param("now") LocalDateTime now);

    List<OutboxMessage> findByAggregateId(Long aggregateId);
}
