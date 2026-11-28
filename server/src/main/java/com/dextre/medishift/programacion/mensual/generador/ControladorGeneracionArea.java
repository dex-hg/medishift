package com.dextre.medishift.programacion.mensual.generador;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dextre.medishift.catalogos.AccesoCatalogos;
import com.dextre.medishift.catalogos.ValidadorCatalogos;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.ValidadorPlanesMensuales;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.AplicacionArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Configuracion;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Solicitud;
import com.dextre.medishift.programacion.mensual.generador.DatosGeneracionArea.Vista;

@RestController
@ConditionalOnProperty(name = "medishift.generador.habilitado", havingValue = "true")
@RequestMapping(value = "/api/planificador/areas/{idArea}/generador", produces = MediaType.APPLICATION_JSON_VALUE)
public class ControladorGeneracionArea {
	private final AccesoCatalogos sesiones;
	private final ServicioInsumosArea insumos;
	private final ServicioGeneracionArea generador;

	public ControladorGeneracionArea(AccesoCatalogos sesiones, ServicioInsumosArea insumos, ServicioGeneracionArea generador) {
		this.sesiones = sesiones;
		this.insumos = insumos;
		this.generador = generador;
	}

	@GetMapping
	public Configuracion consultar(@PathVariable String idArea, @RequestParam String periodo, HttpServletRequest solicitud) {
		return insumos.consultar(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(idArea), ValidadorPlanesMensuales.periodo(periodo));
	}

	@PostMapping(value = "/simular", consumes = MediaType.APPLICATION_JSON_VALUE)
	public Vista simular(@PathVariable String idArea, @RequestBody Solicitud datos, HttpServletRequest solicitud) {
		return generador.simular(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(idArea), ValidadorPlanesMensuales.periodo(datos.periodo()), datos.patron());
	}

	@PostMapping("/propuestas/{id}/aplicar")
	public AplicacionArea aplicar(@PathVariable String idArea, @PathVariable String id,
			@RequestHeader(value = "If-Match", required = false) String revision, HttpServletRequest solicitud) {
		return generador.aplicar(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(idArea), ValidadorCatalogos.validarId(id),
				RevisionesProgramacion.leerCondicion(revision));
	}
}
