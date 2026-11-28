package com.dextre.medishift.programacion.mensual.generador;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.ReglasCargaProgramacion.TramoFaltante;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Faltante;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.ResultadoMotor;
import com.dextre.medishift.programacion.mensual.generador.ReglasGenerador.ClaveCarga;
import com.dextre.medishift.programacion.mensual.generador.ReglasGenerador.FranjaPendiente;
import com.google.ortools.Loader;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.IntervalVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;

@Component
public class MotorGeneradorHorarios {
	private static final Logger REGISTRO = LoggerFactory.getLogger(MotorGeneradorHorarios.class);
	private static final Duration LIMITE_CALCULO = Duration.ofSeconds(5);
	private static final int MAXIMO_CANDIDATOS = 20_000;

	static final int MAXIMO_FRANJAS_AREA = 1500;
	private final Semaphore cupo = new Semaphore(1);

	ResultadoMotor resolver(Instantanea instantanea, Instant ahora) {
		if (!cupo.tryAcquire()) {
			throw CatalogoException.noDisponible("Hay una simulación en curso. Vuelve a intentarlo en un momento.");
		}
		try {
			return calcular(instantanea, ahora);
		} finally {
			cupo.release();
		}
	}

	private ResultadoMotor calcular(Instantanea instantanea, Instant ahora) {
		long inicio = System.nanoTime();
		if (instantanea.demanda().isEmpty()) {
			return new ResultadoMotor(EstadoSimulacion.SIN_DEMANDA, List.of(), List.of(), 0L, transcurrido(inicio), false);
		}
		boolean porConsultorio = instantanea.demanda().stream().anyMatch(requisito -> requisito.consultorio() != null);
		int maximoFranjas = porConsultorio ? MAXIMO_FRANJAS_AREA : ValidadorInsumosGenerador.MAXIMO_FRANJAS;
		if (instantanea.demanda().size() > maximoFranjas) {
			throw CatalogoException.conflicto("demanda", "El piloto admite hasta " + maximoFranjas + " franjas requeridas.");
		}
		var reglas = new ReglasGenerador(instantanea);
		var franjas = reglas.franjasPendientes(ahora);
		if (franjas.isEmpty()) {
			return new ResultadoMotor(EstadoSimulacion.CUBIERTO, List.of(), List.of(), 0L, transcurrido(inicio), false);
		}
		long cantidad = franjas.stream().mapToLong(franja -> (long) franja.profesionales().size()
				* franja.consultorios().size()).sum();
		if (cantidad > MAXIMO_CANDIDATOS) {
			throw CatalogoException.conflicto("demanda",
					"Se superaron las 20 000 combinaciones del piloto. Revisa los médicos confirmados por bloque.");
		}
		if (cantidad == 0) return resultado(franjas, List.of(), instantanea.zona(), inicio, false);

		cargarMotor();
		var modelo = new Modelo(franjas, reglas, instantanea.zona());
		modelo.cp.minimize(modelo.deficit);
		long plazo = inicio + LIMITE_CALCULO.toNanos();
		var mejor = elegir(modelo, plazo);
		if (mejor == null) {
			return new ResultadoMotor(EstadoSimulacion.LIMITE, List.of(), List.of(), null, transcurrido(inicio), true);
		}
		long deficit = mejor.solucionador().value(modelo.deficit);
		if ((deficit > 0 && !mejor.optima()) || (deficit > 0 && !porConsultorio)) {
			return resultado(franjas, mejor.elegidos(), instantanea.zona(), inicio, !mejor.optima());
		}
		modelo.cp.addEquality(modelo.deficit, deficit);
		if (deficit > 0) {
			mejor = equilibrarConsultorios(instantanea, modelo, mejor, plazo);
			if (!mejor.optima()) return resultado(franjas, mejor.elegidos(), instantanea.zona(), inicio, true);
		}
		if (segundosRestantes(plazo) <= 0.1) {
			return resultado(franjas, mejor.elegidos(), instantanea.zona(), inicio, true);
		}
		modelo.preferirMenosTurnosYRepartir(instantanea.politica().minutosDiarios(), maximoFranjas);
		var equilibrada = elegir(modelo, plazo);
		return resultado(franjas, equilibrada == null ? mejor.elegidos() : equilibrada.elegidos(),
				instantanea.zona(), inicio, equilibrada == null || !equilibrada.optima());
	}

