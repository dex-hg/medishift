package com.dextre.medishift.programacion.mensual.generador;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dextre.medishift.acceso.ServicioAccesoMensual;
import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.catalogos.RepositorioEspecialidades;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.SolicitudTurno;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.RepositorioPlanificador;
import com.dextre.medishift.programacion.mensual.RepositorioPlanesMensuales;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.AplicacionArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Consultorio;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Contexto;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Patron;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.PropuestaArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Vista;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;

import tools.jackson.databind.json.JsonMapper;

@Service
public class ServicioGeneracionArea {
	private static final Duration VIGENCIA = Duration.ofMinutes(15);

	private final ServicioAccesoMensual acceso;
	private final RepositorioEspecialidades exclusiones;
	private final ServicioInsumosArea insumos;
	private final MotorGeneradorHorarios motor;
	private final RepositorioGeneracionArea repositorio;
	private final RepositorioPlanificador calendario;
	private final RepositorioPlanesMensuales planes;
	private final JsonMapper json;

	public ServicioGeneracionArea(ServicioAccesoMensual acceso, RepositorioEspecialidades exclusiones,
			ServicioInsumosArea insumos, MotorGeneradorHorarios motor, RepositorioGeneracionArea repositorio,
			RepositorioPlanificador calendario, RepositorioPlanesMensuales planes, JsonMapper json) {
		this.acceso = acceso;
		this.exclusiones = exclusiones;
		this.insumos = insumos;
		this.motor = motor;
		this.repositorio = repositorio;
		this.calendario = calendario;
		this.planes = planes;
		this.json = json;
	}

	public Vista simular(UUID institucion, UUID actor, UUID area, PeriodoMensual periodo, Patron patron) {
		Instant ahora = Instant.now();
		var preparacion = insumos.preparar(institucion, actor, area, periodo, patron, ahora);
		Contexto contexto = preparacion.contexto();
		var resultado = motor.resolver(preparacion.datos(), ahora);
		var editables = CoberturaGeneracionArea.coberturaEditable(contexto, patron, ahora);
		var requisitos = CoberturaGeneracionArea.combinar(contexto, editables, preparacion.datos().demanda());
		var turnos = CoberturaGeneracionArea.turnosDelArea(contexto, resultado.asignaciones());
		var cobertura = CoberturaGeneracionArea.resumir(requisitos, turnos, resultado.faltantes(), contexto.zona());
		var anteriores = CoberturaGeneracionArea.coberturaAnterior(contexto, turnos);
		boolean cambian = !mismosRequisitos(editables, preparacion.datos().demanda());
		boolean hayCobertura = cobertura.stream().anyMatch(sala -> sala.cubiertos() > 0);
		boolean puedeGuardar = resultado.estado() != EstadoSimulacion.LIMITE &&
				(!resultado.asignaciones().isEmpty() || cambian && (hayCobertura || !editables.isEmpty()));
		EstadoSimulacion estado = resultado.estado();
		if (estado != EstadoSimulacion.LIMITE && (cobertura.stream().anyMatch(sala -> sala.cubiertos() < sala.requeridos())
				|| !anteriores.isEmpty())) estado = EstadoSimulacion.INCOMPLETO;
		if (!puedeGuardar) {
			return new Vista(null, null, null, estado, resultado.calculoLimitado(), resultado.asignaciones(), cobertura, anteriores);
		}
		Instant registrada = Instant.now();
		var propuesta = new PropuestaArea(UUID.randomUUID(), preparacion.datos().revision(), periodo.inicio(),
				registrada.plus(VIGENCIA), patron, resultado.asignaciones(), null);
		insumos.registrar(institucion, actor, area, periodo, propuesta, registrada);
		return new Vista(propuesta.id(), propuesta.revision(), propuesta.venceEn(), estado, resultado.calculoLimitado(),
				resultado.asignaciones(), cobertura, anteriores);
	}

