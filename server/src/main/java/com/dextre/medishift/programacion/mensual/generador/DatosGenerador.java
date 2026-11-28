package com.dextre.medishift.programacion.mensual.generador;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.dextre.medishift.cuenta.DatosConfiguracion.Politica;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.ConsultorioArea;
import com.dextre.medishift.programacion.mensual.DatosPlanesMensuales.PlanMensual;

public final class DatosGenerador {
	private DatosGenerador() { }

	public record Franja(UUID id, UUID idEtiqueta, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin,
			BigDecimal cantidad) { }

	public record Disponibilidad(UUID id, UUID idProfesional, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin) { }

	public record EdicionInsumos(List<Franja> demanda, List<Disponibilidad> disponibilidades) { }

	public record Insumos(String revision, List<Franja> demanda, List<Disponibilidad> disponibilidades) { }

	record RequisitoGuardado(UUID id, Requisito requisito) { }

	record DisponibilidadGuardada(UUID id, Ventana ventana) { }

	record Ventana(UUID recurso, Instant inicio, Instant fin) { }

	record Instantanea(LocalDate fechaInicio, LocalDate fechaFin, Set<UUID> planesFijos, ZoneId zona,
			List<Requisito> demanda, List<Ventana> disponibilidad, List<ProfesionalRecurso> profesionales,
			List<ConsultorioArea> consultorios, List<Turno> turnos, List<Ventana> ausencias, List<Ventana> bloqueos,
			Politica politica, String revisionInsumos, String revision, Map<Requisito, Set<UUID>> medicosPorFranja) {
		Instantanea(PlanMensual plan, ZoneId zona, List<Requisito> demanda, List<Ventana> disponibilidad,
				List<ProfesionalRecurso> profesionales, List<ConsultorioArea> consultorios, List<Turno> turnos,
				List<Ventana> ausencias, List<Ventana> bloqueos, Politica politica, String revisionInsumos, String revision) {
			this(plan.fechaInicio(), plan.fechaFin(), Set.of(plan.id()), zona, demanda, disponibilidad, profesionales,
					consultorios, turnos, ausencias, bloqueos, politica, revisionInsumos, revision, Map.of());
		}
	}

	public record Faltante(UUID idEtiqueta, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin,
			int cantidad, String motivo, UUID idConsultorio) { }

	public enum EstadoSimulacion { SIN_DEMANDA, CUBIERTO, COMPLETO, INCOMPLETO, LIMITE }

	record ResultadoMotor(EstadoSimulacion estado, List<SolicitudTurno> asignaciones, List<Faltante> faltantes,
			Long minutosFaltantes, long duracionMs, boolean calculoLimitado) { }

	public record Simulacion(UUID id, String revision, Instant venceEn, EstadoSimulacion estado,
			List<SolicitudTurno> asignaciones, List<Faltante> faltantes, Long minutosFaltantes, long duracionMs) { }

	record PropuestaGuardada(UUID id, String revision, Instant venceEn, List<SolicitudTurno> asignaciones,
			Integer cantidadAplicada) { }

	public record Aplicacion(int cantidad) { }
}
