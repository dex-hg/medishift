import { Plus, Trash2 } from 'lucide-react';
import CampoFormulario from '../../components/CampoFormulario';
import { finDelMes } from '../../services/planesMensuales';
import { horarioNuevo, horariosDelDia, nuevaExcepcion } from '../../utils/patronGeneracionArea';
import CamposHorarioArea from './CamposHorarioArea';

function Excepcion({ fila, consultorios, profesionales, semana, periodo, cambiar, quitar }) {
  const sala = consultorios.find((item) => item.id === fila.idConsultorio);
  if (!sala) return null;

  function cambiarDia(id, fecha) {
    const nuevo = consultorios.find((item) => item.id === id);
    cambiar({ ...fila, idConsultorio: id, fecha,
      horarios: fila.horarios.length ? horariosDelDia(nuevo, fecha, semana) : [] });
  }

  return <fieldset className="generacion-area-bloque">
    <legend>Excepción por fecha</legend>
    <div className="generacion-area-campos">
      <CampoFormulario etiqueta="Consultorio">
        <select value={fila.idConsultorio} onChange={(evento) => cambiarDia(evento.target.value, fila.fecha)}>
          {consultorios.map((item) => <option key={item.id} value={item.id}>{item.codigo} · {item.nombre}</option>)}
        </select>
      </CampoFormulario>
      <CampoFormulario etiqueta="Fecha">
        <input required type="date" min={`${periodo}-01`} max={finDelMes(periodo)} value={fila.fecha}
          onChange={(evento) => cambiarDia(fila.idConsultorio, evento.target.value)} />
      </CampoFormulario>
    </div>
    <label className="generacion-area-cierre">
      <input type="checkbox" checked={fila.horarios.length === 0} onChange={(evento) =>
        cambiar({ ...fila, horarios: evento.target.checked ? [] : horariosDelDia(sala, fila.fecha, semana) })} />
      Sin atención ese día
    </label>
    {fila.horarios.map((horario) => <div className="generacion-area-horario" key={horario.clave}>
      <CamposHorarioArea horario={horario} especialidades={sala.especialidades} profesionales={profesionales}
        cambiar={(nuevo) => cambiar({ ...fila, horarios: fila.horarios.map((item) => item.clave === nuevo.clave ? nuevo : item) })} />
      <button className="boton boton--fantasma" type="button" disabled={fila.horarios.length === 1}
        onClick={() => cambiar({ ...fila, horarios: fila.horarios.filter((item) => item.clave !== horario.clave) })}>Quitar horario</button>
    </div>)}
    <div className="generador-acciones">
      {fila.horarios.length > 0 && <button className="boton boton--secundario" type="button"
        onClick={() => cambiar({ ...fila, horarios: [...fila.horarios, horarioNuevo(sala.especialidades)] })}>Agregar horario</button>}
      <button className="boton boton--fantasma" type="button" onClick={quitar}>
        <Trash2 size={15} aria-hidden="true" /> Quitar excepción
      </button>
    </div>
  </fieldset>;
}

export default function EditorExcepcionesArea({ patron, consultorios, profesionales, periodo, hoy, cambiar }) {
  const abiertos = consultorios.filter((sala) => !patron.cerrados.includes(sala.id));
  const fechaInicial = hoy.startsWith(periodo) ? hoy : `${periodo}-01`;
  return <details className="generacion-area-grupo" open={patron.excepciones.length > 0 || undefined}>
    <summary>Excepciones por fecha{patron.excepciones.length > 0 && ` · ${patron.excepciones.length}`}</summary>
    <div className="generacion-area-excepciones">
      <p>Ajusta las horas, cambia los médicos o marca un día sin atención en un consultorio.</p>
      {patron.excepciones.map((fila) => <Excepcion key={fila.clave} fila={fila} consultorios={abiertos}
        profesionales={profesionales} semana={patron.semana} periodo={periodo}
        cambiar={(nuevo) => cambiar({ ...patron, excepciones: patron.excepciones.map((item) => item.clave === nuevo.clave ? nuevo : item) })}
        quitar={() => cambiar({ ...patron, excepciones: patron.excepciones.filter((item) => item.clave !== fila.clave) })} />)}
      <div className="generador-acciones">
        <button className="boton boton--secundario" type="button" disabled={!abiertos.length} onClick={() =>
          cambiar({ ...patron, excepciones: [...patron.excepciones, nuevaExcepcion(abiertos[0], fechaInicial, patron.semana)] })}>
          <Plus size={15} aria-hidden="true" /> Agregar excepción
        </button>
      </div>
    </div>
  </details>;
}
