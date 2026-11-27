-- Aplicar después de V011 bajo el rol propietario del esquema privado.
REVOKE ALL ON disponibilidad_generador, propuesta_generador
    FROM PUBLIC, anon, authenticated, service_role, authenticator, medishift_app;

GRANT SELECT, INSERT, DELETE ON disponibilidad_generador TO medishift_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON propuesta_generador TO medishift_app;
GRANT DELETE ON coverage_requirement TO medishift_app;

ALTER TABLE disponibilidad_generador ENABLE ROW LEVEL SECURITY;
ALTER TABLE propuesta_generador ENABLE ROW LEVEL SECURITY;

CREATE POLICY acceso_backend ON disponibilidad_generador TO medishift_app USING (true) WITH CHECK (true);
CREATE POLICY acceso_backend ON propuesta_generador TO medishift_app USING (true) WITH CHECK (true);
