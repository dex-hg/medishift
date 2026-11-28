package com.dextre.medishift.programacion.mensual;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "medishift.generador.habilitado=true")
@EnabledIfSystemProperty(named = "medishift.prueba-planes-mensuales", matches = "true")
class ApiGeneracionAreaPostgresqlTests extends SoporteApiPlanesMensuales {
	private static final String PERIODO = "2032-11";
	private UUID area;
	private UUID subarea;
	private UUID segundaSala;
	private String ruta;

	@BeforeEach
	void prepararArea() throws Exception {
		ejecutarArchivo("V006__pacientes_citas.sql");
		ejecutarArchivo("V011__generador_horarios.sql");
		ejecutarArchivo("V012__generacion_por_area.sql");
		inicializar(institucion, actor);
		area = nuevaUnidad(institucion, "CARDIO");
		subarea = nuevaUnidad(institucion, "CONTROL");
		consultas.update("UPDATE planning_unit SET id_specialty=? WHERE id_planning_unit IN (?,?)",
				especialidad, area, subarea);
		consultas.update("UPDATE planning_unit SET id_area_padre=? WHERE id_planning_unit=?", area, subarea);
		consultas.update("UPDATE room SET id_planning_unit=? WHERE id_room=?", area, consultorio);
		segundaSala = UUID.randomUUID();
		consultas.update("""
				INSERT INTO room (id_room,id_institution,code_room,name_room,location_room,is_general_room,status_room,id_planning_unit)
				VALUES (?,?,'R02','Consulta de seguimiento','Piso 1',true,'active',?)
				""", segundaSala, institucion, subarea);
		ruta = "/api/planificador/areas/" + area + "/generador";
	}