	private static Solucion equilibrarConsultorios(Instantanea datos, Modelo modelo, Solucion mejor, long plazo) {
		Map<UUID, Long> requeridos = new LinkedHashMap<>();
		for (var requisito : datos.demanda()) {
			if (modelo.salasConAlternativas.contains(requisito.consultorio())) {
				requeridos.merge(requisito.consultorio(), Duration.between(requisito.inicio(), requisito.fin()).toSeconds(), Long::sum);
			}
		}
		if (requeridos.size() < 2) return mejor;
		var porcentajes = EquilibrioConsultorios.porcentajesOrdenados(modelo.cp, requeridos, modelo.pendientesPorConsultorio);
		for (var porcentaje : porcentajes) {
			modelo.cp.maximize(porcentaje);
			var alternativa = elegir(modelo, plazo);
			if (alternativa == null) return new Solucion(mejor.elegidos(), mejor.solucionador(), false);
			mejor = alternativa;
			if (!mejor.optima()) return mejor;
			modelo.cp.addEquality(porcentaje, mejor.solucionador().value(porcentaje));
		}
		return mejor;
	}

	private static void cargarMotor() {
		try {
			Loader.loadNativeLibraries();
		} catch (LinkageError | RuntimeException fallo) {
			REGISTRO.error("No se pudieron cargar las bibliotecas de OR-Tools.", fallo);
			throw CatalogoException.noDisponible("El motor de horarios no está disponible en este servidor.");
		}
	}

	private static Solucion elegir(Modelo modelo, long plazo) {
		double segundos = segundosRestantes(plazo);
		if (segundos <= 0) return null;
		CpSolver solucionador = new CpSolver();
		solucionador.getParameters().setMaxTimeInSeconds(segundos).setNumSearchWorkers(1);
		CpSolverStatus estado = solucionador.solve(modelo.cp);
		if (estado == CpSolverStatus.UNKNOWN) return null;
		if (estado != CpSolverStatus.FEASIBLE && estado != CpSolverStatus.OPTIMAL) {
			REGISTRO.error("CP-SAT devolvió {} para el modelo de horarios.", estado);
			throw CatalogoException.noDisponible("El motor no pudo evaluar las reglas del borrador.");
		}
		var elegidos = modelo.candidatos.stream().filter(candidato -> solucionador.booleanValue(candidato.elegido())).toList();
		return new Solucion(elegidos, solucionador, estado == CpSolverStatus.OPTIMAL);
	}

	private static ResultadoMotor resultado(List<FranjaPendiente> franjas, List<Candidato> elegidos,
			ZoneId zona, long comienzo, boolean limite) {
		int[] cubiertos = new int[franjas.size()];
		elegidos.forEach(candidato -> cubiertos[candidato.franja()]++);
		List<Faltante> faltantes = new ArrayList<>();
		long segundosFaltantes = 0;
		for (int indice = 0; indice < franjas.size(); indice++) {
			var franja = franjas.get(indice);
			for (TramoFaltante tramo : franja.tramos()) {
				int faltan = tramo.cantidad() - cubiertos[indice];
				if (faltan > 0) {
					var instante = tramo.inicio().atZone(zona);
					faltantes.add(new Faltante(franja.requisito().especialidad(), instante.toLocalDate(),
							instante.toLocalTime(), tramo.fin().atZone(zona).toLocalTime(), faltan, franja.motivo(),
							franja.requisito().consultorio()));
					segundosFaltantes += segundos(tramo) * faltan;
				}
			}
		}
		EstadoSimulacion estado = faltantes.isEmpty() ? EstadoSimulacion.COMPLETO : EstadoSimulacion.INCOMPLETO;
		return new ResultadoMotor(estado, elegidos.stream().map(Candidato::turno).toList(),
				List.copyOf(faltantes), (segundosFaltantes + 59) / 60, transcurrido(comienzo), limite);
	}

	private static long segundos(TramoFaltante tramo) {
		return Math.max(1, Duration.between(tramo.inicio(), tramo.fin()).toSeconds());
	}

	private static double segundosRestantes(long plazo) { return (plazo - System.nanoTime()) / 1_000_000_000.0; }

	private static long transcurrido(long inicio) { return (System.nanoTime() - inicio) / 1_000_000; }

	private record Solucion(List<Candidato> elegidos, CpSolver solucionador, boolean optima) { }

	private record Candidato(int franja, SolicitudTurno turno, BoolVar elegido) { }

	private static final class Modelo {
		private final CpModel cp = new CpModel();
		private final LinearExprBuilder deficit = LinearExpr.newBuilder();
		private final List<Candidato> candidatos = new ArrayList<>();
		private final Map<UUID, LinearExprBuilder> cargaNueva = new LinkedHashMap<>();
		private final Set<UUID> salasConAlternativas = new HashSet<>();
		private final Map<UUID, LinearExprBuilder> pendientesPorConsultorio = new HashMap<>();
		private final ReglasGenerador reglas;

