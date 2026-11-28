ALTER TABLE coverage_requirement ADD COLUMN id_room uuid REFERENCES room (id_room);
ALTER TABLE coverage_requirement DROP CONSTRAINT coverage_requirement_no_overlap;
ALTER TABLE coverage_requirement ADD CONSTRAINT coverage_requirement_no_overlap EXCLUDE USING gist (
    id_schedule WITH =,
    id_specialty WITH =,
    tstzrange(start_at_coverage_requirement, end_at_coverage_requirement, '[)') WITH &&
) WHERE (id_room IS NULL);
ALTER TABLE coverage_requirement ADD CONSTRAINT coverage_requirement_consultorio_no_overlap EXCLUDE USING gist (
    id_schedule WITH =,
    id_room WITH =,
    tstzrange(start_at_coverage_requirement, end_at_coverage_requirement, '[)') WITH &&
) WHERE (id_room IS NOT NULL);
ALTER TABLE coverage_requirement ADD CONSTRAINT coverage_requirement_consultorio_un_profesional CHECK (
    id_room IS NULL OR required_count_coverage_requirement = 1
);
CREATE INDEX coverage_requirement_consultorio_inicio_idx ON coverage_requirement (id_room, start_at_coverage_requirement)
    WHERE id_room IS NOT NULL;

CREATE FUNCTION verificar_consultorio_cobertura() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $consultorio_cobertura$
BEGIN
    IF NEW.id_room IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM schedule h JOIN room r
          ON r.id_institution = h.id_institution AND r.id_planning_unit = h.id_planning_unit
        WHERE h.id_schedule = NEW.id_schedule AND r.id_room = NEW.id_room
          AND h.period_type_schedule = 'monthly'
    ) THEN
        RAISE EXCEPTION 'El consultorio de cobertura debe pertenecer a la unidad del plan mensual.'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$consultorio_cobertura$;
REVOKE ALL ON FUNCTION verificar_consultorio_cobertura() FROM PUBLIC;

CREATE TRIGGER coverage_requirement_consultorio_institucional
    BEFORE INSERT OR UPDATE OF id_room, id_schedule ON coverage_requirement
    FOR EACH ROW EXECUTE FUNCTION verificar_consultorio_cobertura();

CREATE FUNCTION proteger_consultorio_requerido() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $consultorio_requerido$
BEGIN
    IF (NEW.id_planning_unit IS DISTINCT FROM OLD.id_planning_unit
        OR (NEW.status_room = 'inactive' AND OLD.status_room <> 'inactive'))
        AND EXISTS (
            SELECT 1 FROM coverage_requirement c JOIN schedule h USING (id_schedule)
            WHERE c.id_room = OLD.id_room AND c.end_at_coverage_requirement > now()
              AND h.status_schedule IN ('draft', 'pending', 'approved')
        ) THEN
        RAISE EXCEPTION 'El consultorio tiene requisitos de cobertura vigentes.'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$consultorio_requerido$;
REVOKE ALL ON FUNCTION proteger_consultorio_requerido() FROM PUBLIC;

CREATE TRIGGER room_proteger_cobertura
    BEFORE UPDATE OF id_planning_unit, status_room ON room
    FOR EACH ROW EXECUTE FUNCTION proteger_consultorio_requerido();

ALTER TABLE propuesta_generador
    ALTER COLUMN id_schedule DROP NOT NULL,
    ADD COLUMN id_area uuid,
    ADD COLUMN periodo date,
    ADD COLUMN patron jsonb,
    ADD COLUMN aplicada_en timestamptz,
    ADD CONSTRAINT propuesta_generador_area FOREIGN KEY (id_institution, id_area)
        REFERENCES planning_unit (id_institution, id_planning_unit) ON DELETE CASCADE,
    ADD CONSTRAINT propuesta_generador_alcance CHECK (
        (id_schedule IS NOT NULL AND id_area IS NULL AND periodo IS NULL AND patron IS NULL AND aplicada_en IS NULL)
        OR (id_schedule IS NULL AND id_area IS NOT NULL AND periodo IS NOT NULL
            AND isfinite(periodo) AND EXTRACT(day FROM periodo) = 1
            AND patron IS NOT NULL AND jsonb_typeof(patron) = 'object'
            AND ((cantidad_aplicada IS NULL) = (aplicada_en IS NULL)))
    );
ALTER TABLE propuesta_generador DROP CONSTRAINT propuesta_generador_cantidad_aplicada_check;
ALTER TABLE propuesta_generador DROP CONSTRAINT propuesta_generador_estado;
ALTER TABLE propuesta_generador ADD CONSTRAINT propuesta_generador_estado CHECK (
    (cantidad_aplicada IS NULL AND (id_area IS NOT NULL OR jsonb_array_length(asignaciones) > 0))
    OR (cantidad_aplicada IS NOT NULL AND asignaciones = '[]'::jsonb
        AND (cantidad_aplicada > 0 OR (id_area IS NOT NULL AND cantidad_aplicada = 0)))
);
CREATE INDEX propuesta_generador_area_periodo_idx ON propuesta_generador (id_institution, id_area, periodo, aplicada_en DESC)
    WHERE id_area IS NOT NULL;
