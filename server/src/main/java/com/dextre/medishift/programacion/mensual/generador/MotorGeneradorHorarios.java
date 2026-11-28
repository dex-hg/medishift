package com.dextre.medishift.programacion.mensual.generador;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

	ResultadoMotor resolver(Instantanea instantanea, Instant ahora) {
		long inicio = System.nanoTime();
		if (instantanea.demanda().isEmpty()) {
			return new ResultadoMotor(EstadoSimulacion.SIN_DEMANDA, List.of(), List.of(), 0L, transcurrido(inicio));
		}
		if (instantanea.demanda().size() > ValidadorInsumosGenerador.MAXIMO_FRANJAS) {
			throw CatalogoException.conflicto("demanda", "El piloto admite hasta 300 franjas requeridas por borrador.");
		}
		var reglas = new ReglasGenerador(instantanea);
		var franjas = reglas.franjasPendientes(ahora);
		if (franjas.isEmpty()) {
			return new ResultadoMotor(EstadoSimulacion.CUBIERTO, List.of(), List.of(), 0L, transcurrido(inicio));
		}
		long cantidad = franjas.stream().mapToLong(franja -> (long) franja.profesionales().size()
				* franja.consultorios().size()).sum();
		if (cantidad > MAXIMO_CANDIDATOS) {
			throw CatalogoException.conflicto("demanda",
					"El borrador supera las 20 000 combinaciones del piloto. Reduce las franjas o el alcance del área.");
		}
		if (cantidad == 0) return resultado(franjas, List.of(), instantanea.zona(), inicio);

		cargarMotor();
		var modelo = new Modelo(franjas, reglas, instantanea.zona());
		modelo.cp.minimize(modelo.deficit);
		long plazo = inicio + LIMITE_CALCULO.toNanos();
		var primera = elegir(modelo, plazo);
		if (primera == null) {
			return new ResultadoMotor(EstadoSimulacion.LIMITE, List.of(), List.of(), null, transcurrido(inicio));
		}
		var resultado = resultado(franjas, primera, instantanea.zona(), inicio);
		if (resultado.estado() == EstadoSimulacion.COMPLETO && segundosRestantes(plazo) > 0.1) {
			modelo.preferirMenosTurnosYRepartir(instantanea.politica().minutosDiarios());
			var segunda = elegir(modelo, plazo);
			if (segunda != null) return resultado(franjas, segunda, instantanea.zona(), inicio);
		}
		return new ResultadoMotor(resultado.estado(), resultado.asignaciones(), resultado.faltantes(),
				resultado.minutosFaltantes(), transcurrido(inicio));
	}

	private static void cargarMotor() {
		try {
			Loader.loadNativeLibraries();
		} catch (LinkageError | RuntimeException fallo) {
			REGISTRO.error("No se pudieron cargar las bibliotecas de OR-Tools.", fallo);
			throw CatalogoException.noDisponible("El motor de horarios no está disponible en este servidor.");
		}
	}

	private static List<Candidato> elegir(Modelo modelo, long plazo) {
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
		return modelo.candidatos.stream().filter(candidato -> solucionador.booleanValue(candidato.elegido())).toList();
	}

	private static ResultadoMotor resultado(List<FranjaPendiente> franjas, List<Candidato> elegidos,
			ZoneId zona, long comienzo) {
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
							instante.toLocalTime(), tramo.fin().atZone(zona).toLocalTime(), faltan, franja.motivo()));
					segundosFaltantes += segundos(tramo) * faltan;
				}
			}
		}
		EstadoSimulacion estado = faltantes.isEmpty() ? EstadoSimulacion.COMPLETO : EstadoSimulacion.INCOMPLETO;
		return new ResultadoMotor(estado, elegidos.stream().map(Candidato::turno).toList(),
				List.copyOf(faltantes), (segundosFaltantes + 59) / 60, transcurrido(comienzo));
	}

	private static long segundos(TramoFaltante tramo) {
		return Math.max(1, Duration.between(tramo.inicio(), tramo.fin()).toSeconds());
	}

	private static double segundosRestantes(long plazo) { return (plazo - System.nanoTime()) / 1_000_000_000.0; }

	private static long transcurrido(long inicio) { return (System.nanoTime() - inicio) / 1_000_000; }

	private record Candidato(int franja, SolicitudTurno turno, BoolVar elegido) { }

	private static final class Modelo {
		private final CpModel cp = new CpModel();
		private final LinearExprBuilder deficit = LinearExpr.newBuilder();
		private final List<Candidato> candidatos = new ArrayList<>();
		private final Map<UUID, LinearExprBuilder> cargaNueva = new LinkedHashMap<>();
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
				for (TramoFaltante tramo : franja.tramos()) {
					var vacantes = cp.newIntVar(0, tramo.cantidad(), "");
					cp.addGreaterOrEqual(LinearExpr.newBuilder().add(cantidad).add(vacantes), tramo.cantidad());
					deficit.addTerm(vacantes, segundos(tramo));
				}
			}
			ocupacionMedicos.values().forEach(cp::addNoOverlap);
			ocupacionSalas.values().forEach(cp::addNoOverlap);
			dias.forEach((clave, total) -> cp.addLessOrEqual(total, reglas.minutosDia(clave.profesional(), clave.fecha())));
			semanas.forEach((clave, total) -> cp.addLessOrEqual(total, reglas.minutosSemana(clave.profesional(), clave.fecha())));
		}

		void preferirMenosTurnosYRepartir(int duracionJornada) {
			cp.addEquality(deficit, 0);
			Map<Long, List<UUID>> grupos = new LinkedHashMap<>();
			cargaNueva.keySet().forEach(medico -> grupos
					.computeIfAbsent(reglas.minutosDisponiblesEnMes(medico) / duracionJornada, clave -> new ArrayList<>()).add(medico));
			var objetivo = LinearExpr.newBuilder();
			long cota = 0;
			for (List<UUID> grupo : grupos.values()) {
				if (grupo.size() < 2) continue;
				long base = grupo.stream().mapToLong(reglas::minutosYaProgramados).max().orElse(0);
				long maximo = base + ValidadorInsumosGenerador.MAXIMO_FRANJAS * 1440L;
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
