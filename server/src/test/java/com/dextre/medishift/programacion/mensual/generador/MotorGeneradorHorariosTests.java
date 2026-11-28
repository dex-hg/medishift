package com.dextre.medishift.programacion.mensual.generador;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.dextre.medishift.cuenta.DatosConfiguracion.Politica;
import com.dextre.medishift.programacion.DatosProgramacion.EspecialidadRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.ReglasCargaProgramacion;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.ConsultorioArea;
import com.dextre.medishift.programacion.mensual.DatosPlanesMensuales.PlanMensual;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class MotorGeneradorHorariosTests {
	private static final ZoneId ZONA = ZoneId.of("America/Lima");
	private static final Instant AHORA = Instant.parse("2026-10-01T12:00:00Z");

	@Test
	void completaLasCuarentaYCuatroPosicionesDelCasoDeReferencia() throws Exception {
		JsonNode caso = JsonMapper.builder().build()
				.readTree(Files.readString(Path.of("../db/casos/caso-referencia-mensual.json")));
		PeriodoMensual periodo = PeriodoMensual.analizar(texto(caso, "periodo"));
		PlanMensual plan = plan(periodo);
		var profesionales = filas(caso, "profesionales").stream().map(fila -> new ProfesionalRecurso(
				id(texto(fila, "codigo")), texto(fila, "codigo"), "", texto(fila, "estado"), etiquetas(fila))).toList();
		var consultorios = filas(caso, "consultorios").stream().map(fila -> new ConsultorioArea(
				id(texto(fila, "codigo")), texto(fila, "codigo"), texto(fila, "codigo"), plan.idUnidad(), null,
				texto(fila, "estado"), false, etiquetas(fila))).toList();
		var demanda = filas(caso, "necesidades").stream().map(fila -> new Requisito(id(texto(fila, "actividad")),
				hora(fila, "horaInicio"), hora(fila, "horaFin"), fila.get("cantidad").asInt())).toList();
		var disponibilidad = profesionales.stream().flatMap(persona -> demanda.stream().map(
				franja -> new Ventana(persona.id(), franja.inicio(), franja.fin()))).toList();
		var ausencias = filas(caso, "ausencias").stream().map(fila -> ventana(fila, "profesional")).toList();
		var bloqueos = filas(caso, "bloqueos").stream().map(fila -> ventana(fila, "consultorio")).toList();
		var fijos = new ArrayList<Turno>();
		filas(caso, "asignacionesFijadas").forEach(fila -> fijos.add(turno(fila, plan.id())));
		filas(caso, "asignacionesVecinas").forEach(fila -> fijos.add(turno(fila, id("plan vecino"))));
		var politica = new Politica(360, 2160, 360);
		var instantanea = new Instantanea(plan, ZONA, demanda, disponibilidad, profesionales, consultorios, fijos,
				ausencias, bloqueos, politica, "", "");

		var resultado = new MotorGeneradorHorarios().resolver(instantanea, AHORA);
		assertEquals(EstadoSimulacion.COMPLETO, resultado.estado());
		assertEquals(0L, resultado.minutosFaltantes());
		assertEquals(43, resultado.asignaciones().size(), "Una de las posiciones ya estaba fijada.");

		var generados = resultado.asignaciones().stream().map(asignacion -> new Turno(UUID.randomUUID(), plan.id(),
				asignacion.idProfesional(), asignacion.idConsultorio(), asignacion.idEspecialidad(),
				TiempoProgramacion.resolver(asignacion.fecha(), asignacion.horaInicio(), ZONA),
				TiempoProgramacion.resolver(asignacion.fecha(), asignacion.horaFin(), ZONA),
				"draft", "", "", "", "")).toList();
		var todos = new ArrayList<>(fijos);
		todos.addAll(generados);
		var carga = new ReglasCargaProgramacion(6, 36);
		carga.validarCobertura(todos.stream().filter(turno -> turno.horario().equals(plan.id())).toList(), demanda);
		for (LocalDate lunes : periodo.iniciosSemanas()) {
			carga.validarHoras(generados, fijos, lunes, ZONA, politica);
		}
		for (Turno turno : generados) {
			assertTrue(todos.stream().filter(otro -> !otro.id().equals(turno.id()))
					.noneMatch(otro -> (turno.profesional().equals(otro.profesional())
							|| turno.consultorio().equals(otro.consultorio()))
							&& TiempoProgramacion.seSuperponen(turno.inicio(), turno.fin(), otro.inicio(), otro.fin())));
		}
	}

	@Test
	void informaSoloElTramoSinCoberturaCuandoUnTurnoFijoCubreLaPrimeraParte() {
		var periodo = new PeriodoMensual(2026, 11);
		var plan = plan(periodo);
		var etiqueta = new EspecialidadRecurso(id("general"), "General");
		var primerProfesional = new ProfesionalRecurso(id("P1"), "P1", "", "Activo", List.of(etiqueta));
		var segundoProfesional = new ProfesionalRecurso(id("P2"), "P2", "", "Activo", List.of(etiqueta));
		var primeraSala = sala(plan, "R1", etiqueta);
		var segundaSala = sala(plan, "R2", etiqueta);
		var inicio = Instant.parse("2026-11-03T13:00:00Z");
		var mitad = inicio.plusSeconds(7200);
		var fin = mitad.plusSeconds(7200);
		var turnoFijo = new Turno(id("T1"), plan.id(), primerProfesional.id(), primeraSala.id(), etiqueta.id(),
				inicio, mitad, "draft", "", "", "", "");
		var instantanea = new Instantanea(plan, ZONA, List.of(new Requisito(etiqueta.id(), inicio, fin, 2)),
				List.of(new Ventana(segundoProfesional.id(), inicio, fin)), List.of(primerProfesional, segundoProfesional),
				List.of(primeraSala, segundaSala), List.of(turnoFijo), List.of(), List.of(), new Politica(360, 2160, 360), "", "");

		var resultado = new MotorGeneradorHorarios().resolver(instantanea, AHORA);
		assertEquals(EstadoSimulacion.INCOMPLETO, resultado.estado());
		assertEquals(1, resultado.asignaciones().size());
		assertEquals(segundaSala.id(), resultado.asignaciones().getFirst().idConsultorio());
		var falta = resultado.faltantes().getFirst();
		assertEquals(1, resultado.faltantes().size());
		assertEquals(LocalTime.of(10, 0), falta.horaInicio());
		assertEquals(LocalTime.of(12, 0), falta.horaFin());
		assertEquals(1, falta.cantidad());
		assertEquals(120L, resultado.minutosFaltantes());
	}

	private static ConsultorioArea sala(PlanMensual plan, String nombre, EspecialidadRecurso etiqueta) {
		return new ConsultorioArea(id(nombre), nombre, nombre, plan.idUnidad(), null, "Activo", false, List.of(etiqueta));
	}

	private static PlanMensual plan(PeriodoMensual periodo) {
		return new PlanMensual(id("plan"), id("area"), periodo.toString(), periodo.inicio(), periodo.fin(),
				ZONA.getId(), 1, "Borrador", id("autor"), AHORA, null, null, "");
	}

	private static List<EspecialidadRecurso> etiquetas(JsonNode fila) {
		return filas(fila, "actividades").stream()
				.map(actividad -> new EspecialidadRecurso(id(actividad.asString()), actividad.asString())).toList();
	}

	private static Turno turno(JsonNode fila, UUID plan) {
		return new Turno(id(texto(fila, "codigo")), plan, id(texto(fila, "profesional")), id(texto(fila, "consultorio")),
				id(texto(fila, "actividad")), hora(fila, "horaInicio"), hora(fila, "horaFin"), "approved", "", "", "", "");
	}

	private static Ventana ventana(JsonNode fila, String campo) {
		return new Ventana(id(texto(fila, campo)), hora(fila, "horaInicio"), hora(fila, "horaFin"));
	}

	private static Instant hora(JsonNode fila, String campo) {
		return TiempoProgramacion.resolver(LocalDate.parse(texto(fila, "fecha")), LocalTime.parse(texto(fila, campo)), ZONA);
	}

	private static UUID id(String clave) { return UUID.nameUUIDFromBytes(clave.getBytes(StandardCharsets.UTF_8)); }

	private static String texto(JsonNode nodo, String campo) { return nodo.get(campo).asString(); }

	private static List<JsonNode> filas(JsonNode nodo, String campo) {
		var filas = new ArrayList<JsonNode>();
		nodo.get(campo).forEach(filas::add);
		return filas;
	}
}
