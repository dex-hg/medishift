package com.dextre.medishift.programacion.mensual.generador;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.dextre.medishift.cuenta.DatosConfiguracion.Politica;
import com.dextre.medishift.programacion.DatosProgramacion.EspecialidadRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.ProfesionalRecurso;
import com.dextre.medishift.programacion.DatosProgramacion.Requisito;
import com.dextre.medishift.programacion.mensual.DatosPlanificador.ConsultorioArea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.EstadoSimulacion;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Instantanea;
import com.dextre.medishift.programacion.mensual.generador.DatosGenerador.Ventana;

import static org.junit.jupiter.api.Assertions.*;

class MotorGeneracionAreaTests {
	private static final LocalDate INICIO = LocalDate.of(2032, 11, 1);
	private static final ZoneId ZONA = ZoneId.of("America/Lima");
	private static final Instant AHORA = INICIO.minusDays(1).atStartOfDay(ZONA).toInstant();
	private final EspecialidadRecurso etiqueta = new EspecialidadRecurso(UUID.randomUUID(), "Cardiología");
	private final UUID unidad = UUID.randomUUID();
	private final UUID plan = UUID.randomUUID();

	@Test
	void equilibraPorcentajeAunqueUnaSalaQuedeBloqueadaTodoElMes() {
		var salas = salas(3);
		var medico = medicos(1).getFirst();
		Map<Requisito, Set<UUID>> confirmaciones = new HashMap<>();
		for (int dia = 0; dia < 6; dia++) {
			confirmaciones.put(franja(salas.get(0), dia, 8, 10), Set.of(medico.id()));
			confirmaciones.put(franja(salas.get(2), dia, 8, 10), Set.of(medico.id()));
			if (dia < 3) confirmaciones.put(franja(salas.get(1), dia, 8, 10), Set.of(medico.id()));
		}
		var bloqueo = new Ventana(salas.get(2).id(), INICIO.atStartOfDay(ZONA).toInstant(),
				INICIO.plusDays(30).atStartOfDay(ZONA).toInstant());
		var resultado = calcular(salas, List.of(medico), confirmaciones, List.of(bloqueo));
		assertEquals(EstadoSimulacion.INCOMPLETO, resultado.estado());
		assertFalse(resultado.calculoLimitado());
		assertEquals(6, resultado.asignaciones().size());
		assertEquals(4, resultado.asignaciones().stream().filter(turno -> turno.idConsultorio().equals(salas.get(0).id())).count());
		assertEquals(2, resultado.asignaciones().stream().filter(turno -> turno.idConsultorio().equals(salas.get(1).id())).count());
		assertEquals(6, resultado.faltantes().stream().filter(fila -> fila.idConsultorio().equals(salas.get(2).id())).count());
	}

	@Test
	void programaLas352FranjasDeOchoConsultoriosConMedicosQueRotan() {
		var salas = salas(8);
		var medicos = medicos(8);
		Map<Requisito, Set<UUID>> confirmaciones = new HashMap<>();
		int laborables = 0;
		for (int dia = 0; dia < 30; dia++) {
			if (INICIO.plusDays(dia).getDayOfWeek().getValue() > 5) continue;
			laborables++;
			for (int indice = 0; indice < salas.size(); indice++) {
				var sala = salas.get(indice);
				var manana = medicos.get((dia + indice) % salas.size()).id();
				var tarde = medicos.get((dia + indice + 1) % salas.size()).id();
				confirmaciones.put(franja(sala, dia, 8, 10), Set.of(manana));
				confirmaciones.put(franja(sala, dia, 14, 16), Set.of(tarde));
			}
		}
		assertEquals(22, laborables);
		assertEquals(352, confirmaciones.size());
		var resultado = calcular(salas, medicos, confirmaciones, List.of());
		assertEquals(EstadoSimulacion.COMPLETO, resultado.estado());
		assertEquals(352, resultado.asignaciones().size());
		assertEquals(0L, resultado.minutosFaltantes());
		for (var sala : salas) {
			assertEquals(44, resultado.asignaciones().stream().filter(turno -> turno.idConsultorio().equals(sala.id())).count());
		}
	}

	private DatosGenerador.ResultadoMotor calcular(List<ConsultorioArea> salas, List<ProfesionalRecurso> medicos,
			Map<Requisito, Set<UUID>> confirmaciones, List<Ventana> bloqueos) {
		var ventanas = new ArrayList<Ventana>();
		confirmaciones.forEach((franja, ids) -> ids.forEach(id -> ventanas.add(new Ventana(id, franja.inicio(), franja.fin()))));
		var datos = new Instantanea(INICIO, INICIO.plusDays(29), Set.of(plan), ZONA,
				List.copyOf(confirmaciones.keySet()), List.copyOf(ventanas), medicos, salas,
				List.of(), List.of(), bloqueos, new Politica(360, 2160, 360), "", "", confirmaciones);
		return new MotorGeneradorHorarios().resolver(datos, AHORA);
	}

	private List<ConsultorioArea> salas(int cantidad) {
		return IntStream.range(0, cantidad).mapToObj(indice -> new ConsultorioArea(UUID.randomUUID(),
				"R" + indice, "Sala " + indice, unidad, null, "Activo", false, List.of(etiqueta))).toList();
	}

	private List<ProfesionalRecurso> medicos(int cantidad) {
		return IntStream.range(0, cantidad).mapToObj(indice -> new ProfesionalRecurso(UUID.randomUUID(),
				"Profesional " + indice, "", "Activo", List.of(etiqueta))).toList();
	}

	private Requisito franja(ConsultorioArea sala, int dia, int inicio, int fin) {
		var fecha = INICIO.plusDays(dia);
		return new Requisito(etiqueta.id(), fecha.atTime(inicio, 0).atZone(ZONA).toInstant(),
				fecha.atTime(fin, 0).atZone(ZONA).toInstant(), 1, null, sala.id());
	}
}
