package com.dextre.medishift.programacion.mensual;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@EnabledIfSystemProperty(named = "medishift.prueba-planes-mensuales", matches = "true")
class ApiTutorialCuentasPostgresqlTests extends SoporteApiPlanesMensuales {

	@Test
	void conservaElEstadoDeCuentasExistentesYMarcaSoloLaCuentaAutenticada() throws Exception {
		solicitar(get("/api/sesion").session(sesion))
				.andExpect(status().isOk()).andExpect(jsonPath("$.tutorialPendiente").value(false));

		UUID cuenta = nuevaCuenta(institucion);
		UUID otraCuenta = nuevaCuenta(institucion);
		MockHttpSession primera = sesionDe(institucion, cuenta);
		solicitar(get("/api/sesion").session(primera))
				.andExpect(status().isOk()).andExpect(jsonPath("$.tutorialPendiente").value(true));
		solicitar(put("/api/sesion/tutorial")).andExpect(status().isUnauthorized());
		for (int intento = 0; intento < 2; intento++) {
			solicitar(put("/api/sesion/tutorial").session(primera)).andExpect(status().isNoContent());
		}
		solicitar(get("/api/sesion").session(sesionDe(institucion, cuenta)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.tutorialPendiente").value(false));
		solicitar(get("/api/sesion").session(sesionDe(institucion, otraCuenta)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.tutorialPendiente").value(true));
	}
}
