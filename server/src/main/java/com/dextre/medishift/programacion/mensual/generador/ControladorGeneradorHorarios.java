package com.dextre.medishift.programacion.mensual.generador;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dextre.medishift.catalogos.AccesoCatalogos;
import com.dextre.medishift.catalogos.ValidadorCatalogos;
import com.dextre.medishift.programacion.RevisionesProgramacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Aplicacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EdicionInsumos;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Insumos;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Simulacion;

@RestController
@ConditionalOnProperty(name = "medishift.generador.habilitado", havingValue = "true")
@RequestMapping(value = "/api/planes-mensuales/{id}/generador", produces = MediaType.APPLICATION_JSON_VALUE)
public class ControladorGeneradorHorarios {
	private final AccesoCatalogos sesiones;
	private final ServicioInsumosGenerador insumos;
	private final ServicioGeneradorHorarios generador;

	public ControladorGeneradorHorarios(AccesoCatalogos sesiones, ServicioInsumosGenerador insumos,
			ServicioGeneradorHorarios generador) {
		this.sesiones = sesiones;
		this.insumos = insumos;
		this.generador = generador;
	}

	@GetMapping
	public ResponseEntity<Insumos> consultar(@PathVariable String id, HttpServletRequest solicitud) {
		var resultado = insumos.consultar(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(id));
		return ResponseEntity.ok().eTag(resultado.revision()).body(resultado);
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Insumos> actualizar(@PathVariable String id, @RequestBody EdicionInsumos entrada,
			@RequestHeader(value = "If-Match", required = false) String revision, HttpServletRequest solicitud) {
		var resultado = insumos.actualizar(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(id), RevisionesProgramacion.leerCondicion(revision), entrada);
		return ResponseEntity.ok().eTag(resultado.revision()).body(resultado);
	}

	@PostMapping("/simular")
	public Simulacion simular(@PathVariable String id,
			@RequestHeader(value = "If-Match", required = false) String revision, HttpServletRequest solicitud) {
		return generador.simular(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(id), RevisionesProgramacion.leerCondicion(revision));
	}

	@PostMapping("/propuestas/{idPropuesta}/aplicar")
	public Aplicacion aplicar(@PathVariable String id, @PathVariable String idPropuesta,
			@RequestHeader(value = "If-Match", required = false) String revision, HttpServletRequest solicitud) {
		return generador.aplicar(sesiones.obtenerInstitucion(solicitud), sesiones.obtenerCuenta(solicitud),
				ValidadorCatalogos.validarId(id), ValidadorCatalogos.validarId(idPropuesta),
				RevisionesProgramacion.leerCondicion(revision));
	}
}
