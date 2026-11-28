package com.dextre.medishift.programacion.mensual.generador;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.dextre.medishift.acceso.ServicioAccesoMensual;
import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.catalogos.RepositorioEspecialidades;
import com.dextre.medishift.programacion.ReglasCargaProgramacion;
import com.dextre.medishift.programacion.RepositorioProgramacion;
import com.dextre.medishift.programacion.RepositorioRecursosProgramacion;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.Area;
import com.dextre.medishift.programacion.mensual.DatosPlanesMensuales.PlanMensual;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.RepositorioAreasPlanificacion;
import com.dextre.medishift.programacion.mensual.RepositorioPlanificador;
import com.dextre.medishift.programacion.mensual.RepositorioPlanesMensuales;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Configuracion;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Consultorio;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Contexto;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Patron;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.PlanVigente;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Preparacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.PropuestaArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;

@Service
public class ServicioInsumosArea {
	private final ServicioAccesoMensual acceso;
	private final RepositorioEspecialidades exclusiones;
	private final RepositorioPlanesMensuales planes;
	private final RepositorioAreasPlanificacion areas;
	private final RepositorioPlanificador calendario;
	private final RepositorioProgramacion horarios;
	private final RepositorioRecursosProgramacion recursos;
	private final ReglasCargaProgramacion carga;
	private final RepositorioGeneracionArea repositorio;
	private final RepositorioGenerador datosComunes;

	public ServicioInsumosArea(ServicioAccesoMensual acceso, RepositorioEspecialidades exclusiones,
			RepositorioPlanesMensuales planes, RepositorioAreasPlanificacion areas, RepositorioPlanificador calendario,
			RepositorioProgramacion horarios, RepositorioRecursosProgramacion recursos, ReglasCargaProgramacion carga,
			RepositorioGeneracionArea repositorio, RepositorioGenerador datosComunes) {
		this.acceso = acceso;
		this.exclusiones = exclusiones;
		this.planes = planes;
		this.areas = areas;
		this.calendario = calendario;
		this.horarios = horarios;
		this.recursos = recursos;
		this.carga = carga;
		this.repositorio = repositorio;
		this.datosComunes = datosComunes;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Configuracion consultar(UUID institucion, UUID actor, UUID area, PeriodoMensual periodo) {
		Contexto contexto = contexto(institucion, actor, area, periodo);
		var requisitos = CoberturaGeneracionArea.requisitosGuardados(contexto);
		var turnos = CoberturaGeneracionArea.turnosDelArea(contexto, List.of());
		return new Configuracion(contexto.patronAnterior(), contexto.consultorios(),
				CoberturaGeneracionArea.resumir(requisitos, turnos, List.of(), contexto.zona()),
				CoberturaGeneracionArea.coberturaAnterior(contexto, turnos));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Preparacion preparar(UUID institucion, UUID actor, UUID area, PeriodoMensual periodo, Patron patron, Instant ahora) {
		Contexto contexto = contexto(institucion, actor, area, periodo);
		var franjas = ValidadorPatronArea.expandir(patron, contexto, ahora);
		var planesFijos = contexto.planes().stream().filter(item -> item.plan() != null)
				.map(item -> item.plan().id()).collect(Collectors.toSet());
		String revision = RevisionesProgramacion.resumir(area, periodo, contexto.zona(), contexto.unidades(),
				contexto.consultorios(), contexto.planes(), contexto.profesionales(), contexto.turnos(), contexto.ausencias(),
				contexto.bloqueos(), contexto.politica(), contexto.patronAnterior(), patron, franjas.requisitos());
		return new Preparacion(contexto, new Instantanea(periodo.inicio(), periodo.fin(), planesFijos, contexto.zona(),
				franjas.requisitos(), franjas.disponibilidad(), contexto.profesionales(), contexto.salas(), contexto.turnos(),
				contexto.ausencias(), contexto.bloqueos(), contexto.politica(), "", revision, franjas.medicos()));
	}

	@Transactional
	void registrar(UUID institucion, UUID actor, UUID area, PeriodoMensual periodo, PropuestaArea propuesta, Instant ahora) {
		exclusiones.bloquearInstitucion(institucion);
		RevisionesProgramacion.comprobar(propuesta.revision(),
				preparar(institucion, actor, area, periodo, propuesta.patron(), Instant.now()).datos().revision());
		datosComunes.retirarPropuestasVencidas(institucion, ahora);
		repositorio.guardarPropuesta(institucion, actor, area, propuesta, ahora);
	}

	private Contexto contexto(UUID institucion, UUID actor, UUID identificador, PeriodoMensual periodo) {
		acceso.exigirAdministrador(institucion, actor);
		if (!calendario.generadorAreaDisponible()) {
			throw CatalogoException.noDisponible("Instala la migración V012 antes de generar por área.");
		}
		Area raiz = areas.buscar(institucion, identificador);
		if (!"Activo".equals(raiz.estado())) {
			throw CatalogoException.conflicto("idArea", "Selecciona un área o subárea activa.");
		}
		List<Area> unidades = new ArrayList<>();
		unidades.add(raiz);
		unidades.addAll(areas.listar(institucion).stream().filter(unidad ->
				raiz.id().equals(unidad.idAreaPadre()) && "Activo".equals(unidad.estado())).toList());
		Map<UUID, Area> porId = new HashMap<>();
		Map<UUID, PlanMensual> porUnidad = new HashMap<>();
		var vigentes = new ArrayList<PlanVigente>();
		for (Area unidad : unidades) {
			porId.put(unidad.id(), unidad);
			PlanMensual plan = planes.planes(institucion, unidad.id(), periodo).stream()
					.filter(item -> List.of("Borrador", "Pendiente", "Aprobado").contains(item.estado()))
					.findFirst().orElse(null);
			porUnidad.put(unidad.id(), plan);
			vigentes.add(new PlanVigente(unidad.id(), plan,
					plan == null ? List.of() : repositorio.requisitos(institucion, plan.id())));
		}
		var salas = calendario.consultorios(institucion).stream()
				.filter(sala -> "Activo".equals(sala.estado()) && porId.containsKey(sala.idArea())).toList();
		var consultorios = salas.stream().map(sala -> {
			PlanMensual plan = porUnidad.get(sala.idArea());
			return new Consultorio(sala.id(), sala.idArea(), porId.get(sala.idArea()).nombre(), sala.codigo(), sala.nombre(),
					sala.especialidades(), plan == null ? null : plan.estado(), plan == null || "Borrador".equals(plan.estado()));
		}).toList();
		var zona = horarios.zona(institucion);
		var semanas = periodo.iniciosSemanas();
		Instant inicio = semanas.getFirst().atStartOfDay(zona).toInstant();
		Instant fin = semanas.getLast().plusDays(7).atStartOfDay(zona).toInstant();
		return new Contexto(periodo, zona, List.copyOf(unidades), salas, consultorios, List.copyOf(vigentes),
				recursos.profesionales(institucion), calendario.vecinos(institucion, inicio, fin, null),
				datosComunes.ausencias(institucion, inicio, fin), datosComunes.bloqueos(institucion, inicio, fin),
				carga.politica(institucion), repositorio.ultimoPatron(institucion, identificador, periodo.inicio()));
	}
}
