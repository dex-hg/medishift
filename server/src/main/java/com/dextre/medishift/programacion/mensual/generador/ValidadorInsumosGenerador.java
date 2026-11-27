package com.dextre.medishift.programacion.mensual.generador;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;

import com.dextre.medishift.catalogos.CatalogoException;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.TiempoProgramacion;
import com.dextre.medishift.programacion.mensual.PeriodoMensual;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Disponibilidad;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.DisponibilidadGuardada;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EdicionInsumos;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Franja;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.RequisitoGuardado;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

final class ValidadorInsumosGenerador {
	static final int MAXIMO_FRANJAS = 300;
	static final int MAXIMO_DISPONIBILIDADES = 2000;

	private ValidadorInsumosGenerador() { }

	static void estructura(EdicionInsumos entrada) {
		if (entrada == null || entrada.demanda() == null || entrada.disponibilidades() == null) {
			throw invalido("insumos", "Envía la lista de franjas requeridas y la lista de disponibilidades.");
		}
		if (entrada.demanda().size() > MAXIMO_FRANJAS || entrada.disponibilidades().size() > MAXIMO_DISPONIBILIDADES) {
			throw invalido("insumos", "El piloto admite hasta 300 franjas por plan y 2000 disponibilidades por mes.");
		}
	}

	static List<RequisitoGuardado> demanda(List<Franja> entrada, List<RequisitoGuardado> actual, Set<UUID> etiquetas,
			PeriodoMensual periodo, ZoneId zona, Instant ahora) {
		Map<UUID, RequisitoGuardado> pendientes = porId(actual, RequisitoGuardado::id);
		List<RequisitoGuardado> nuevas = new ArrayList<>();
		for (Franja franja : entrada) {
			if (franja == null) {
				throw invalido("demanda", "Completa cada franja requerida.");
			}
			RequisitoGuardado anterior = retirar(pendientes, franja.id(), "demanda");
			if (anterior != null && franja.equals(vista(anterior, zona))) {
				nuevas.add(anterior);
				continue;
			}
			if (!etiquetas.contains(franja.idEtiqueta())) {
				throw invalido("demanda", "Elige una etiqueta activa del área para cada franja requerida.");
			}
			if (anterior != null) exigirFutura(anterior.requisito().inicio(), ahora, "demanda");
			Ventana ventana = ventana(franja.idEtiqueta(), franja.fecha(), franja.horaInicio(), franja.horaFin(),
					periodo, zona, "demanda");
			exigirFutura(ventana.inicio(), ahora, "demanda");
			UUID id = anterior == null ? UUID.randomUUID() : anterior.id();
			String nota = anterior == null ? null : anterior.requisito().observacion();
			nuevas.add(new RequisitoGuardado(id, new Requisito(ventana.recurso(), ventana.inicio(), ventana.fin(),
					cantidad(franja.cantidad()), nota)));
		}
		pendientes.values().forEach(fila -> exigirFutura(fila.requisito().inicio(), ahora, "demanda"));
		validarSolapamientos(nuevas);
		return nuevas;
	}

	static List<DisponibilidadGuardada> disponibilidades(List<Disponibilidad> entrada, List<DisponibilidadGuardada> actual,
			Set<UUID> profesionales, PeriodoMensual periodo, ZoneId zona, Instant ahora) {
		Map<UUID, DisponibilidadGuardada> pendientes = porId(actual, DisponibilidadGuardada::id);
		Set<Ventana> vistas = new HashSet<>();
		List<DisponibilidadGuardada> nuevas = new ArrayList<>();
		for (Disponibilidad disponibilidad : entrada) {
			if (disponibilidad == null) {
				throw invalido("disponibilidades", "Completa cada registro de disponibilidad.");
			}
			DisponibilidadGuardada anterior = retirar(pendientes, disponibilidad.id(), "disponibilidades");
			DisponibilidadGuardada nueva;
			if (anterior != null && disponibilidad.equals(vista(anterior, zona))) {
				nueva = anterior;
			} else {
				if (!profesionales.contains(disponibilidad.idProfesional())) {
					throw invalido("disponibilidades", "Elige un profesional activo de la institución.");
				}
				if (anterior != null) exigirFutura(anterior.ventana().fin(), ahora, "disponibilidades");
				Ventana ventana = ventana(disponibilidad.idProfesional(), disponibilidad.fecha(), disponibilidad.horaInicio(),
						disponibilidad.horaFin(), periodo, zona, "disponibilidades");
				exigirFutura(ventana.fin(), ahora, "disponibilidades");
				nueva = new DisponibilidadGuardada(anterior == null ? UUID.randomUUID() : anterior.id(), ventana);
			}
			if (!vistas.add(nueva.ventana())) {
				throw invalido("disponibilidades", "Hay registros de disponibilidad duplicados.");
			}
			nuevas.add(nueva);
		}
		pendientes.values().forEach(fila -> exigirFutura(fila.ventana().fin(), ahora, "disponibilidades"));
		return nuevas;
	}

