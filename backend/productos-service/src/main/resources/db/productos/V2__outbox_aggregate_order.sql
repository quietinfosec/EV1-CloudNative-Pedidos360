-- Ejecutar con escritores y relays detenidos, en una única transacción.
-- Falla sin borrar datos si algún payload histórico no tiene productoId válido.
BEGIN;
ALTER TABLE producto_outbox_events ADD COLUMN IF NOT EXISTS aggregate_id BIGINT;
UPDATE producto_outbox_events
SET aggregate_id = (payload::jsonb ->> 'productoId')::bigint
WHERE aggregate_id IS NULL;
ALTER TABLE producto_outbox_events ALTER COLUMN aggregate_id SET NOT NULL;
CREATE INDEX IF NOT EXISTS idx_producto_outbox_predecessor
    ON producto_outbox_events (aggregate_id, destination, id) WHERE status <> 'SENT';
COMMIT;
