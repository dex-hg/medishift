package com.dextre.medishift.programacion.mensual.generador;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Consultorio;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Contexto;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Franjas;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Horario;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Patron;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

final class ValidadorPatronArea {
	private ValidadorPatronArea() { }

	static Franjas expandir(Patron patron, Contexto contexto, Instant ahora) {
		comprobarEstructura(patron);
		var salas = contexto.consultorios().stream().filter(Consultorio::editable)
				.collect(Collectors.toMap(Consultorio::id, Function.identity(), (primera, segunda) -> primera, LinkedHashMap::new));
		if (salas.isEmpty()) {
			throw CatalogoException.conflicto("estado", "El área carece de consultorios con un mes editable.");
		}
		var medicos = contexto.profesionales().stream().filter(persona -> "Activo".equals(persona.estado()))
				.collect(Collectors.toMap(ProfesionalRecurso::id, Function.identity()));
		var cerrados = elementosUnicos(patron.cerrados(), "consultorios", "Revisa los consultorios marcados sin atención.");
		cerrados.forEach(id -> salaEditable(salas, id));
		var porSemana = semana(patron, salas, medicos, cerrados);
		var porFecha = excepciones(patron, contexto, salas, medicos, cerrados);

		for (var sala : salas.values()) {
			if (!cerrados.contains(sala.id()) && !porSemana.containsKey(sala.id())
					&& porFecha.entrySet().stream().noneMatch(entrada -> entrada.getKey().consultorio().equals(sala.id())
							&& !entrada.getValue().isEmpty())) {
				throw invalido("consultorios", "Indica cuándo atiende " + sala.codigo() + " o márcalo sin atención este mes.");
			}
		}
		return materializar(contexto, salas, cerrados, porSemana, porFecha, ahora);
	}

	private static Map<UUID, List<HorarioSemanal>> semana(Patron patron, Map<UUID, Consultorio> salas,
			Map<UUID, ProfesionalRecurso> medicos, Set<UUID> cerrados) {
		Map<UUID, List<HorarioSemanal>> porSemana = new HashMap<>();
		for (var bloque : patron.semana()) {
			if (bloque == null) throw invalido("semana", "Completa cada fila de la semana tipo.");
			var dias = elementosUnicos(bloque.dias(), "semana", "Selecciona días válidos para el bloque.");
			var consultorios = elementosUnicos(bloque.consultorios(), "semana", "Selecciona consultorios para el bloque.");
			if (dias.isEmpty() || consultorios.isEmpty()) {
				throw invalido("semana", "Selecciona al menos un día y un consultorio por bloque.");
			}
			for (UUID id : consultorios) {
				Consultorio sala = salaEditable(salas, id);
				exigirSalaAbierta(cerrados, sala);
				validarHorario(bloque.horario(), sala, medicos);
				var horarios = porSemana.computeIfAbsent(id, clave -> new ArrayList<>());
				dias.forEach(dia -> horarios.add(new HorarioSemanal(dia, bloque.horario())));
			}
		}
		return porSemana;
	}

	private static Map<FechaConsultorio, List<Horario>> excepciones(Patron patron, Contexto contexto,
			Map<UUID, Consultorio> salas, Map<UUID, ProfesionalRecurso> medicos, Set<UUID> cerrados) {
		Map<FechaConsultorio, List<Horario>> excepciones = new HashMap<>();
		for (var excepcion : patron.excepciones()) {
			if (excepcion == null || excepcion.fecha() == null || !contexto.periodo().contiene(excepcion.fecha())
					|| excepcion.horarios() == null) {
				throw invalido("excepciones", "Cada excepción debe indicar una fecha del mes y su horario o cierre.");
			}
			Consultorio sala = salaEditable(salas, excepcion.idConsultorio());
			exigirSalaAbierta(cerrados, sala);
			excepcion.horarios().forEach(horario -> validarHorario(horario, sala, medicos));
			var clave = new FechaConsultorio(sala.id(), excepcion.fecha());
			if (excepciones.putIfAbsent(clave, excepcion.horarios()) != null) {
				throw invalido("excepciones", "Registra una sola excepción por consultorio y fecha.");
			}
		}
		return excepciones;
	}

