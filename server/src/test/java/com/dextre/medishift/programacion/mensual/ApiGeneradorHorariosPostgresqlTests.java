package com.dextre.medishift.programacion.mensual;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "medishift.generador.habilitado=true")
@EnabledIfSystemProperty(named = "medishift.prueba-planes-mensuales", matches = "true")
class ApiGeneradorHorariosPostgresqlTests extends SoporteApiPlanesMensuales {
	private UUID plan;
	private String ruta;
	private String revisionInsumos;

	@BeforeEach
	void prepararGenerador() throws Exception {
		ejecutarArchivo("V011__generador_horarios.sql");
		ejecutarArchivo("V006__pacientes_citas.sql");
		inicializar(institucion, actor);
		UUID area = nuevaUnidad(institucion, "GENERADOR");
		consultas.update("UPDATE planning_unit SET id_specialty=? WHERE id_planning_unit=?", especialidad, area);
		consultas.update("UPDATE room SET id_planning_unit=? WHERE id_room=?", area, consultorio);
		MvcResult creado = solicitar(post("/api/planes-mensuales").session(sesion)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"idUnidad":"%s","periodo":"2032-11"}
						""".formatted(area))).andExpect(status().isCreated()).andReturn();
		plan = UUID.fromString(campo(creado, "$.id"));
		ruta = "/api/planes-mensuales/" + plan + "/generador";
		revisionInsumos = solicitar(get(ruta).session(sesion)).andExpect(status().isOk())
				.andReturn().getResponse().getHeader("ETag");
	}

	@Test
	void completaElBorradorAplicaUnaSolaVezYConservaLosRequisitosAlReabrir() throws Exception {
		guardar(demanda(), disponibilidades()).andExpect(status().isOk());
		var propuesta = completa();
		assertEquals(0, turnos());
		aplicar(propuesta).andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(2));
		aplicar(propuesta).andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(2));
		assertEquals(2, turnos());
		assertEquals(2, consultas.queryForObject("SELECT count(*) FROM shift WHERE id_schedule=? AND status_shift='draft'",
				Integer.class, plan));
		assertEquals(2, consultas.queryForObject("SELECT count(*) FROM coverage_requirement WHERE id_schedule=?",
				Integer.class, plan));

		String recurso = "/api/planes-mensuales/" + plan;
		String revision = solicitar(get(recurso).session(sesion)).andExpect(status().isOk())
				.andReturn().getResponse().getHeader("ETag");
		var aprobada = solicitar(post(recurso + "/aprobar").session(sesion).header("If-Match", revision))
				.andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("Aprobado")).andReturn();
		solicitar(post(recurso + "/reabrir").session(sesion).header("If-Match", aprobada.getResponse().getHeader("ETag")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
		var historial = solicitar(get(recurso + "/historial").session(sesion))
				.andExpect(status().isOk()).andReturn();
		assertEquals(2, (Integer) JsonPath.read(campo(historial, "$[0].contenido"), "$.requisitos.length()"));
	}

	@Test
	void excluyeAlProfesionalSinVentanaYLaPropuestaParcialQuedaEnLaRespuesta() throws Exception {
		guardar(demanda(), ventana("08:00", "10:00")).andExpect(status().isOk());
		simular().andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("INCOMPLETO"))
				.andExpect(jsonPath("$.id").doesNotExist())
				.andExpect(jsonPath("$.asignaciones.length()").value(1))
				.andExpect(jsonPath("$.faltantes[0].cantidad").value(1))
				.andExpect(jsonPath("$.minutosFaltantes").value(120));
		assertEquals(0, turnos());
		assertEquals(0, consultas.queryForObject("SELECT count(*) FROM propuesta_generador", Integer.class));
		aplicar(new Propuesta(UUID.randomUUID().toString(), "\"%s\"".formatted("0".repeat(64))))
				.andExpect(status().isNotFound());
	}

	@Test
	void cambiarLaDisponibilidadInvalidaLaPropuestaYRevierteElLote() throws Exception {
		guardar(demanda(), disponibilidades()).andExpect(status().isOk());
		var propuesta = completa();
		guardar(demanda(), ventana("08:00", "10:00")).andExpect(status().isOk());
		aplicar(propuesta).andExpect(status().isConflict());
		assertEquals(0, turnos());
	}

	@Test
	void aplicaDosConfirmacionesConcurrentesComoUnSoloLote() throws Exception {
		guardar(demanda(), disponibilidades()).andExpect(status().isOk());
		var propuesta = completa();
		try (var ejecutor = Executors.newVirtualThreadPerTaskExecutor()) {
			var inicio = new CountDownLatch(1);
			var aplicarAlMismoTiempo = (java.util.concurrent.Callable<Void>) () -> {
				assertTrue(inicio.await(5, TimeUnit.SECONDS));
				aplicar(propuesta).andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(2));
				return null;
			};
			var primera = ejecutor.submit(aplicarAlMismoTiempo);
			var segunda = ejecutor.submit(aplicarAlMismoTiempo);
			inicio.countDown();
			primera.get(15, TimeUnit.SECONDS);
			segunda.get(15, TimeUnit.SECONDS);
		}
		assertEquals(2, turnos());
	}

	@Test
	void revierteTodasLasInsercionesSiLaAuditoriaDelSegundoTurnoFalla() throws Exception {
		guardar(demanda(), disponibilidades()).andExpect(status().isOk());
		var propuesta = completa();
		consultas.execute("""
				CREATE FUNCTION fallar_segundo_turno() RETURNS trigger LANGUAGE plpgsql AS $falla$
				BEGIN
				    IF NEW.action_audit_event='create' AND
				       (SELECT count(*) FROM shift WHERE id_schedule='%s')=2 THEN
				        RAISE EXCEPTION 'Fallo controlado de auditoría' USING ERRCODE='P0001';
				    END IF;
				    RETURN NEW;
				END;
				$falla$;
				CREATE TRIGGER fallar_segundo_turno BEFORE INSERT ON audit_event
				FOR EACH ROW EXECUTE FUNCTION fallar_segundo_turno();
				""".formatted(plan));
		aplicar(propuesta).andExpect(status().is5xxServerError());
		assertEquals(0, turnos());
		assertEquals(0, consultas.queryForObject("SELECT count(*) FROM propuesta_generador WHERE cantidad_aplicada IS NOT NULL",
				Integer.class));
	}

	@Test
	void exigeRolAdministradorYAislaPlanesDeOtraInstitucion() throws Exception {
		UUID cuentaDoctor = nuevaCuenta(institucion);
		consultas.update("INSERT INTO role VALUES (102,'doctor','Doctor de ensayo')");
		consultas.update("INSERT INTO user_role VALUES (?,102)", cuentaDoctor);
		consultas.update("UPDATE professional SET id_user_account=? WHERE id_professional=?", cuentaDoctor, profesional);
		var doctor = sesionDe(institucion, cuentaDoctor);
		solicitar(get(ruta).session(doctor)).andExpect(status().isForbidden());
		solicitar(get("/api/planificador").param("periodo", "2032-11").session(doctor))
				.andExpect(status().isOk()).andExpect(jsonPath("$.generadorHabilitado").value(false));
		UUID otraInstitucion = nuevaInstitucion();
		UUID otroActor = nuevoActor(otraInstitucion);
		inicializar(otraInstitucion, otroActor);
		solicitar(get(ruta).session(sesionDe(otraInstitucion, otroActor))).andExpect(status().isNotFound());
	}

	private Propuesta completa() throws Exception {
		var resultado = simular().andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("COMPLETO"))
				.andExpect(jsonPath("$.asignaciones.length()").value(2)).andReturn();
		return new Propuesta(campo(resultado, "$.id"), '"' + campo(resultado, "$.revision") + '"');
	}

	private ResultActions guardar(String demanda, String disponibilidad) throws Exception {
		var respuesta = solicitar(put(ruta).session(sesion).header("If-Match", revisionInsumos)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"demanda":[%s],"disponibilidades":[%s]}
						""".formatted(demanda, disponibilidad)));
		if (respuesta.andReturn().getResponse().getStatus() == 200) {
			revisionInsumos = respuesta.andReturn().getResponse().getHeader("ETag");
		}
		return respuesta;
	}

	private ResultActions simular() throws Exception {
		return solicitar(post(ruta + "/simular").session(sesion).header("If-Match", revisionInsumos));
	}

	private ResultActions aplicar(Propuesta propuesta) throws Exception {
		return solicitar(post(ruta + "/propuestas/" + propuesta.id() + "/aplicar").session(sesion)
				.header("If-Match", propuesta.revision()));
	}

	private int turnos() {
		return consultas.queryForObject("SELECT count(*) FROM shift WHERE id_schedule=?", Integer.class, plan);
	}

	private String demanda() {
		return """
				{"idEtiqueta":"%s","fecha":"2032-11-03","horaInicio":"08:00","horaFin":"10:00","cantidad":1},
				{"idEtiqueta":"%s","fecha":"2032-11-03","horaInicio":"10:00","horaFin":"12:00","cantidad":1}
				""".formatted(especialidad, especialidad);
	}

	private String disponibilidades() { return ventana("08:00", "09:00") + "," + ventana("09:00", "12:00"); }

	private String ventana(String desde, String hasta) {
		return """
				{"idProfesional":"%s","fecha":"2032-11-03","horaInicio":"%s","horaFin":"%s"}
				""".formatted(profesional, desde, hasta);
	}

	private static String campo(MvcResult resultado, String ruta) throws Exception {
		return JsonPath.read(resultado.getResponse().getContentAsString(), ruta);
	}

	private record Propuesta(String id, String revision) { }
}
