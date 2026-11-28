package com.dextre.medishift.programacion.mensual.generador;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.DisponibilidadGuardada;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.PropuestaGuardada;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class RepositorioGenerador {
	private final JdbcTemplate consultas;
	private final JsonMapper json;
	private final JavaType tipoAsignaciones;

	public RepositorioGenerador(JdbcTemplate consultas, JsonMapper json) {
		this.consultas = consultas;
		this.json = json;
		this.tipoAsignaciones = json.getTypeFactory().constructCollectionType(List.class, SolicitudTurno.class);
	}

	void verificarEsquema() {
		Boolean instalado = consultas.queryForObject("""
				SELECT to_regclass(current_schema() || '.disponibilidad_generador') IS NOT NULL
				   AND to_regclass(current_schema() || '.propuesta_generador') IS NOT NULL
				""", Boolean.class);
		if (!Boolean.TRUE.equals(instalado)) {
			throw CatalogoException.noDisponible("Instala la migración V011 antes de activar el generador.");
		}
	}

	List<RequisitoGuardado> demanda(UUID institucion, UUID plan) {
		return consultas.query("""
				SELECT c.id_coverage_requirement, c.id_specialty, c.start_at_coverage_requirement,
				       c.end_at_coverage_requirement, c.required_count_coverage_requirement, c.note_coverage_requirement
				FROM coverage_requirement c JOIN schedule s USING (id_schedule)
				WHERE s.id_institution=? AND s.id_schedule=? AND to_jsonb(c)->>'id_room' IS NULL
				ORDER BY c.start_at_coverage_requirement, c.end_at_coverage_requirement, c.id_specialty
				""", (fila, numero) -> new RequisitoGuardado(fila.getObject(1, UUID.class),
				new Requisito(fila.getObject(2, UUID.class), fila.getTimestamp(3).toInstant(),
						fila.getTimestamp(4).toInstant(), fila.getInt(5), fila.getString(6))), institucion, plan);
	}

	void retirarDemanda(UUID institucion, UUID plan, UUID id) {
		consultas.update("""
				DELETE FROM coverage_requirement c USING schedule s
				WHERE c.id_schedule=s.id_schedule AND s.id_institution=? AND s.id_schedule=?
				  AND c.id_coverage_requirement=?
				""", institucion, plan, id);
	}

	void insertarDemanda(UUID institucion, UUID plan, RequisitoGuardado guardado) {
		Requisito requisito = guardado.requisito();
		consultas.update("""
				INSERT INTO coverage_requirement (id_coverage_requirement,id_schedule,id_specialty,
					start_at_coverage_requirement,end_at_coverage_requirement,required_count_coverage_requirement,
					note_coverage_requirement)
				SELECT ?,s.id_schedule,?,?,?,?,? FROM schedule s WHERE s.id_institution=? AND s.id_schedule=?
				""", guardado.id(), requisito.especialidad(), Timestamp.from(requisito.inicio()),
				Timestamp.from(requisito.fin()), requisito.cantidad(), requisito.observacion(), institucion, plan);
	}

	List<DisponibilidadGuardada> disponibilidades(UUID institucion, Instant inicio, Instant fin) {
		return consultas.query("""
				SELECT id_professional,inicio,fin,id_disponibilidad FROM disponibilidad_generador
				WHERE id_institution=? AND inicio>=? AND inicio<?
				ORDER BY inicio,fin,id_professional,id_disponibilidad
				""", (fila, numero) -> new DisponibilidadGuardada(fila.getObject(4, UUID.class), ventana(fila)),
				institucion, Timestamp.from(inicio), Timestamp.from(fin));
	}

	void retirarDisponibilidad(UUID institucion, UUID id) {
		consultas.update("DELETE FROM disponibilidad_generador WHERE id_institution=? AND id_disponibilidad=?",
				institucion, id);
	}

	void insertarDisponibilidad(UUID institucion, DisponibilidadGuardada guardada) {
		Ventana ventana = guardada.ventana();
		consultas.update("""
				INSERT INTO disponibilidad_generador (id_disponibilidad,id_institution,id_professional,inicio,fin)
				VALUES (?,?,?,?,?)
				""", guardada.id(), institucion, ventana.recurso(), Timestamp.from(ventana.inicio()),
				Timestamp.from(ventana.fin()));
	}

	List<Ventana> ausencias(UUID institucion, Instant inicio, Instant fin) {
		return consultas.query("""
				SELECT p.id_professional,l.start_at_professional_leave,l.end_at_professional_leave
				FROM professional_leave l JOIN professional p USING (id_professional)
				WHERE p.id_institution=? AND l.status_professional_leave='approved'
				  AND l.start_at_professional_leave<? AND l.end_at_professional_leave>?
				ORDER BY p.id_professional,l.start_at_professional_leave,l.end_at_professional_leave
				""", (fila, numero) -> ventana(fila), institucion, Timestamp.from(fin), Timestamp.from(inicio));
	}

	List<Ventana> bloqueos(UUID institucion, Instant inicio, Instant fin) {
		return consultas.query("""
				SELECT r.id_room,b.start_at_room_block,b.end_at_room_block
				FROM room_block b JOIN room r USING (id_room)
				WHERE r.id_institution=? AND b.status_room_block='active'
				  AND b.start_at_room_block<? AND b.end_at_room_block>?
				ORDER BY r.id_room,b.start_at_room_block,b.end_at_room_block
				""", (fila, numero) -> ventana(fila), institucion, Timestamp.from(fin), Timestamp.from(inicio));
	}

	private static Ventana ventana(ResultSet fila) throws SQLException {
		return new Ventana(fila.getObject(1, UUID.class), fila.getTimestamp(2).toInstant(),
				fila.getTimestamp(3).toInstant());
	}

	void retirarPropuestasVencidas(UUID institucion, Instant ahora) {
		consultas.update("""
				DELETE FROM propuesta_generador WHERE id_institution=? AND cantidad_aplicada IS NULL AND vence_en<=?
				""", institucion, Timestamp.from(ahora));
	}

	void guardarPropuesta(UUID institucion, UUID actor, UUID plan, PropuestaGuardada propuesta, Instant ahora) {
		retirarPropuestasVencidas(institucion, ahora);
		consultas.update("""
				INSERT INTO propuesta_generador (id_propuesta,id_institution,id_schedule,id_user_account,
					huella,creada_en,vence_en,asignaciones) VALUES (?,?,?,?,?,?,?,?::jsonb)
				""", propuesta.id(), institucion, plan, actor, propuesta.revision(), Timestamp.from(ahora),
				Timestamp.from(propuesta.venceEn()), json.writeValueAsString(propuesta.asignaciones()));
	}

	PropuestaGuardada buscarPropuesta(UUID institucion, UUID actor, UUID plan, UUID id) {
		return consultas.query("""
				SELECT huella,vence_en,asignaciones,cantidad_aplicada FROM propuesta_generador
				WHERE id_institution=? AND id_user_account=? AND id_schedule=? AND id_propuesta=?
				""", (fila, numero) -> new PropuestaGuardada(id, fila.getString(1), fila.getTimestamp(2).toInstant(),
				json.readValue(fila.getString(3), tipoAsignaciones), fila.getObject(4, Integer.class)),
				institucion, actor, plan, id).stream().findFirst().orElseThrow(CatalogoException::noEncontrado);
	}

	void marcarAplicada(UUID institucion, UUID propuesta, int cantidad) {
		int modificadas = consultas.update("""
				UPDATE propuesta_generador SET cantidad_aplicada=?, asignaciones='[]'::jsonb
				WHERE id_institution=? AND id_propuesta=? AND cantidad_aplicada IS NULL
				""", cantidad, institucion, propuesta);
		if (modificadas != 1) {
			throw CatalogoException.conflicto("propuesta", "La propuesta cambió. Vuelve a simular el horario.");
		}
	}
}