	private static Franjas materializar(Contexto contexto, Map<UUID, Consultorio> salas, Set<UUID> cerrados,
			Map<UUID, List<HorarioSemanal>> semana, Map<FechaConsultorio, List<Horario>> excepciones, Instant ahora) {
		Map<Requisito, Set<UUID>> requisitos = new LinkedHashMap<>();
		Set<Ventana> ventanas = new LinkedHashSet<>();
		for (Consultorio sala : salas.values()) {
			if (cerrados.contains(sala.id())) continue;
			for (LocalDate fecha = contexto.periodo().inicio(); contexto.periodo().contiene(fecha); fecha = fecha.plusDays(1)) {
				LocalDate dia = fecha;
				var horarios = excepciones.get(new FechaConsultorio(sala.id(), dia));
				boolean tieneExcepcion = horarios != null;
				if (!tieneExcepcion) {
					horarios = semana.getOrDefault(sala.id(), List.of()).stream()
							.filter(entrada -> entrada.dia() == dia.getDayOfWeek()).map(HorarioSemanal::horario).toList();
				}
				Instant anterior = null;
				for (Horario horario : horarios.stream().sorted(Comparator.comparing(Horario::horaInicio)).toList()) {
					Instant inicio = TiempoProgramacion.resolver(dia, horario.horaInicio(), contexto.zona());
					Instant fin = TiempoProgramacion.resolver(dia, horario.horaFin(), contexto.zona());
					if (anterior != null && inicio.isBefore(anterior)) {
						throw invalido("semana", "Los bloques de " + sala.codigo() + " se cruzan el " + dia + ".");
					}
					anterior = fin;
					if (!inicio.isAfter(ahora) && !tieneExcepcion) continue;
					var requisito = new Requisito(horario.idEtiqueta(), inicio, fin, 1, null, sala.id());
					requisitos.put(requisito, Set.copyOf(horario.medicos()));
					if (inicio.isAfter(ahora)) horario.medicos().forEach(medico -> ventanas.add(new Ventana(medico, inicio, fin)));
					if (requisitos.size() > MotorGeneradorHorarios.MAXIMO_FRANJAS_AREA) {
						throw invalido("semana", "La semana tipo supera 1500 franjas en el mes.");
					}
				}
			}
		}
		return new Franjas(List.copyOf(requisitos.keySet()), requisitos, List.copyOf(ventanas));
	}

	private static void validarHorario(Horario horario, Consultorio sala, Map<UUID, ProfesionalRecurso> medicos) {
		if (horario == null || !minutosValidos(horario.horaInicio()) || !minutosValidos(horario.horaFin())
				|| !horario.horaFin().isAfter(horario.horaInicio())) {
			throw invalido("horario", "La hora de fin debe ser posterior a la de inicio y quedar en la misma fecha.");
		}
		if (sala.especialidades().stream().noneMatch(etiqueta -> etiqueta.id().equals(horario.idEtiqueta()))) {
			throw invalido("especialidad", "Selecciona una especialidad compatible con " + sala.codigo() + ".");
		}
		for (UUID id : elementosUnicos(horario.medicos(), "medicos", "Revisa los médicos confirmados.")) {
			var medico = medicos.get(id);
			if (medico == null || medico.especialidades().stream().noneMatch(etiqueta -> etiqueta.id().equals(horario.idEtiqueta()))) {
				throw invalido("medicos", "Confirma médicos activos con la especialidad del bloque.");
			}
		}
	}

	private static boolean minutosValidos(LocalTime hora) {
		return hora != null && hora.getSecond() == 0 && hora.getNano() == 0;
	}

	private static void comprobarEstructura(Patron patron) {
		if (patron == null || patron.semana() == null || patron.excepciones() == null || patron.cerrados() == null) {
			throw invalido("semana", "Envía la semana tipo, las excepciones y los consultorios sin atención.");
		}
	}

	private static Consultorio salaEditable(Map<UUID, Consultorio> salas, UUID id) {
		Consultorio sala = salas.get(id);
		if (sala == null) throw invalido("consultorios", "Selecciona consultorios editables del área.");
		return sala;
	}

	private static void exigirSalaAbierta(Set<UUID> cerrados, Consultorio sala) {
		if (cerrados.contains(sala.id())) {
			throw invalido("consultorios", sala.codigo() + " está marcado sin atención este mes.");
		}
	}

	private static <T> Set<T> elementosUnicos(List<T> valores, String campo, String mensaje) {
		if (valores == null) throw invalido(campo, mensaje);
		Set<T> resultado = new HashSet<>();
		for (T valor : valores) {
			if (valor == null || !resultado.add(valor)) throw invalido(campo, mensaje);
		}
		return resultado;
	}

	private static CatalogoException invalido(String campo, String mensaje) {
		return new CatalogoException(HttpStatus.BAD_REQUEST, mensaje, Map.of(campo, mensaje));
	}

	private record FechaConsultorio(UUID consultorio, LocalDate fecha) { }
	private record HorarioSemanal(java.time.DayOfWeek dia, Horario horario) { }
}
