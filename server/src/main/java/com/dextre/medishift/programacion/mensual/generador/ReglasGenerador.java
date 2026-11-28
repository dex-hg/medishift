package com.dextre.medishift.programacion.mensual.generador;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.dextre.medishift.catalogos.CatalogoException;

import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.ReglasCargaProgramacion;
import com.dextre.medishift.programacion.ReglasCargaProgramacion.TramoFaltante;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.ConsultorioArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

final class ReglasGenerador {
	private final Instantanea datos;
	private final Map<UUID, List<Ventana>> disponibilidades;
	private final Map<UUID, List<Ventana>> ausencias;
	private final Map<UUID, List<Ventana>> bloqueos;
	private final Map<UUID, List<Turno>> turnosPorProfesional;
	private final Map<UUID, List<Turno>> turnosPorConsultorio;
	private final Map<ClaveCarga, Long> diaLibre = new HashMap<>();
	private final Map<ClaveCarga, Long> semanaLibre = new HashMap<>();

	ReglasGenerador(Instantanea datos) {
		this.datos = datos;
		disponibilidades = datos.disponibilidad().stream().sorted(Comparator.comparing(Ventana::inicio))
				.collect(Collectors.groupingBy(Ventana::recurso));
		ausencias = datos.ausencias().stream().collect(Collectors.groupingBy(Ventana::recurso));
		bloqueos = datos.bloqueos().stream().collect(Collectors.groupingBy(Ventana::recurso));
		turnosPorProfesional = datos.turnos().stream().collect(Collectors.groupingBy(Turno::profesional));
		turnosPorConsultorio = datos.turnos().stream().collect(Collectors.groupingBy(Turno::consultorio));
	}

	List<FranjaPendiente> franjasPendientes(Instant ahora) {
		var fijos = datos.turnos().stream().filter(turno -> datos.planesFijos().contains(turno.horario())).toList();
		var porConsultorio = fijos.stream().collect(Collectors.groupingBy(Turno::consultorio));
		List<FranjaPendiente> pendientes = new ArrayList<>();
		for (Requisito requisito : datos.demanda()) {
			UUID consultorio = requisito.consultorio();
			if (consultorio == null) {
				var faltantes = ReglasCargaProgramacion.faltantesCobertura(fijos, requisito);
				if (!faltantes.isEmpty()) pendientes.add(preparar(requisito, faltantes, ahora, null));
				continue;
			}
			var confirmados = datos.medicosPorFranja().getOrDefault(requisito, Set.of());
			for (TramoFaltante tramo : ReglasCargaProgramacion.faltantesCobertura(
					porConsultorio.getOrDefault(consultorio, List.of()), requisito)) {
				var hueco = new Requisito(requisito.especialidad(), tramo.inicio(), tramo.fin(), tramo.cantidad(),
						requisito.observacion(), consultorio);
				pendientes.add(preparar(hueco, List.of(tramo), ahora, confirmados));
			}
		}
		return List.copyOf(pendientes);
	}

