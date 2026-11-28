-- Los requisitos del generador usan coverage_requirement y la aprobación mensual existente.
CREATE TABLE disponibilidad_generador (
    id_disponibilidad uuid PRIMARY KEY,
    id_institution uuid NOT NULL,
    id_professional uuid NOT NULL,
    inicio timestamptz NOT NULL,
    fin timestamptz NOT NULL,
    CONSTRAINT disponibilidad_generador_intervalo CHECK (fin > inicio),
    CONSTRAINT disponibilidad_generador_ventana_unica UNIQUE (id_institution, id_professional, inicio, fin),
    CONSTRAINT disponibilidad_generador_profesional FOREIGN KEY (id_institution, id_professional)
        REFERENCES professional (id_institution, id_professional) ON DELETE CASCADE
);

CREATE INDEX disponibilidad_generador_mes_idx ON disponibilidad_generador (id_institution, inicio);

CREATE TABLE propuesta_generador (
    id_propuesta uuid PRIMARY KEY,
    id_institution uuid NOT NULL,
    id_schedule uuid NOT NULL,
    id_user_account uuid NOT NULL,
    huella varchar(64) NOT NULL CHECK (huella ~ '^[0-9a-f]{64}$'),
    creada_en timestamptz NOT NULL,
    vence_en timestamptz NOT NULL CHECK (vence_en > creada_en),
    asignaciones jsonb NOT NULL CHECK (jsonb_typeof(asignaciones) = 'array'),
    cantidad_aplicada integer CHECK (cantidad_aplicada > 0),
    CONSTRAINT propuesta_generador_plan FOREIGN KEY (id_institution, id_schedule)
        REFERENCES schedule (id_institution, id_schedule) ON DELETE CASCADE,
    CONSTRAINT propuesta_generador_actor FOREIGN KEY (id_institution, id_user_account)
        REFERENCES user_account (id_institution, id_user_account) ON DELETE CASCADE,
    CONSTRAINT propuesta_generador_estado CHECK (
        (cantidad_aplicada IS NULL AND jsonb_array_length(asignaciones) > 0)
        OR (cantidad_aplicada IS NOT NULL AND asignaciones = '[]'::jsonb)
    )
);

CREATE INDEX propuesta_generador_plan_idx ON propuesta_generador (id_institution, id_schedule);
CREATE INDEX propuesta_generador_actor_idx ON propuesta_generador (id_institution, id_user_account);
CREATE INDEX propuesta_generador_vencimiento_idx ON propuesta_generador (id_institution, vence_en)
    WHERE cantidad_aplicada IS NULL;