	@Transactional
	public AplicacionArea aplicar(UUID institucion, UUID actor, UUID area, UUID id, String revision) {
		exclusiones.bloquearInstitucion(institucion);
		acceso.exigirAdministrador(institucion, actor);
		if (!calendario.generadorAreaDisponible()) {
			throw CatalogoException.noDisponible("Instala V012 para guardar el horario del área.");
		}
		var propuesta = repositorio.buscarPropuesta(institucion, actor, area, id);
		RevisionesProgramacion.comprobar(revision, propuesta.revision());
		if (propuesta.cantidadAplicada() != null) return new AplicacionArea(propuesta.cantidadAplicada());
		Instant ahora = Instant.now();
		if (!propuesta.venceEn().isAfter(ahora)) {
			throw CatalogoException.conflicto("propuesta", "La propuesta venció. Vuelve a generar el horario.");
		}
		var periodo = new PeriodoMensual(propuesta.periodo().getYear(), propuesta.periodo().getMonthValue());
		var preparacion = insumos.preparar(institucion, actor, area, periodo, propuesta.patron(), ahora);
		RevisionesProgramacion.comprobar(propuesta.revision(), preparacion.datos().revision());
		new ReglasGenerador(preparacion.datos()).exigirLoteValido(propuesta.asignaciones(), ahora);
		var editables = CoberturaGeneracionArea.coberturaEditable(preparacion.contexto(), propuesta.patron(), ahora);
		int cantidad = guardar(institucion, actor, preparacion.contexto(), editables, preparacion.datos().demanda(),
				propuesta.asignaciones());
		repositorio.marcarAplicada(institucion, id, cantidad);
		return new AplicacionArea(cantidad);
	}

	private int guardar(UUID institucion, UUID actor, Contexto contexto, List<RequisitoGuardado> editables,
			List<Requisito> requisitos, List<SolicitudTurno> asignaciones) {
		var pertenencia = contexto.consultorios().stream().collect(Collectors.toMap(Consultorio::id, Consultorio::idUnidad));
		var anterioresPorUnidad = editables.stream()
				.collect(Collectors.groupingBy(fila -> pertenencia.get(fila.requisito().consultorio())));
		var esperadosPorUnidad = requisitos.stream().collect(Collectors.groupingBy(fila -> pertenencia.get(fila.consultorio())));
		var turnosPorUnidad = asignaciones.stream()
				.collect(Collectors.groupingBy(fila -> pertenencia.get(fila.idConsultorio())));

		List<Turno> turnos = new ArrayList<>();
		for (var vigente : contexto.planes()) {
			UUID unidad = vigente.idUnidad();
			var anteriores = anterioresPorUnidad.getOrDefault(unidad, List.of());
			var esperados = esperadosPorUnidad.getOrDefault(unidad, List.of());
			var solicitudes = turnosPorUnidad.getOrDefault(unidad, List.of());
			boolean cambian = !mismosRequisitos(anteriores, esperados);
			if (!cambian && solicitudes.isEmpty()) continue;
			var plan = vigente.plan();
			if (plan == null) {
				plan = planes.crearBorrador(institucion, actor, unidad, contexto.periodo());
				planes.registrarCreacion(institucion, actor, plan.id(), false);
			}
			UUID idPlan = plan.id();
			if (cambian) {
				repositorio.cambiarRequisitos(institucion, idPlan, anteriores, esperados);
				exclusiones.auditar(institucion, actor, "coverage_requirement", idPlan, "update",
						json.writeValueAsString(anteriores), json.writeValueAsString(esperados));
			}
			solicitudes.forEach(solicitud -> turnos.add(CoberturaGeneracionArea.turno(solicitud, idPlan, contexto.zona())));
		}
		calendario.insertarLote(institucion, actor, turnos);
		return turnos.size();
	}

	private static boolean mismosRequisitos(List<RequisitoGuardado> anteriores, List<Requisito> nuevos) {
		return Set.copyOf(anteriores.stream().map(RequisitoGuardado::requisito).toList()).equals(Set.copyOf(nuevos));
	}
}