	private FranjaPendiente preparar(Requisito requisito, List<TramoFaltante> tramos, Instant ahora, Set<UUID> confirmados) {
		var inicio = requisito.inicio().atZone(datos.zona());
		var fin = requisito.fin().atZone(datos.zona());
		var fecha = inicio.toLocalDate();
		var franja = new FranjaPendiente(requisito, tramos, fecha, List.of(), List.of(), "");
		if (!requisito.inicio().isAfter(ahora)) {
			return franja.motivo("La franja ya empezó y tiene cobertura pendiente.");
		}
		if (fecha.isBefore(datos.fechaInicio()) || fecha.isAfter(datos.fechaFin())
				|| !fecha.equals(fin.toLocalDate()) || !fin.toLocalTime().isAfter(inicio.toLocalTime())
				|| inicio.getSecond() != 0 || fin.getSecond() != 0 || inicio.getNano() != 0 || fin.getNano() != 0) {
			return franja.motivo("El piloto usa franjas diurnas dentro del mes, con horas expresadas en minutos.");
		}

		long minutos = franja.minutos();
		var compatibles = datos.profesionales().stream()
				.filter(persona -> "Activo".equals(persona.estado()) && persona.especialidades().stream()
						.anyMatch(etiqueta -> etiqueta.id().equals(requisito.especialidad())))
				.map(ProfesionalRecurso::id).toList();
		if (compatibles.isEmpty()) return franja.motivo("No hay profesionales activos con la etiqueta requerida.");
		var disponibles = compatibles.stream().filter(profesional ->
				confirmados == null ? disponible(profesional, requisito) : confirmados.contains(profesional)).toList();
		if (disponibles.isEmpty()) return franja.motivo("Falta confirmar disponibilidad de médicos compatibles para esta franja.");
		var libres = disponibles.stream().filter(profesional -> !interfiere(ausencias, profesional, requisito)
				&& !ocupado(turnosPorProfesional, profesional, requisito)).toList();
		if (libres.isEmpty()) return franja.motivo("Los profesionales disponibles tienen un permiso aprobado o un turno simultáneo.");
		var conCarga = libres.stream().filter(profesional -> minutos <= minutosDia(profesional, fecha)
				&& minutos <= minutosSemana(profesional, TiempoProgramacion.inicioSemana(fecha))).toList();
		if (conCarga.isEmpty()) return franja.motivo("Los profesionales disponibles alcanzan el límite diario o semanal.");

		var consultorios = datos.consultorios().stream()
				.filter(sala -> requisito.consultorio() == null || requisito.consultorio().equals(sala.id()))
				.filter(sala -> "Activo".equals(sala.estado()) && sala.especialidades().stream()
						.anyMatch(etiqueta -> etiqueta.id().equals(requisito.especialidad())))
				.map(ConsultorioArea::id).toList();
		if (consultorios.isEmpty()) return franja.motivo("El área carece de un consultorio activo compatible con la etiqueta.");
		var salasLibres = consultorios.stream().filter(sala -> !ocupado(turnosPorConsultorio, sala, requisito)
				&& !interfiere(bloqueos, sala, requisito)).toList();
		if (salasLibres.isEmpty()) return franja.motivo(requisito.consultorio() == null
				? "Los consultorios compatibles están ocupados o bloqueados." : "El consultorio está ocupado o bloqueado.");

		String motivo = Math.min(conCarga.size(), salasLibres.size()) < franja.maximoPendiente()
				? "Hay menos profesionales o consultorios libres que puestos simultáneos requeridos."
				: "Otros turnos compiten por los mismos profesionales, consultorios o minutos de jornada.";
		return new FranjaPendiente(requisito, tramos, fecha, conCarga, salasLibres, motivo);
	}

	void exigirLoteValido(List<SolicitudTurno> propuestas, Instant ahora) {
		if (propuestas.isEmpty()) return;
		Map<SolicitudTurno, FranjaPendiente> candidatas = new HashMap<>();
		for (FranjaPendiente franja : franjasPendientes(ahora)) {
			for (UUID medico : franja.profesionales()) {
				for (UUID consultorio : franja.consultorios()) {
					candidatas.put(franja.asignar(medico, consultorio, datos.zona()), franja);
				}
			}
		}
		Map<ClaveCarga, Long> dias = new HashMap<>();
		Map<ClaveCarga, Long> semanas = new HashMap<>();
		List<Turno> lote = new ArrayList<>();
		for (SolicitudTurno propuesta : propuestas) {
			FranjaPendiente franja = candidatas.remove(propuesta);
			if (franja == null) throw propuestaInvalida();
			UUID medico = propuesta.idProfesional();
			LocalDate fecha = propuesta.fecha();
			LocalDate lunes = TiempoProgramacion.inicioSemana(fecha);
			if (dias.merge(new ClaveCarga(medico, fecha), franja.minutos(), Long::sum) > minutosDia(medico, fecha)
					|| semanas.merge(new ClaveCarga(medico, lunes), franja.minutos(), Long::sum) > minutosSemana(medico, lunes)) {
				throw propuestaInvalida();
			}
			lote.add(CoberturaGeneracionArea.turno(propuesta, null, datos.zona()));
		}
		exigirSinCruces(lote, Turno::profesional);
		exigirSinCruces(lote, Turno::consultorio);
	}

	private static void exigirSinCruces(List<Turno> lote, Function<Turno, UUID> recurso) {
		Map<UUID, Instant> finales = new HashMap<>();
		for (Turno turno : lote.stream().sorted(Comparator.comparing(Turno::inicio)).toList()) {
			Instant finAnterior = finales.put(recurso.apply(turno), turno.fin());
			if (finAnterior != null && turno.inicio().isBefore(finAnterior)) throw propuestaInvalida();
		}
	}

