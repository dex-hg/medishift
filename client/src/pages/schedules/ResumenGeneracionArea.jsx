import { mostrarFecha } from '../../utils/validacionesProgramacion';

const horaVisible = (hora) => hora.length === 8 && hora.endsWith(':00') ? hora.slice(0, 5) : hora;
const inicio = (fila) => fila.fecha + ' ' + fila.horaInicio;
const rango = (fila) => horaVisible(fila.horaInicio) + ' a ' + horaVisible(fila.horaFin);
const nombreSala = (sala) => sala.codigo + ' · ' + sala.nombre;

export function totalCobertura(cobertura) {
  return cobertura.reduce((total, sala) => ({ cubiertos: total.cubiertos + sala.cubiertos,
    requeridos: total.requeridos + sala.requeridos }), { cubiertos: 0, requeridos: 0 });
}

function agruparTurnos(turnos, asignaciones, profesionales) {
  const personas = new Map(profesionales.map((profesional) => [profesional.id, profesional.nombre]));
  const porSala = new Map();
  for (const turno of [...turnos, ...asignaciones]) {
    const filas = porSala.get(turno.idConsultorio) ?? [];
    filas.push({ ...turno, descripcion: turno.profesional || personas.get(turno.idProfesional),
      estadoVista: turno.id ? 'Existente' : 'Propuesto' });
    porSala.set(turno.idConsultorio, filas);
  }
  return porSala;
}

function AgendaConsultorio({ filas }) {
  const porFecha = new Map();
  for (const fila of [...filas].sort((primero, segundo) => inicio(primero).localeCompare(inicio(segundo)))) {
    const dia = porFecha.get(fila.fecha) ?? [];
    dia.push(fila);
    porFecha.set(fila.fecha, dia);
  }

  return <div className="generacion-area-agenda">
    {[...porFecha].map(([fecha, registros]) => <div key={fecha}>
      <h4><time dateTime={fecha}>{mostrarFecha(fecha)}</time></h4>
      <ul className="generador-lista">
        {registros.map((fila) => <li key={fila.id || [fila.estadoVista, fila.horaInicio, fila.horaFin, fila.idProfesional].join('/')}>
          <div><strong>{rango(fila)}</strong><span>{fila.descripcion}</span></div>
          <span className={'generador-origen' + (fila.estadoVista === 'Pendiente' ? ' generacion-area-pendiente' : '')}>{fila.estadoVista}</span>
        </li>)}
      </ul>
    </div>)}
  </div>;
}

export default function ResumenGeneracionArea({ area, configuracion, datos, propuesta, cerrados = [] }) {
  const { cobertura, coberturaAnterior } = propuesta ?? configuracion;
  const total = totalCobertura(cobertura);
  const porSala = new Map(cobertura.map((resumen) => [resumen.idConsultorio, resumen]));
  const turnos = datos.turnos.filter((turno) => !['Cancelado', 'Sustituido'].includes(turno.estado));
  const agendas = agruparTurnos(turnos, propuesta?.asignaciones ?? [], datos.profesionales);
  const consultorios = propuesta ? configuracion.consultorios : configuracion.consultorios.filter((sala) => porSala.has(sala.id));

  return <div className="generacion-area-resultados">
    {total.requeridos > 0 && <p className="generacion-area-total">
      <strong>{area.nombre}</strong> · {total.cubiertos} de {total.requeridos} franjas cubiertas
    </p>}
    {consultorios.map((sala) => {
      const resumen = porSala.get(sala.id);
      const turnosSala = agendas.get(sala.id) ?? [];
      const filas = [...turnosSala, ...(resumen?.faltantes.map((fila) => ({
        ...fila, descripcion: fila.motivo, estadoVista: 'Pendiente',
      })) ?? [])];
      const coberturaSala = resumen ? resumen.cubiertos + ' de ' + resumen.requeridos + ' franjas cubiertas'
        : cerrados.includes(sala.id) ? 'Sin atención programada' : 'Sin franjas requeridas';
      return <details className="generacion-area-grupo generacion-area-consultorio" key={sala.id}>
        <summary><span><strong>{nombreSala(sala)}</strong><small>{sala.unidad}{!sala.editable && ' · ' + sala.estadoPlan}</small></span>
          <span>{coberturaSala}</span></summary>
        {filas.length ? <AgendaConsultorio filas={filas} />
          : <p className="generacion-area-mensaje">{resumen ? 'Todas las franjas tienen atención asignada.' : coberturaSala + '.'}</p>}
      </details>;
    })}
    {coberturaAnterior.length > 0 && <details className="generacion-area-grupo">
      <summary>Franjas pendientes de planes anteriores · {coberturaAnterior.length}</summary>
      <ul className="generador-lista generacion-area-previos">
        {coberturaAnterior.map(({ unidad, faltante }, indice) => <li key={unidad + '/' + inicio(faltante) + '/' + indice}>
          <div><strong>{unidad} · {mostrarFecha(faltante.fecha)}</strong><span>{rango(faltante)} · {faltante.cantidad}
            {faltante.cantidad === 1 ? ' puesto pendiente' : ' puestos pendientes'}</span></div>
        </li>)}
      </ul>
    </details>}
  </div>;
}
