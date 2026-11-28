package com.dextre.medishift.programacion.mensual.generador;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;

final class EquilibrioConsultorios {
	private static final int ESCALA = 10_000;

	private EquilibrioConsultorios() { }

	static List<IntVar> porcentajesOrdenados(CpModel modelo, Map<UUID, Long> segundosRequeridos,
			Map<UUID, LinearExprBuilder> segundosPendientes) {
		List<IntVar> porcentajes = new ArrayList<>();
		segundosRequeridos.forEach((consultorio, total) -> {
			var pendientes = segundosPendientes.get(consultorio);
			if (pendientes == null) return;
			var porcentaje = modelo.newIntVar(0, ESCALA, "");
			var proporcion = LinearExpr.newBuilder().addTerm(porcentaje, total).addTerm(pendientes, ESCALA);
			modelo.addLessOrEqual(proporcion, total * ESCALA);
			modelo.addGreaterOrEqual(proporcion, total * ESCALA - (total - 1));
			porcentajes.add(porcentaje);
		});
		return ordenar(modelo, porcentajes);
	}

	private static List<IntVar> ordenar(CpModel modelo, List<IntVar> valores) {
		int cantidad = valores.size();
		if (cantidad < 2) return List.copyOf(valores);
		int capacidad = Integer.highestOneBit(cantidad - 1) * 2;
		while (valores.size() < capacidad) valores.add(modelo.newConstant(ESCALA));
		// Una red bitónica ordena las variables con comparaciones que CP-SAT puede reificar.
		for (int tamano = 2; tamano <= capacidad; tamano *= 2) {
			for (int distancia = tamano / 2; distancia > 0; distancia /= 2) {
				for (int indice = 0; indice < capacidad; indice++) {
					int pareja = indice ^ distancia;
					if (pareja <= indice) continue;
					var elementos = List.of(valores.get(indice), valores.get(pareja));
					IntVar menor = modelo.newIntVar(0, ESCALA, "");
					IntVar mayor = modelo.newIntVar(0, ESCALA, "");
					modelo.addMinEquality(menor, elementos);
					modelo.addMaxEquality(mayor, elementos);
					boolean ascendente = (indice & tamano) == 0;
					valores.set(indice, ascendente ? menor : mayor);
					valores.set(pareja, ascendente ? mayor : menor);
				}
			}
		}
		return List.copyOf(valores.subList(0, cantidad));
	}
}
