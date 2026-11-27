package com.dextre.medishift.programacion.mensual.generador;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dextre.medishift.acceso.ServicioAccesoMensual;
import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.catalogos.RepositorioEspecialidades;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.ServicioPlanificador;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Aplicacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.PropuestaGuardada;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Simulacion;

@Service
public class ServicioGeneradorHorarios {
	private static final Duration VIGENCIA = Duration.ofMinutes(15);
	private final Semaphore calculos = new Semaphore(1);
	private final ServicioAccesoMensual acceso;
	private final RepositorioEspecialidades exclusiones;
	private final ServicioInsumosGenerador insumos;
	private final RepositorioGenerador datos;
	private final ServicioPlanificador planificador;
	private final MotorGeneradorHorarios motor;

	public ServicioGeneradorHorarios(ServicioAccesoMensual acceso, RepositorioEspecialidades exclusiones,
			ServicioInsumosGenerador insumos, RepositorioGenerador datos, ServicioPlanificador planificador,
			MotorGeneradorHorarios motor) {
		this.acceso = acceso;
		this.exclusiones = exclusiones;
		this.insumos = insumos;
		this.datos = datos;
		this.planificador = planificador;
		this.motor = motor;
	}

	public Simulacion simular(UUID institucion, UUID actor, UUID idPlan, String revision) {
		acceso.exigirAdministrador(institucion, actor);
		if (!calculos.tryAcquire()) {
			throw CatalogoException.noDisponible("Hay una simulación en curso. Vuelve a intentarlo en un momento.");
		}
		try {
			var estado = insumos.instantanea(institucion, actor, idPlan);
			RevisionesProgramacion.comprobar(revision, estado.revisionInsumos());
			var resultado = motor.resolver(estado, Instant.now());
			if (resultado.estado() != EstadoSimulacion.COMPLETO) {
				return new Simulacion(null, null, null, resultado.estado(), resultado.asignaciones(),
						resultado.faltantes(), resultado.minutosFaltantes(), resultado.duracionMs());
			}
			Instant ahora = Instant.now();
			var propuesta = new PropuestaGuardada(UUID.randomUUID(), estado.revision(), ahora.plus(VIGENCIA),
					resultado.asignaciones(), null);
			insumos.registrarPropuesta(institucion, actor, idPlan, propuesta, ahora);
			return new Simulacion(propuesta.id(), propuesta.revision(), propuesta.venceEn(), resultado.estado(),
					resultado.asignaciones(), resultado.faltantes(), resultado.minutosFaltantes(), resultado.duracionMs());
		} finally {
			calculos.release();
		}
	}

	@Transactional
	public Aplicacion aplicar(UUID institucion, UUID actor, UUID idPlan, UUID idPropuesta, String revision) {
		exclusiones.bloquearInstitucion(institucion);
		acceso.exigirAdministrador(institucion, actor);
		datos.verificarEsquema();
		var propuesta = datos.buscarPropuesta(institucion, actor, idPlan, idPropuesta);
		RevisionesProgramacion.comprobar(revision, propuesta.revision());
		if (propuesta.cantidadAplicada() != null) return new Aplicacion(propuesta.cantidadAplicada());
		if (!propuesta.venceEn().isAfter(Instant.now())) {
			throw CatalogoException.conflicto("propuesta", "La propuesta venció. Vuelve a simular el horario.");
		}
		var estado = insumos.instantanea(institucion, actor, idPlan);
		RevisionesProgramacion.comprobar(propuesta.revision(), estado.revision());
		int cantidad = planificador.aplicarTurnosGenerados(institucion, actor, idPlan, propuesta.asignaciones());
		datos.marcarAplicada(institucion, idPropuesta, cantidad);
		return new Aplicacion(cantidad);
	}
}
