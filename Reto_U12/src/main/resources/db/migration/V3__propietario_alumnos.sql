-- U12: propietario del registro (nombre de usuario). NULL = sin propietario.
ALTER TABLE alumnos ADD COLUMN propietario VARCHAR(50);
CREATE INDEX ix_alumnos_propietario ON alumnos(propietario);