	private static CatalogoException propuestaInvalida() {
		return CatalogoException.conflicto("propuesta", "Una asignación dejó de cumplir las reglas. Vuelve a generar el horario.");
	}

	private boolean disponible(UUID profesional, Requisito requisito) {
		Instant hasta = requisito.inicio();
		for (Ventana ventana : disponibilidades.getOrDefault(profesional, List.of())) {
			if (ventana.inicio().isAfter(hasta)) break;
			if (ventana.fin().isAfter(hasta)) hasta = ventana.fin();
			if (!hasta.isBefore(requisito.fin())) return true;
		}
		return false;
	}

	private static boolean ocupado(Map<UUID, List<Turno>> turnos, UUID recurso, Requisito requisito) {
		return turnos.getOrDefault(recurso, List.of()).stream().anyMatch(turno ->
				TiempoProgramacion.seSuperponen(turno.inicio(), turno.fin(), requisito.inicio(), requisito.fin()));
	}

	private static boolean interfiere(Map<UUID, List<Ventana>> ventanas, UUID recurso, Requisito requisito) {
		return ventanas.getOrDefault(recurso, List.of()).stream().anyMatch(ventana ->
				TiempoProgramacion.seSuperponen(ventana.inicio(), ventana.fin(), requisito.inicio(), requisito.fin()));
	}

	long minutosDia(UUID profesional, LocalDate fecha) {
		return diaLibre.computeIfAbsent(new ClaveCarga(profesional, fecha), clave ->
				libres(profesional, fecha, fecha.plusDays(1), datos.politica().minutosDiarios()));
	}

	long minutosSemana(UUID profesional, LocalDate lunes) {
		return semanaLibre.computeIfAbsent(new ClaveCarga(profesional, lunes), clave ->
				libres(profesional, lunes, lunes.plusDays(7), datos.politica().minutosSemanales()));
	}

	private long libres(UUID profesional, LocalDate inicio, LocalDate fin, long limite) {
		return Math.max(0, Duration.ofMinutes(limite).minus(ocupacion(profesional, inicio, fin)).toMinutes());
	}

	long minutosYaProgramados(UUID profesional) {
		return ocupacion(profesional, datos.fechaInicio(), datos.fechaFin().plusDays(1)).toMinutes();
	}

	long minutosDisponiblesEnMes(UUID profesional) {
		Instant hasta = Instant.MIN;
		long minutos = 0;
		for (Ventana ventana : disponibilidades.getOrDefault(profesional, List.of())) {
			if (ventana.fin().isAfter(hasta)) {
				Instant desde = ventana.inicio().isAfter(hasta) ? ventana.inicio() : hasta;
				minutos += ChronoUnit.MINUTES.between(desde, ventana.fin());
				hasta = ventana.fin();
			}
		}
		return minutos;
	}

	private Duration ocupacion(UUID profesional, LocalDate inicio, LocalDate fin) {
		Instant desde = inicio.atStartOfDay(datos.zona()).toInstant();
		Instant hasta = fin.atStartOfDay(datos.zona()).toInstant();
		return turnosPorProfesional.getOrDefault(profesional, List.of()).stream()
				.map(turno -> TiempoProgramacion.duracionDentro(turno.inicio(), turno.fin(), desde, hasta))
				.reduce(Duration.ZERO, Duration::plus);
	}

	record ClaveCarga(UUID profesional, LocalDate fecha) { }

	record FranjaPendiente(Requisito requisito, List<TramoFaltante> tramos, LocalDate fecha,
			List<UUID> profesionales, List<UUID> consultorios, String motivo) {
		FranjaPendiente motivo(String valor) {
			return new FranjaPendiente(requisito, tramos, fecha, profesionales, consultorios, valor);
		}

		long minutos() { return ChronoUnit.MINUTES.between(requisito.inicio(), requisito.fin()); }

		int maximoPendiente() { return tramos.stream().mapToInt(TramoFaltante::cantidad).max().orElse(0); }

		SolicitudTurno asignar(UUID profesional, UUID consultorio, java.time.ZoneId zona) {
			return new SolicitudTurno(profesional, consultorio, requisito.especialidad(), fecha,
					requisito.inicio().atZone(zona).toLocalTime(), requisito.fin().atZone(zona).toLocalTime(), "");
		}
	}
}