		Modelo(List<FranjaPendiente> franjas, ReglasGenerador reglas, ZoneId zona) {
			this.reglas = reglas;
			Map<UUID, List<IntervalVar>> ocupacionMedicos = new HashMap<>();
			Map<UUID, List<IntervalVar>> ocupacionSalas = new HashMap<>();
			Map<ClaveCarga, LinearExprBuilder> dias = new HashMap<>();
			Map<ClaveCarga, LinearExprBuilder> semanas = new HashMap<>();
			for (int indice = 0; indice < franjas.size(); indice++) {
				var franja = franjas.get(indice);
				var cantidad = LinearExpr.newBuilder();
				for (UUID profesional : franja.profesionales()) {
					for (UUID consultorio : franja.consultorios()) {
						BoolVar elegido = cp.newBoolVar("");
						var intervalo = cp.newOptionalFixedSizeIntervalVar(cp.newConstant(franja.requisito().inicio().getEpochSecond()),
								franja.minutos() * 60, elegido, "");
						ocupacionMedicos.computeIfAbsent(profesional, clave -> new ArrayList<>()).add(intervalo);
						ocupacionSalas.computeIfAbsent(consultorio, clave -> new ArrayList<>()).add(intervalo);
						dias.computeIfAbsent(new ClaveCarga(profesional, franja.fecha()), clave -> LinearExpr.newBuilder())
								.addTerm(elegido, franja.minutos());
						var lunes = TiempoProgramacion.inicioSemana(franja.fecha());
						semanas.computeIfAbsent(new ClaveCarga(profesional, lunes), clave -> LinearExpr.newBuilder())
								.addTerm(elegido, franja.minutos());
						cargaNueva.computeIfAbsent(profesional, clave -> LinearExpr.newBuilder()).addTerm(elegido, franja.minutos());
						cantidad.add(elegido);
						candidatos.add(new Candidato(indice, franja.asignar(profesional, consultorio, zona), elegido));
					}
				}
				cp.addLessOrEqual(cantidad, franja.maximoPendiente());
				UUID consultorio = franja.requisito().consultorio();
				if (consultorio != null && !franja.profesionales().isEmpty() && !franja.consultorios().isEmpty()) {
					salasConAlternativas.add(consultorio);
				}
				for (TramoFaltante tramo : franja.tramos()) {
					var vacantes = cp.newIntVar(0, tramo.cantidad(), "");
					cp.addGreaterOrEqual(LinearExpr.newBuilder().add(cantidad).add(vacantes), tramo.cantidad());
					deficit.addTerm(vacantes, segundos(tramo));
					if (consultorio != null) {
						pendientesPorConsultorio.computeIfAbsent(consultorio, clave -> LinearExpr.newBuilder())
								.addTerm(vacantes, segundos(tramo));
					}
				}
			}
			ocupacionMedicos.values().forEach(cp::addNoOverlap);
			ocupacionSalas.values().forEach(cp::addNoOverlap);
			dias.forEach((clave, total) -> cp.addLessOrEqual(total, reglas.minutosDia(clave.profesional(), clave.fecha())));
			semanas.forEach((clave, total) -> cp.addLessOrEqual(total, reglas.minutosSemana(clave.profesional(), clave.fecha())));
		}

		void preferirMenosTurnosYRepartir(int duracionJornada, int maximoFranjas) {
			Map<Long, List<UUID>> grupos = new LinkedHashMap<>();
			cargaNueva.keySet().forEach(medico -> grupos
					.computeIfAbsent(reglas.minutosDisponiblesEnMes(medico) / duracionJornada, clave -> new ArrayList<>()).add(medico));
			var objetivo = LinearExpr.newBuilder();
			long cota = 0;
			for (List<UUID> grupo : grupos.values()) {
				if (grupo.size() < 2) continue;
				long base = grupo.stream().mapToLong(reglas::minutosYaProgramados).max().orElse(0);
				long maximo = base + maximoFranjas * 1440L;
				var pico = cp.newIntVar(0, maximo, "");
				for (UUID medico : grupo) {
					cp.addLessOrEqual(LinearExpr.newBuilder().add(cargaNueva.get(medico))
							.add(reglas.minutosYaProgramados(medico)), pico);
				}
				objetivo.add(pico);
				cota += maximo;
			}
			long pesoTurno = cota + 1;
			candidatos.forEach(candidato -> objetivo.addTerm(candidato.elegido(), pesoTurno));
			cp.minimize(objetivo);
		}
	}
}
