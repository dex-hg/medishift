package com.dextre.medishift.programacion.mensual.generador;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.dextre.medishift.acceso.ServicioAccesoMensual;
import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.catalogos.RepositorioEspecialidades;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.ReglasCargaProgramacion;
import com.dextre.medishift.programacion.RepositorioRecursosProgramacion;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.Area;
import com.dextre.medishift.programacion.mensual.DatosPlanesMensuales.PlanMensual;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.RepositorioAreasPlanificacion;
import com.dextre.medishift.programacion.mensual.RepositorioPlanificador;
import com.dextre.medishift.programacion.mensual.RepositorioPlanesMensuales;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.DisponibilidadGuardada;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EdicionInsumos;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Insumos;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.PropuestaGuardada;

import tools.jackson.databind.json.JsonMapper;

@Service
public class ServicioInsumosGenerador {
	private final ServicioAccesoMensual acceso;
	private final RepositorioEspecialidades exclusiones;
	private final RepositorioPlanesMensuales planes;
	private final RepositorioAreasPlanificacion areas;
	private final RepositorioPlanificador calendario;
	private final RepositorioRecursosProgramacion recursos;
	private final ReglasCargaProgramacion carga;
	private final RepositorioGenerador datos;
	private final JsonMapper json;

	public ServicioInsumosGenerador(ServicioAccesoMensual acceso, RepositorioEspecialidades exclusiones,
			RepositorioPlanesMensuales planes, RepositorioAreasPlanificacion areas, RepositorioPlanificador calendario,
			RepositorioRecursosProgramacion recursos, ReglasCargaProgramacion carga, RepositorioGenerador datos,
			JsonMapper json) {
		this.acceso = acceso;
		this.exclusiones = exclusiones;
		this.planes = planes;
		this.areas = areas;
		this.calendario = calendario;
		this.recursos = recursos;
		this.carga = carga;
		this.datos = datos;
		this.json = json;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Insumos consultar(UUID institucion, UUID actor, UUID idPlan) {
		Contexto contexto = borrador(institucion, actor, idPlan);
		return vista(contexto, leer(institucion, contexto));
	}

	@Transactional
	public Insumos actualizar(UUID institucion, UUID actor, UUID idPlan, String revision, EdicionInsumos entrada) {
		ValidadorInsumosGenerador.estructura(entrada);
		exclusiones.bloquearInstitucion(institucion);
		Contexto contexto = borrador(institucion, actor, idPlan);
		Registrados actual = leer(institucion, contexto);
		RevisionesProgramacion.comprobar(revision, revision(contexto, actual));
		Set<UUID> activos = recursos.profesionales(institucion).stream()
				.filter(persona -> "Activo".equals(persona.estado())).map(ProfesionalRecurso::id)
				.collect(Collectors.toSet());
		Instant ahora = Instant.now();
		var demanda = ValidadorInsumosGenerador.demanda(entrada.demanda(), actual.demanda(),
				new HashSet<>(contexto.area().idsEtiquetas()), contexto.periodo(), contexto.zona(), ahora);
		var disponibles = ValidadorInsumosGenerador.disponibilidades(entrada.disponibilidades(), actual.disponibilidades(),
				activos, contexto.periodo(), contexto.zona(), ahora);
		Registrados nuevos = new Registrados(demanda, disponibles);
		if (cambiaron(actual, nuevos)) {
			actualizarFilas(institucion, idPlan, actual, nuevos);
			exclusiones.auditar(institucion, actor, "insumos_generador", idPlan, "update",
					json.writeValueAsString(actual), json.writeValueAsString(nuevos));
		}
		Contexto actualizado = borrador(institucion, actor, idPlan);
		return vista(actualizado, leer(institucion, actualizado));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Instantanea instantanea(UUID institucion, UUID actor, UUID idPlan) {
		Contexto contexto = borrador(institucion, actor, idPlan);
		calendario.verificarEsquema();
		var semanas = contexto.periodo().iniciosSemanas();
		Instant inicio = semanas.getFirst().atStartOfDay(contexto.zona()).toInstant();
		Instant fin = semanas.getLast().plusDays(7).atStartOfDay(contexto.zona()).toInstant();
		Registrados registrados = leer(institucion, contexto);
		var profesionales = recursos.profesionales(institucion);
		var consultorios = calendario.consultorios(institucion).stream()
				.filter(sala -> contexto.plan().idUnidad().equals(sala.idArea())).toList();
		var turnos = calendario.vecinos(institucion, inicio, fin, null);
		var ausencias = datos.ausencias(institucion, inicio, fin);
		var bloqueos = datos.bloqueos(institucion, inicio, fin);
		var politica = carga.politica(institucion);
		String revisionInsumos = revision(contexto, registrados);
		String huella = RevisionesProgramacion.resumir(revisionInsumos, contexto.area().revision(),
				profesionales, consultorios, turnos, ausencias, bloqueos, politica);
		return new Instantanea(contexto.plan(), contexto.zona(),
				registrados.demanda().stream().map(RequisitoGuardado::requisito).toList(),
				registrados.disponibilidades().stream().map(DisponibilidadGuardada::ventana).toList(),
				profesionales, consultorios, turnos, ausencias, bloqueos, politica, revisionInsumos, huella);
	}

	@Transactional
	void registrarPropuesta(UUID institucion, UUID actor, UUID idPlan, PropuestaGuardada propuesta, Instant ahora) {
		exclusiones.bloquearInstitucion(institucion);
		RevisionesProgramacion.comprobar(propuesta.revision(), instantanea(institucion, actor, idPlan).revision());
		datos.guardarPropuesta(institucion, actor, idPlan, propuesta, ahora);
	}

	private Contexto borrador(UUID institucion, UUID actor, UUID idPlan) {
		acceso.exigirAdministrador(institucion, actor);
		datos.verificarEsquema();
		planes.verificarEsquema();
		PlanMensual plan = planes.buscarPlan(institucion, idPlan);
		if (!"Borrador".equals(plan.estado())) {
			throw CatalogoException.conflicto("estado", "El generador requiere un mes en borrador.");
		}
		Area area = areas.buscar(institucion, plan.idUnidad());
		if (!"Activo".equals(area.estado())) {
			throw CatalogoException.conflicto("idArea", "Selecciona un área o subárea activa.");
		}
		return new Contexto(plan, area, ZoneId.of(plan.zonaHoraria()), PeriodoMensual.analizar(plan.periodo()));
	}

	private Registrados leer(UUID institucion, Contexto contexto) {
		return new Registrados(datos.demanda(institucion, contexto.plan().id()), datos.disponibilidades(institucion,
				contexto.periodo().inicioInstantaneo(contexto.zona()), contexto.periodo().finExclusivoInstantaneo(contexto.zona())));
	}

	private static String revision(Contexto contexto, Registrados registrados) {
		return RevisionesProgramacion.resumir(contexto.plan().revision(), registrados.demanda(), registrados.disponibilidades());
	}

	private static Insumos vista(Contexto contexto, Registrados registrados) {
		return new Insumos(revision(contexto, registrados),
				registrados.demanda().stream().map(fila -> ValidadorInsumosGenerador.vista(fila, contexto.zona())).toList(),
				registrados.disponibilidades().stream().map(fila -> ValidadorInsumosGenerador.vista(fila, contexto.zona())).toList());
	}

	private static boolean cambiaron(Registrados actual, Registrados nuevos) {
		return !Set.copyOf(actual.demanda()).equals(Set.copyOf(nuevos.demanda()))
				|| !Set.copyOf(actual.disponibilidades()).equals(Set.copyOf(nuevos.disponibilidades()));
	}

	private void actualizarFilas(UUID institucion, UUID idPlan, Registrados actual, Registrados nuevos) {
		Set<RequisitoGuardado> demandaAnterior = Set.copyOf(actual.demanda());
		Set<RequisitoGuardado> demandaNueva = Set.copyOf(nuevos.demanda());
		Set<DisponibilidadGuardada> disponibilidadAnterior = Set.copyOf(actual.disponibilidades());
		Set<DisponibilidadGuardada> disponibilidadNueva = Set.copyOf(nuevos.disponibilidades());
		demandaAnterior.stream().filter(fila -> !demandaNueva.contains(fila))
				.forEach(fila -> datos.retirarDemanda(institucion, idPlan, fila.id()));
		demandaNueva.stream().filter(fila -> !demandaAnterior.contains(fila))
				.forEach(fila -> datos.insertarDemanda(institucion, idPlan, fila));
		disponibilidadAnterior.stream().filter(fila -> !disponibilidadNueva.contains(fila))
				.forEach(fila -> datos.retirarDisponibilidad(institucion, fila.id()));
		disponibilidadNueva.stream().filter(fila -> !disponibilidadAnterior.contains(fila))
				.forEach(fila -> datos.insertarDisponibilidad(institucion, fila));
	}

	private record Contexto(PlanMensual plan, Area area, ZoneId zona, PeriodoMensual periodo) { }

	private record Registrados(List<RequisitoGuardado> demanda, List<DisponibilidadGuardada> disponibilidades) { }
}
