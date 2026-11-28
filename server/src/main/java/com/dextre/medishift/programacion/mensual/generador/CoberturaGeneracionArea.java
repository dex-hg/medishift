package com.dextre.medishift.programacion.mensual.generador;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.ReglasCargaProgramacion;
import com.dextre.medishift.programacion.ReglasCargaProgramacion.TramoFaltante;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.Area;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Consultorio;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Contexto;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Patron;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.RequisitoAnterior;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Resumen;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Faltante;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;

final class CoberturaGeneracionArea {
	private CoberturaGeneracionArea() { }

	static List<Requisito> requisitosGuardados(Contexto contexto) {
		return contexto.planes().stream().flatMap(vigente -> vigente.requisitos().stream())
				.map(RequisitoGuardado::requisito).filter(requisito -> requisito.consultorio() != null).toList();
	}

	static List<RequisitoGuardado> coberturaEditable(Contexto contexto, Patron patron, Instant ahora) {
		var editables = contexto.consultorios().stream().filter(Consultorio::editable).map(Consultorio::id).collect(Collectors.toSet());
		var excepciones = patron.excepciones().stream()
				.map(excepcion -> new FechaConsultorio(excepcion.idConsultorio(), excepcion.fecha())).collect(Collectors.toSet());
		return contexto.planes().stream().flatMap(vigente -> vigente.requisitos().stream()).filter(fila -> {
			Requisito requisito = fila.requisito();
			return editables.contains(requisito.consultorio()) && (requisito.inicio().isAfter(ahora)
					|| excepciones.contains(new FechaConsultorio(requisito.consultorio(), requisito.inicio().atZone(contexto.zona()).toLocalDate())));
		}).toList();
	}

	static List<Requisito> combinar(Contexto contexto, List<RequisitoGuardado> editables, List<Requisito> nuevos) {
		var reemplazados = editables.stream().map(RequisitoGuardado::requisito).collect(Collectors.toSet());
		var alcance = new ArrayList<>(requisitosGuardados(contexto).stream().filter(fila -> !reemplazados.contains(fila)).toList());
		alcance.addAll(nuevos);
		return alcance;
	}

	static List<Turno> turnosDelArea(Contexto contexto, List<SolicitudTurno> propuestas) {
		var planes = contexto.planes().stream().filter(vigente -> vigente.plan() != null)
				.collect(Collectors.toMap(vigente -> vigente.idUnidad(), vigente -> vigente.plan().id()));
		var pertenece = contexto.consultorios().stream().collect(Collectors.toMap(Consultorio::id, Consultorio::idUnidad));
		var idsPlanes = new HashSet<>(planes.values());
		var turnos = new ArrayList<>(contexto.turnos().stream().filter(turno -> idsPlanes.contains(turno.horario())).toList());
		for (SolicitudTurno solicitud : propuestas) {
			turnos.add(turno(solicitud, planes.get(pertenece.get(solicitud.idConsultorio())), contexto.zona()));
		}
		return turnos;
	}

	static Turno turno(SolicitudTurno solicitud, UUID plan, ZoneId zona) {
		return new Turno(UUID.randomUUID(), plan, solicitud.idProfesional(), solicitud.idConsultorio(),
				solicitud.idEspecialidad(), TiempoProgramacion.resolver(solicitud.fecha(), solicitud.horaInicio(), zona),
				TiempoProgramacion.resolver(solicitud.fecha(), solicitud.horaFin(), zona), "draft",
				solicitud.observacion(), "", "", "");
	}

	static List<Resumen> resumir(List<Requisito> requisitos, List<Turno> turnos, List<Faltante> diagnosticos, ZoneId zona) {
		var ocupaciones = turnos.stream().collect(Collectors.groupingBy(Turno::consultorio));
		var motivos = diagnosticos.stream().filter(fila -> fila.idConsultorio() != null)
				.collect(Collectors.toMap(fila -> new Clave(fila.idConsultorio(), fila.fecha(), fila.horaInicio()),
						Faltante::motivo, (primero, segundo) -> primero));
		var porSala = requisitos.stream().collect(Collectors.groupingBy(Requisito::consultorio, LinkedHashMap::new, Collectors.toList()));
		List<Resumen> resultado = new ArrayList<>();
		porSala.forEach((sala, franjas) -> {
			List<Faltante> faltantes = new ArrayList<>();
			int cubiertos = 0;
			for (Requisito requisito : franjas) {
				var tramos = ReglasCargaProgramacion.faltantesCobertura(ocupaciones.getOrDefault(sala, List.of()), requisito);
				if (tramos.isEmpty()) cubiertos++;
				for (TramoFaltante tramo : tramos) {
					var inicio = tramo.inicio().atZone(zona);
					String motivo = motivos.getOrDefault(new Clave(sala, inicio.toLocalDate(), inicio.toLocalTime()),
							"Falta asignar un médico a esta franja.");
					faltantes.add(faltante(requisito, tramo, zona, motivo));
				}
			}
			faltantes.sort(Comparator.comparing(Faltante::fecha).thenComparing(Faltante::horaInicio));
			resultado.add(new Resumen(sala, franjas.size(), cubiertos, List.copyOf(faltantes)));
		});
		return List.copyOf(resultado);
	}

	static List<RequisitoAnterior> coberturaAnterior(Contexto contexto, List<Turno> turnos) {
		var nombres = contexto.unidades().stream().collect(Collectors.toMap(Area::id, Area::nombre));
		List<RequisitoAnterior> pendientes = new ArrayList<>();
		for (var plan : contexto.planes()) {
			if (plan.plan() == null) continue;
			var asignaciones = turnos.stream().filter(turno -> plan.plan().id().equals(turno.horario())).toList();
			for (var fila : plan.requisitos()) {
				Requisito requisito = fila.requisito();
				if (requisito.consultorio() != null) continue;
				for (var tramo : ReglasCargaProgramacion.faltantesCobertura(asignaciones, requisito)) {
					pendientes.add(new RequisitoAnterior(nombres.get(plan.idUnidad()),
							faltante(requisito, tramo, contexto.zona(), "Cobertura pendiente del plan anterior.")));
				}
			}
		}
		return pendientes;
	}

	private static Faltante faltante(Requisito requisito, TramoFaltante tramo, ZoneId zona, String motivo) {
		var inicio = tramo.inicio().atZone(zona);
		return new Faltante(requisito.especialidad(), inicio.toLocalDate(), inicio.toLocalTime(),
				tramo.fin().atZone(zona).toLocalTime(), tramo.cantidad(), motivo, requisito.consultorio());
	}

	private record FechaConsultorio(UUID consultorio, LocalDate fecha) { }
	private record Clave(UUID consultorio, LocalDate fecha, LocalTime inicio) { }
}
