package com.dextre.medishift.programacion.mensual.generador;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Patron;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.PropuestaArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class RepositorioGeneracionArea {
	private final JdbcTemplate consultas;
	private final JsonMapper json;
	private final JavaType tipoAsignaciones;

	public RepositorioGeneracionArea(JdbcTemplate consultas, JsonMapper json) {
		this.consultas = consultas;
		this.json = json;
		this.tipoAsignaciones = json.getTypeFactory().constructCollectionType(List.class, SolicitudTurno.class);
	}

	List<RequisitoGuardado> requisitos(UUID institucion, UUID plan) {
		return consultas.query("""
				SELECT c.id_coverage_requirement,c.id_specialty,c.start_at_coverage_requirement,
				       c.end_at_coverage_requirement,c.required_count_coverage_requirement,c.note_coverage_requirement,c.id_room
				FROM coverage_requirement c JOIN schedule h USING (id_schedule)
				WHERE h.id_institution=? AND h.id_schedule=? AND h.period_type_schedule='monthly'
				ORDER BY c.start_at_coverage_requirement,c.end_at_coverage_requirement,c.id_coverage_requirement
				""", (fila, numero) -> new RequisitoGuardado(fila.getObject(1, UUID.class),
				new Requisito(fila.getObject(2, UUID.class), fila.getTimestamp(3).toInstant(),
						fila.getTimestamp(4).toInstant(), fila.getInt(5), fila.getString(6),
						fila.getObject(7, UUID.class))), institucion, plan);
	}

	void cambiarRequisitos(UUID institucion, UUID plan, List<RequisitoGuardado> anteriores, List<Requisito> nuevos) {
		Set<Requisito> esperado = Set.copyOf(nuevos);
		Set<Requisito> existente = Set.copyOf(anteriores.stream().map(RequisitoGuardado::requisito).toList());
		var retirar = anteriores.stream().filter(fila -> !esperado.contains(fila.requisito())).toList();
		if (!retirar.isEmpty()) {
			consultas.batchUpdate("""
					DELETE FROM coverage_requirement c USING schedule h
					WHERE c.id_schedule=h.id_schedule AND h.id_institution=? AND h.id_schedule=?
					  AND c.id_coverage_requirement=? AND c.id_room IS NOT NULL
					""", retirar, 100, (sentencia, fila) -> {
						sentencia.setObject(1, institucion);
						sentencia.setObject(2, plan);
						sentencia.setObject(3, fila.id());
					});
		}
		var insertar = nuevos.stream().filter(requisito -> !existente.contains(requisito)).toList();
		if (!insertar.isEmpty()) {
			consultas.batchUpdate("""
					INSERT INTO coverage_requirement (id_coverage_requirement,id_schedule,id_specialty,
					    start_at_coverage_requirement,end_at_coverage_requirement,required_count_coverage_requirement,id_room)
					SELECT ?,h.id_schedule,?,?,?,1,? FROM schedule h WHERE h.id_institution=? AND h.id_schedule=?
					""", insertar, 100, (sentencia, requisito) -> {
						sentencia.setObject(1, UUID.randomUUID());
						sentencia.setObject(2, requisito.especialidad());
						sentencia.setTimestamp(3, Timestamp.from(requisito.inicio()));
						sentencia.setTimestamp(4, Timestamp.from(requisito.fin()));
						sentencia.setObject(5, requisito.consultorio());
						sentencia.setObject(6, institucion);
						sentencia.setObject(7, plan);
					});
		}
	}

	Patron ultimoPatron(UUID institucion, UUID area, LocalDate periodo) {
		return consultas.query("""
				SELECT patron FROM propuesta_generador
				WHERE id_institution=? AND id_area=? AND periodo=? AND aplicada_en IS NOT NULL
				ORDER BY aplicada_en DESC,id_propuesta DESC LIMIT 1
				""", (fila, numero) -> json.readValue(fila.getString(1), Patron.class),
				institucion, area, periodo).stream().findFirst().orElse(null);
	}

	void guardarPropuesta(UUID institucion, UUID actor, UUID area, PropuestaArea propuesta, Instant ahora) {
		consultas.update("""
				INSERT INTO propuesta_generador (id_propuesta,id_institution,id_area,periodo,id_user_account,
					huella,creada_en,vence_en,patron,asignaciones) VALUES (?,?,?,?,?,?,?,?,?::jsonb,?::jsonb)
				""", propuesta.id(), institucion, area, propuesta.periodo(), actor, propuesta.revision(),
				Timestamp.from(ahora), Timestamp.from(propuesta.venceEn()), json.writeValueAsString(propuesta.patron()),
				json.writeValueAsString(propuesta.asignaciones()));
	}

	PropuestaArea buscarPropuesta(UUID institucion, UUID actor, UUID area, UUID id) {
		return consultas.query("""
				SELECT huella,periodo,vence_en,patron,asignaciones,cantidad_aplicada FROM propuesta_generador
				WHERE id_institution=? AND id_user_account=? AND id_area=? AND id_propuesta=?
				""", (fila, numero) -> new PropuestaArea(id, fila.getString(1), fila.getObject(2, LocalDate.class),
				fila.getTimestamp(3).toInstant(), json.readValue(fila.getString(4), Patron.class),
				json.readValue(fila.getString(5), tipoAsignaciones), fila.getObject(6, Integer.class)),
				institucion, actor, area, id).stream().findFirst().orElseThrow(CatalogoException::noEncontrado);
	}

	void marcarAplicada(UUID institucion, UUID id, int cantidad) {
		int modificadas = consultas.update("""
				UPDATE propuesta_generador SET cantidad_aplicada=?, asignaciones='[]'::jsonb, aplicada_en=clock_timestamp()
				WHERE id_institution=? AND id_propuesta=? AND id_area IS NOT NULL AND cantidad_aplicada IS NULL
				""", cantidad, institucion, id);
		if (modificadas != 1) {
			throw CatalogoException.conflicto("propuesta", "La propuesta cambió. Vuelve a generar el horario.");
		}
	}
}
