-- V1: esquema inicial de Facturación y Liquidación (antes src/main/resources/schema.sql).
--
-- Lo ejecuta Flyway, que toma un bloqueo de PostgreSQL (pg_advisory_lock) antes de migrar: si dos o más
-- réplicas arrancan a la vez sobre una base vacía, solo una crea la tabla y las demás esperan y ven la
-- migración ya aplicada.
--
-- Se conserva IF NOT EXISTS a propósito: en las bases que ya existían (EC2, Floci) la tabla fue creada por
-- el inicializador anterior de Spring. Allí Flyway registra primero una línea base en la versión 0
-- (spring.flyway.baseline-version=0) y luego ejecuta esta V1, que no cambia nada ni toca los datos.
-- No modificar este archivo una vez desplegado: los cambios de esquema van en V2__..., V3__..., etc.

CREATE TABLE IF NOT EXISTS liquidacion (
    id                    VARCHAR(64)   PRIMARY KEY,
    periodo               VARCHAR(7)    NOT NULL,
    planta_id             VARCHAR(64)   NOT NULL,
    cliente_id            VARCHAR(64),
    energia_entregada_kwh NUMERIC(14,2) NOT NULL,
    tarifa_por_kwh        NUMERIC(14,2) NOT NULL,
    valor_energia         NUMERIC(16,2) NOT NULL,
    costo_mantenimiento   NUMERIC(16,2) NOT NULL,
    total                 NUMERIC(16,2) NOT NULL,
    moneda                VARCHAR(3)    NOT NULL DEFAULT 'COP',
    generado_en           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (periodo, planta_id)
);

CREATE INDEX IF NOT EXISTS idx_liquidacion_periodo ON liquidacion (periodo, planta_id);
