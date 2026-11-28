package com.dextre.medishift.programacion;

import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.cuenta.DatosConfiguracion.Politica;
import com.dextre.medishift.cuenta.RepositorioConfiguracion;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.DatosProgramacion.Turno;

@Component
public class ReglasCargaProgramacion {

	private final int horasDiarias;
	private final int horasSemanales;
	private final RepositorioConfiguracion configuracion;

	@Autowired
	public ReglasCargaProgramacion(RepositorioConfiguracion configuracion) {
		this.horasDiarias = 6;
		this.horasSemanales = 36;
		this.configuracion = configuracion;
	}

	/** Constructor de reglas aisladas; las operaciones web consultan siempre la institución. */
	public ReglasCargaProgramacion(int horasDiarias, int horasSemanales) {
		if (horasDiarias < 1 || horasSemanales < 1) {
			throw new IllegalArgumentException("Los límites de programación deben ser positivos.");
		}
		this.horasDiarias = horasDiarias;
		this.horasSemanales = horasSemanales;
		this.configuracion = null;
	}

	public Politica politica(UUID institucion) { return configuracion.institucion(institucion).politica(); }

	public void validarHoras(UUID institucion, List<Turno> propuestos, List<Turno> aprobados, LocalDate lunes, ZoneId zona) {
		validarHoras(propuestos, aprobados, lunes, zona, politica(institucion));
	}

	public void validarHoras(List<Turno> propuestos, List<Turno> aprobados, LocalDate lunes, ZoneId zona) {
		validarHoras(propuestos, aprobados, lunes, zona, new Politica(horasDiarias * 60, horasSemanales * 60, 360));
	}

	public void validarHoras(List<Turno> propuestos, List<Turno> aprobados, LocalDate lunes, ZoneId zona, Politica politica) {
		Set<UUID> profesionales = new HashSet<>();
		propuestos.forEach(turno -> profesionales.add(turno.profesional()));
		List<Turno> todos = new ArrayList<>(propuestos);
		todos.addAll(aprobados);
		for (UUID profesional : profesionales) {
			Duration semanal = Duration.ZERO;
			for (int dia = 0; dia < 7; dia++) {
				LocalDate fecha = lunes.plusDays(dia);
				Instant inicioDia = fecha.atStartOfDay(zona).toInstant();
				Instant finDia = fecha.plusDays(1).atStartOfDay(zona).toInstant();
				Duration diaria = Duration.ZERO;
				for (Turno turno : todos) {
					if (turno.profesional().equals(profesional)) {
						diaria = diaria.plus(TiempoProgramacion.duracionDentro(turno.inicio(), turno.fin(), inicioDia, finDia));
					}
				}
				if (diaria.compareTo(Duration.ofMinutes(politica.minutosDiarios())) > 0) {
					throw CatalogoException.conflicto("horaFin", "El profesional supera el máximo institucional de "
							+ politica.minutosDiarios() + " minutos diarios el " + fecha + ".");
				}
				semanal = semanal.plus(diaria);
			}
			if (semanal.compareTo(Duration.ofMinutes(politica.minutosSemanales())) > 0) {
				throw CatalogoException.conflicto("horaFin", "El profesional supera el máximo institucional de "
						+ politica.minutosSemanales() + " minutos semanales.");
			}
		}
	}

	public void validarCobertura(List<Turno> turnos, List<Requisito> requisitos) {
		for (Requisito requisito : requisitos) {
			if (!faltantesCobertura(turnos, requisito).isEmpty()) {
				throw CatalogoException.conflicto("cobertura", "El horario no cubre la cantidad requerida de profesionales"
						+ " para una etiqueta durante todo su intervalo.");
			}
		}
	}

	public static List<TramoFaltante> faltantesCobertura(List<Turno> turnos, Requisito requisito) {
		TreeSet<Instant> limites = new TreeSet<>();
		limites.add(requisito.inicio());
		limites.add(requisito.fin());
		List<Turno> aplicables = turnos.stream().filter(turno -> turno.especialidad().equals(requisito.especialidad())
				&& (requisito.consultorio() == null || requisito.consultorio().equals(turno.consultorio()))
				&& TiempoProgramacion.seSuperponen(turno.inicio(), turno.fin(), requisito.inicio(), requisito.fin())).toList();
		for (Turno turno : aplicables) {
			limites.add(turno.inicio().isAfter(requisito.inicio()) ? turno.inicio() : requisito.inicio());
			limites.add(turno.fin().isBefore(requisito.fin()) ? turno.fin() : requisito.fin());
		}
		List<Instant> tramos = new ArrayList<>(limites);
		List<TramoFaltante> faltantes = new ArrayList<>();
		for (int indice = 0; indice + 1 < tramos.size(); indice++) {
			Instant inicio = tramos.get(indice);
			Instant fin = tramos.get(indice + 1);
			long cantidad = aplicables.stream().filter(turno -> !turno.inicio().isAfter(inicio) && !turno.fin().isBefore(fin))
					.map(Turno::profesional).distinct().count();
			if (cantidad < requisito.cantidad()) {
				faltantes.add(new TramoFaltante(inicio, fin, requisito.cantidad() - (int) cantidad));
			}
		}
		return faltantes;
	}

	public record TramoFaltante(Instant inicio, Instant fin, int cantidad) { }

}
