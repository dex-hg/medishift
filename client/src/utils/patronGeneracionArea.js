export const DIAS = [
  ['MONDAY', 'Lun'], ['TUESDAY', 'Mar'], ['WEDNESDAY', 'Mié'], ['THURSDAY', 'Jue'],
  ['FRIDAY', 'Vie'], ['SATURDAY', 'Sáb'], ['SUNDAY', 'Dom'],
];

const claveNueva = () => crypto.randomUUID();
const diaDesdeFecha = (fecha) => DIAS[(new Date(fecha + 'T12:00:00Z').getUTCDay() + 6) % 7]?.[0];

export function especialidadesComunes(consultorios) {
  return consultorios[0]?.especialidades.filter((etiqueta) => consultorios.every((sala) =>
    sala.especialidades.some((opcion) => opcion.id === etiqueta.id))) ?? [];
}

export function acomodarHorario(horario, especialidades, profesionales) {
  const idEtiqueta = especialidades.some((registro) => registro.id === horario.idEtiqueta)
    ? horario.idEtiqueta : especialidades.length === 1 ? especialidades[0].id : '';
  const compatibles = new Set(profesionales.filter((persona) => persona.estado === 'Activo'
    && persona.especialidades.some((registro) => registro.id === idEtiqueta)).map((persona) => persona.id));
  return { ...horario, idEtiqueta, medicos: horario.medicos.filter((id) => compatibles.has(id)),
    horaInicio: horario.horaInicio.slice(0, 5), horaFin: horario.horaFin.slice(0, 5) };
}

export function horarioNuevo(especialidades) {
  return { clave: claveNueva(), idEtiqueta: especialidades.length === 1 ? especialidades[0].id : '',
    horaInicio: '', horaFin: '', medicos: [] };
}

export function bloqueNuevo(consultorios, dias = [], especialidad = null) {
  const horario = horarioNuevo(especialidadesComunes(consultorios));
  if (especialidad) horario.idEtiqueta = especialidad;
  return { clave: claveNueva(), dias, consultorios: consultorios.map((sala) => sala.id), horario };
}

function semanaInicial(salas) {
  const porEspecialidad = new Map();
  for (const sala of salas) {
    const principal = sala.especialidades[0]?.id ?? sala.id;
    if (!porEspecialidad.has(principal)) porEspecialidad.set(principal, []);
    porEspecialidad.get(principal).push(sala);
  }
  const diasHabituales = DIAS.slice(0, 5).map(([dia]) => dia);
  return Array.from(porEspecialidad.values(), (grupo) => bloqueNuevo(grupo, diasHabituales, grupo[0].especialidades[0]?.id));
}

export function inicializarPatron(anterior, consultorios, profesionales) {
  const salas = consultorios.filter((sala) => sala.editable);
  if (!anterior) return { semana: semanaInicial(salas), excepciones: [], cerrados: [] };
  const porId = new Map(salas.map((sala) => [sala.id, sala]));
  const cerrados = anterior.cerrados.filter((id) => porId.has(id));
  const semana = anterior.semana.flatMap((bloque) => {
    const seleccion = bloque.consultorios.map((id) => porId.get(id)).filter((sala) => sala && !cerrados.includes(sala.id));
    if (!seleccion.length) return [];
    return [{ ...bloqueNuevo(seleccion, bloque.dias),
      horario: acomodarHorario(bloque.horario, especialidadesComunes(seleccion), profesionales) }];
  });
  const excepciones = anterior.excepciones.filter((fila) => porId.has(fila.idConsultorio) && !cerrados.includes(fila.idConsultorio))
    .map((fila) => ({ ...fila, clave: claveNueva(), horarios: fila.horarios.map((horario) => ({
      ...acomodarHorario(horario, porId.get(fila.idConsultorio).especialidades, profesionales), clave: claveNueva(),
    })) }));
  const previstos = new Set([...cerrados, ...semana.flatMap((bloque) => bloque.consultorios),
    ...excepciones.filter((fila) => fila.horarios.length).map((fila) => fila.idConsultorio)]);
  return { semana: [...semana, ...semanaInicial(salas.filter((sala) => !previstos.has(sala.id)))], excepciones, cerrados };
}

export function nuevaExcepcion(sala, fecha, semana) {
  return { clave: claveNueva(), idConsultorio: sala.id, fecha, horarios: horariosDelDia(sala, fecha, semana) };
}

export function horariosDelDia(sala, fecha, semana) {
  const dia = diaDesdeFecha(fecha);
  const horarios = semana.filter((bloque) => bloque.dias.includes(dia) && bloque.consultorios.includes(sala.id))
    .map((bloque) => ({ ...bloque.horario, clave: claveNueva() }));
  return horarios.length ? horarios : [horarioNuevo(sala.especialidades)];
}

export function datosPatron(patron) {
  const limpiarHorario = ({ horaInicio, horaFin, idEtiqueta, medicos }) => ({ horaInicio, horaFin, idEtiqueta, medicos });
  return { cerrados: patron.cerrados,
    semana: patron.semana.map(({ dias, consultorios, horario }) => ({ dias, consultorios, horario: limpiarHorario(horario) })),
    excepciones: patron.excepciones.map(({ idConsultorio, fecha, horarios }) =>
      ({ idConsultorio, fecha, horarios: horarios.map(limpiarHorario) })) };
}