	static Franja vista(RequisitoGuardado fila, ZoneId zona) {
		Requisito requisito = fila.requisito();
		var inicio = requisito.inicio().atZone(zona);
		return new Franja(fila.id(), requisito.especialidad(), inicio.toLocalDate(), inicio.toLocalTime(),
				requisito.fin().atZone(zona).toLocalTime(), BigDecimal.valueOf(requisito.cantidad()));
	}

	static Disponibilidad vista(DisponibilidadGuardada fila, ZoneId zona) {
		Ventana ventana = fila.ventana();
		var inicio = ventana.inicio().atZone(zona);
		return new Disponibilidad(fila.id(), ventana.recurso(), inicio.toLocalDate(), inicio.toLocalTime(),
				ventana.fin().atZone(zona).toLocalTime());
	}

	private static Ventana ventana(UUID recurso, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin,
			PeriodoMensual periodo, ZoneId zona, String campo) {
		if (fecha == null || !periodo.contiene(fecha)) {
			throw invalido(campo, "Selecciona una fecha dentro del mes del plan.");
		}
		if (!soloMinutos(horaInicio) || !soloMinutos(horaFin) || !horaFin.isAfter(horaInicio)) {
			throw invalido(campo, "Ingresa horas válidas del mismo día. La hora final debe ser posterior a la de inicio.");
		}
		Instant inicio = TiempoProgramacion.resolver(fecha, horaInicio, zona);
		Instant fin = TiempoProgramacion.resolver(fecha, horaFin, zona);
		if (!fin.isAfter(inicio)) throw invalido(campo, "Revisa las horas de este intervalo.");
		return new Ventana(recurso, inicio, fin);
	}

	private static boolean soloMinutos(LocalTime hora) {
		return hora != null && hora.getSecond() == 0 && hora.getNano() == 0;
	}

	private static void exigirFutura(Instant limite, Instant ahora, String campo) {
		if (!limite.isAfter(ahora)) {
			String mensaje = "demanda".equals(campo) ? "Solo puedes cambiar franjas que todavía no han empezado."
					: "Solo puedes cambiar disponibilidades que todavía no han terminado.";
			throw CatalogoException.conflicto(campo, mensaje);
		}
	}

	private static int cantidad(BigDecimal valor) {
		try {
			int cantidad = valor == null ? 0 : valor.intValueExact();
			if (cantidad > 0 && cantidad <= Short.MAX_VALUE) return cantidad;
		} catch (ArithmeticException excepcion) {
			// El mínimo debe representar un número entero de profesionales.
		}
		throw invalido("demanda", "Ingresa una cantidad entera de profesionales entre 1 y 32767.");
	}

	private static void validarSolapamientos(List<RequisitoGuardado> filas) {
		Map<UUID, Instant> finales = new HashMap<>();
		for (Requisito requisito : filas.stream().map(RequisitoGuardado::requisito)
				.sorted(Comparator.comparing(Requisito::inicio)).toList()) {
			Instant finAnterior = finales.put(requisito.especialidad(), requisito.fin());
			if (finAnterior != null && requisito.inicio().isBefore(finAnterior)) {
				throw invalido("demanda", "Las franjas de una misma etiqueta deben tener horas que no se crucen.");
			}
		}
	}

	private static <T> Map<UUID, T> porId(List<T> filas, Function<T, UUID> id) {
		return filas.stream().collect(Collectors.toMap(id, Function.identity()));
	}

	private static <T> T retirar(Map<UUID, T> pendientes, UUID id, String campo) {
		if (id == null) return null;
		T fila = pendientes.remove(id);
		if (fila == null) throw invalido(campo, "Uno de los registros es inválido o está repetido.");
		return fila;
	}

	private static CatalogoException invalido(String campo, String mensaje) {
		return new CatalogoException(HttpStatus.BAD_REQUEST, mensaje, Map.of(campo, mensaje));
	}
}
