package com.dextre.medishift.programacion.mensual.generador;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.dextre.medishift.cuenta.DatosConfiguracion.Politica;
import com.dextre.medishift.programacion.DatosProgramacion.EspecialidadRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.Area;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.ConsultorioArea;
import com.dextre.medishift.programacion.mensual.DatosPlanesMensuales.PlanMensual;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Faltante;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

public final class DatosGeneracionArea {
	private DatosGeneracionArea() { }

	public record Horario(LocalTime horaInicio, LocalTime horaFin, UUID idEtiqueta, List<UUID> medicos) { }
	public record BloqueSemanal(List<DayOfWeek> dias, List<UUID> consultorios, Horario horario) { }
	public record Excepcion(UUID idConsultorio, LocalDate fecha, List<Horario> horarios) { }
	public record Patron(List<BloqueSemanal> semana, List<Excepcion> excepciones, List<UUID> cerrados) { }
	public record Solicitud(String periodo, Patron patron) { }

	public record Consultorio(UUID id, UUID idUnidad, String unidad, String codigo, String nombre,
			List<EspecialidadRecurso> especialidades, String estadoPlan, boolean editable) { }
	public record Resumen(UUID idConsultorio, int requeridos, int cubiertos, List<Faltante> faltantes) { }
	public record RequisitoAnterior(String unidad, Faltante faltante) { }
	public record Configuracion(Patron patron, List<Consultorio> consultorios, List<Resumen> cobertura,
			List<RequisitoAnterior> coberturaAnterior) { }

	public record Vista(UUID id, String revision, Instant venceEn, EstadoSimulacion estado, boolean calculoLimitado,
			List<SolicitudTurno> asignaciones, List<Resumen> cobertura, List<RequisitoAnterior> coberturaAnterior) { }
	public record AplicacionArea(int cantidad) { }

	record PlanVigente(UUID idUnidad, PlanMensual plan, List<RequisitoGuardado> requisitos) { }
	record Contexto(PeriodoMensual periodo, ZoneId zona, List<Area> unidades, List<ConsultorioArea> salas,
			List<Consultorio> consultorios, List<PlanVigente> planes, List<ProfesionalRecurso> profesionales,
			List<Turno> turnos, List<Ventana> ausencias, List<Ventana> bloqueos, Politica politica, Patron patronAnterior) { }
	record Preparacion(Contexto contexto, Instantanea datos) { }
	record PropuestaArea(UUID id, String revision, LocalDate periodo, Instant venceEn, Patron patron,
			List<SolicitudTurno> asignaciones, Integer cantidadAplicada) { }
	record Franjas(List<Requisito> requisitos, Map<Requisito, Set<UUID>> medicos, List<Ventana> disponibilidad) { }
}