	@Test
	void reparteElHorarioEntreUnidadesYConservaLosFaltantesAlGuardar() throws Exception {
		var simulada = simular(patron(List.of(profesional), "")).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("INCOMPLETO")).andExpect(jsonPath("$.calculoLimitado").value(false))
				.andExpect(jsonPath("$.asignaciones.length()").value(10))
				.andExpect(jsonPath("$.cobertura[*].requeridos", contains(10, 10)))
				.andExpect(jsonPath("$.cobertura[*].cubiertos", contains(5, 5))).andReturn();
		assertEquals(0, planesCreados());
		aplicar(simulada).andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(10));
		aplicar(simulada).andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(10));
		assertEquals(2, planesCreados());
		assertEquals(10, contarConCondicion("SELECT count(*) FROM shift WHERE status_shift='draft'"));
		assertEquals(20, contarConCondicion("SELECT count(*) FROM coverage_requirement WHERE id_room IS NOT NULL"));
		assertEquals(0, contarConCondicion("""
				SELECT count(*) FROM shift t JOIN schedule h USING (id_schedule) JOIN room r USING (id_room)
				WHERE t.status_shift='draft' AND h.id_planning_unit IS DISTINCT FROM r.id_planning_unit
				"""));
		consultar().andExpect(status().isOk()).andExpect(jsonPath("$.cobertura[*].cubiertos", contains(5, 5)))
				.andExpect(jsonPath("$.patron.semana[0].horario.medicos[0]").value(profesional.toString()));
		for (UUID unidad : List.of(area, subarea)) {
			aprobar(unidad).andExpect(status().isConflict()).andExpect(jsonPath("$.errores.cobertura").exists());
		}
	}

	@Test
	void guardaTurnosSimultaneosEnDosConsultoriosDelMismoPlanYRespetaUnaExcepcion() throws Exception {
		consultas.update("UPDATE room SET id_planning_unit=? WHERE id_room=?", area, segundaSala);
		UUID reemplazo = nuevoMedico();
		var excepcion = """
				{"idConsultorio":"%s","fecha":"2032-11-02","horarios":[]}
				""".formatted(segundaSala);
		var simulada = simular(patron(List.of(profesional, reemplazo), excepcion)).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("COMPLETO"))
				.andExpect(jsonPath("$.asignaciones.length()").value(19))
				.andExpect(jsonPath("$.cobertura[?(@.idConsultorio == '" + consultorio + "')].cubiertos", contains(10)))
				.andExpect(jsonPath("$.cobertura[?(@.idConsultorio == '" + segundaSala + "')].cubiertos", contains(9))).andReturn();
		aplicar(simulada).andExpect(status().isOk());
		assertEquals(0, contarConCondicion("""
				SELECT count(*) FROM coverage_requirement WHERE id_room='%s'
				AND (start_at_coverage_requirement AT TIME ZONE 'America/Lima')::date='2032-11-02'
				""".formatted(segundaSala)));
		assertEquals(1, planesCreados());
		aprobar(area).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("Aprobado"));
		consultar().andExpect(status().isOk()).andExpect(jsonPath("$.consultorios[*].editable", contains(false, false)))
				.andExpect(jsonPath("$.cobertura[?(@.idConsultorio == '" + consultorio + "')].cubiertos", contains(10)))
				.andExpect(jsonPath("$.cobertura[?(@.idConsultorio == '" + segundaSala + "')].cubiertos", contains(9)));
		solicitar(get("/api/planificador").session(sesion).param("periodo", PERIODO))
				.andExpect(status().isOk()).andExpect(jsonPath("$.generadorAreaHabilitado").value(true));
	}

	@Test
	void conservaLosTurnosFijosYRechazaUnaPropuestaCuandoCambiaUnTurno() throws Exception {
		var simulada = simular(patron(List.of(profesional), "")).andExpect(status().isOk()).andReturn();
		solicitar(post("/api/planificador/turnos").session(sesion).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"idArea":"%s","idProfesional":"%s","idConsultorio":"%s","idEspecialidad":"%s",
						"fecha":"2032-11-02","horaInicio":"11:00","horaFin":"12:00","observacion":""}
						""".formatted(area, profesional, consultorio, especialidad)))
				.andExpect(status().isCreated());
		aplicar(simulada).andExpect(status().isConflict());
		assertEquals(0, contarConCondicion("SELECT count(*) FROM coverage_requirement"));
		var actualizada = simular(patron(List.of(profesional), "")).andExpect(status().isOk()).andReturn();
		List<String> horas = JsonPath.read(actualizada.getResponse().getContentAsString(),
				"$.asignaciones[?(@.idConsultorio == '" + consultorio + "' && @.fecha == '2032-11-02')].horaInicio");
		assertEquals(List.of("12:00:00"), horas);
		aplicar(actualizada).andExpect(status().isOk());
		assertEquals(1, contarConCondicion("""
				SELECT count(*) FROM shift WHERE id_room='%s' AND start_at_shift='2032-11-02 11:00-05'
				""".formatted(consultorio)));
	}

	@Test
	void reviertePlanesYFranjasDeAmbasUnidadesSiFallaLaAuditoriaDeTurnos() throws Exception {
		var simulada = simular(patron(List.of(profesional), "")).andExpect(status().isOk()).andReturn();
		consultas.execute("""
				CREATE FUNCTION fallar_area() RETURNS trigger LANGUAGE plpgsql AS $falla$
				BEGIN
				 IF NEW.entity_name_audit_event='shift' THEN
				  RAISE EXCEPTION 'Fallo controlado de auditoría' USING ERRCODE='P0001';
				 END IF;
				 RETURN NEW;
				END; $falla$;
				CREATE TRIGGER fallar_area BEFORE INSERT ON audit_event FOR EACH ROW EXECUTE FUNCTION fallar_area();
				""");
		aplicar(simulada).andExpect(status().is5xxServerError());
		assertEquals(0, planesCreados());
		assertEquals(0, contarConCondicion("SELECT count(*) FROM coverage_requirement"));
		assertEquals(0, contarConCondicion("SELECT count(*) FROM shift WHERE status_shift='draft'"));
		assertEquals(0, contarConCondicion("SELECT count(*) FROM propuesta_generador WHERE aplicada_en IS NOT NULL"));
	}

	@Test
	void exigeAdministradorYNoExponeUnAreaDeOtraInstitucion() throws Exception {
		UUID cuenta = nuevaCuenta(institucion);
		consultas.update("INSERT INTO role VALUES (102,'doctor','Doctor de ensayo')");
		consultas.update("INSERT INTO user_role VALUES (?,102)", cuenta);
		var medico = sesionDe(institucion, cuenta);
		solicitar(get(ruta).session(medico).param("periodo", PERIODO)).andExpect(status().isForbidden());
		UUID ajena = nuevaInstitucion();
		UUID administradorAjeno = nuevoActor(ajena);
		inicializar(ajena, administradorAjeno);
		solicitar(get(ruta).session(sesionDe(ajena, administradorAjeno)).param("periodo", PERIODO))
				.andExpect(status().isNotFound());
	}

	private ResultActions consultar() throws Exception {
		return solicitar(get(ruta).session(sesion).param("periodo", PERIODO));
	}

	private ResultActions simular(String datos) throws Exception {
		return solicitar(post(ruta + "/simular").session(sesion).contentType(MediaType.APPLICATION_JSON).content(datos));
	}

	private ResultActions aplicar(MvcResult simulada) throws Exception {
		String datos = simulada.getResponse().getContentAsString();
		String id = JsonPath.read(datos, "$.id");
		String revision = JsonPath.read(datos, "$.revision");
		return solicitar(post(ruta + "/propuestas/" + id + "/aplicar").session(sesion)
				.header("If-Match", '"' + revision + '"'));
	}

	private ResultActions aprobar(UUID unidad) throws Exception {
		UUID plan = consultas.queryForObject("SELECT id_schedule FROM schedule WHERE id_planning_unit=?", UUID.class, unidad);
		String recurso = "/api/planes-mensuales/" + plan;
		String revision = solicitar(get(recurso).session(sesion)).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
		return solicitar(post(recurso + "/aprobar").session(sesion).header("If-Match", revision));
	}

	private UUID nuevoMedico() {
		UUID medico = UUID.randomUUID();
		consultas.update("""
				INSERT INTO professional (id_professional,id_institution,first_name_professional,last_name_professional,
				license_number_professional,category_professional,email_professional,status_professional)
				VALUES (?,?,'Otra','Persona','P02','Medico','segunda@medishift.test','active')
				""", medico, institucion);
		consultas.update("INSERT INTO professional_specialty VALUES (?,?,true)", medico, especialidad);
		return medico;
	}

	private String patron(List<UUID> medicos, String excepcion) {
		String ids = String.join(",", medicos.stream().map(id -> "\"" + id + "\"").toList());
		return """
				{"periodo":"%s","patron":{"semana":[{"dias":["MONDAY","TUESDAY"],"consultorios":["%s","%s"],
				"horario":{"horaInicio":"11:00","horaFin":"13:00","idEtiqueta":"%s","medicos":[%s]}}],
				"excepciones":[%s],"cerrados":[]}}
				""".formatted(PERIODO, consultorio, segundaSala, especialidad, ids, excepcion);
	}

	private int planesCreados() {
		return contarConCondicion("SELECT count(*) FROM schedule WHERE period_type_schedule='monthly'");
	}

	private int contarConCondicion(String sql) {
		return consultas.queryForObject(sql, Integer.class);
	}
}
