const MENSAJES = {
  SIN_DEMANDA: 'Agrega las franjas requeridas para preparar una propuesta.',
  CUBIERTO: 'Los turnos del borrador ya cubren todas las franjas.',
  COMPLETO: 'La propuesta cubre todas las franjas. Revísala y aplícala al borrador.',
  INCOMPLETO: 'Quedaron franjas sin cubrir. Ajusta la demanda o los recursos y vuelve a simular.',
  LIMITE: 'El cálculo terminó sin una propuesta comprobada. Vuelve a simular o reduce el número de franjas.',
};

const textoHora = (hora) => hora.endsWith(':00') && hora.length === 8 ? hora.slice(0, 5) : hora;

function rango(fila) {
  return `${fila.fecha} · ${textoHora(fila.horaInicio)} a ${textoHora(fila.horaFin)}`;
}

export default function VistaPropuestaGenerador({ propuesta, existentes, datos }) {
  if (!propuesta) return <p>Simula el horario para revisar la cobertura y las asignaciones.</p>;
  const profesionales = new Map(datos.profesionales.map((persona) => [persona.id, persona.nombre]));
  const salas = new Map(datos.consultorios.map((sala) => [sala.id, `${sala.codigo} · ${sala.nombre}`]));
  const etiquetas = new Map(datos.especialidades.map((etiqueta) => [etiqueta.id, etiqueta.nombre]));
  const turnos = [...existentes, ...propuesta.asignaciones]
    .sort((primero, segundo) => `${primero.fecha} ${primero.horaInicio}`.localeCompare(`${segundo.fecha} ${segundo.horaInicio}`));

  return <section className="generador-seccion">
    <p role="status">{MENSAJES[propuesta.estado]}</p>
    {propuesta.faltantes.length > 0 && <>
      <h3>Franjas pendientes</h3>
      <ul className="generador-lista">
        {propuesta.faltantes.map((fila) => <li key={`${fila.idEtiqueta}/${rango(fila)}`}>
          <div><strong>{etiquetas.get(fila.idEtiqueta) || 'Etiqueta del turno'} · {fila.cantidad}
            {fila.cantidad === 1 ? ' puesto pendiente' : ' puestos pendientes'}</strong>
          <span>{rango(fila)}</span><span>{fila.motivo}</span></div>
        </li>)}
      </ul>
    </>}
    {turnos.length > 0 && !['SIN_DEMANDA', 'LIMITE'].includes(propuesta.estado) && <>
      <h3>Turnos del mes en el área</h3>
      <ul className="generador-lista">
        {turnos.map((turno) => <li key={turno.id || `${turno.idProfesional}/${turno.idConsultorio}/${rango(turno)}`}>
          <div>
            <strong>{turno.profesional || profesionales.get(turno.idProfesional)} · {turno.consultorio || salas.get(turno.idConsultorio)}</strong>
            <span>{rango(turno)} · {turno.especialidad || etiquetas.get(turno.idEspecialidad)}</span>
          </div>
          <span className="generador-origen">{turno.id ? 'Existente' : 'Propuesto'}</span>
        </li>)}
      </ul>
    </>}
  </section>;
}
