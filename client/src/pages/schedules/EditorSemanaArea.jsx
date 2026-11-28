import { Plus, Trash2 } from 'lucide-react';
import { DIAS, acomodarHorario, bloqueNuevo, especialidadesComunes } from '../../utils/patronGeneracionArea';
import CamposHorarioArea from './CamposHorarioArea';

function BloqueSemana({ bloque, consultorios, profesionales, cambiar, quitar }) {
  const seleccionados = consultorios.filter((sala) => bloque.consultorios.includes(sala.id));
  const especialidades = especialidadesComunes(seleccionados);

  function elegirConsultorio(id, marcado) {
    const ids = marcado ? [...bloque.consultorios, id] : bloque.consultorios.filter((valor) => valor !== id);
    const etiquetas = especialidadesComunes(consultorios.filter((sala) => ids.includes(sala.id)));
    cambiar({ ...bloque, consultorios: ids,
      horario: acomodarHorario(bloque.horario, etiquetas, profesionales) });
  }

  return <fieldset className="generacion-area-bloque">
    <legend>Bloque semanal</legend>
    <div className="generacion-area-dias" role="group" aria-label="Días de atención">
      {DIAS.map(([id, nombre]) => <label key={id}>
        <input type="checkbox" checked={bloque.dias.includes(id)} onChange={(evento) =>
          cambiar({ ...bloque, dias: evento.target.checked ? [...bloque.dias, id] : bloque.dias.filter((dia) => dia !== id) })} />
        {nombre}
      </label>)}
    </div>
    <details className="generacion-area-grupo">
      <summary>Consultorios del bloque · {seleccionados.length} seleccionados</summary>
      <div className="generacion-area-lista-opciones">
        {consultorios.map((sala) => <label key={sala.id}>
          <input type="checkbox" checked={bloque.consultorios.includes(sala.id)} onChange={(evento) =>
            elegirConsultorio(sala.id, evento.target.checked)} />
          {sala.codigo} · {sala.nombre}
        </label>)}
      </div>
    </details>
    <CamposHorarioArea horario={bloque.horario} especialidades={especialidades} profesionales={profesionales}
      cambiar={(horario) => cambiar({ ...bloque, horario })} />
    {bloque.horario.medicos.length < seleccionados.length && <p className="generacion-area-preaviso">
      {seleccionados.length} {seleccionados.length === 1 ? 'consultorio requiere' : 'consultorios requieren'} atención en este bloque.
      {' '}Médicos confirmados {bloque.horario.medicos.length}.
    </p>}
    <div className="generador-acciones">
      <button className="boton boton--fantasma" type="button" onClick={quitar}>
        <Trash2 size={15} aria-hidden="true" /> Quitar bloque
      </button>
    </div>
  </fieldset>;
}

export default function EditorSemanaArea({ patron, consultorios, profesionales, cambiar }) {
  const abiertos = consultorios.filter((sala) => !patron.cerrados.includes(sala.id));

  function cerrarConsultorio(sala, cerrado) {
    if (!cerrado) {
      cambiar({ ...patron, cerrados: patron.cerrados.filter((id) => id !== sala.id),
        semana: [...patron.semana, bloqueNuevo([sala])] });
      return;
    }
    const semana = patron.semana.flatMap((bloque) => {
      const ids = bloque.consultorios.filter((id) => id !== sala.id);
      if (!ids.length) return [];
      const etiquetas = especialidadesComunes(consultorios.filter((item) => ids.includes(item.id)));
      return [{ ...bloque, consultorios: ids, horario: acomodarHorario(bloque.horario, etiquetas, profesionales) }];
    });
    cambiar({ semana, cerrados: [...patron.cerrados, sala.id],
      excepciones: patron.excepciones.filter((fila) => fila.idConsultorio !== sala.id) });
  }

  return <section className="generador-seccion" aria-label="Semana tipo">
    <div><h3>Semana tipo</h3><p>Marca los días de atención y confirma los médicos que pueden cubrir cada bloque.</p></div>
    {patron.semana.map((bloque) => <BloqueSemana key={bloque.clave} bloque={bloque}
      consultorios={abiertos} profesionales={profesionales}
      cambiar={(nuevo) => cambiar({ ...patron, semana: patron.semana.map((item) => item.clave === nuevo.clave ? nuevo : item) })}
      quitar={() => cambiar({ ...patron, semana: patron.semana.filter((item) => item.clave !== bloque.clave) })} />)}
    <div className="generador-acciones">
      <button className="boton boton--secundario" type="button" disabled={!abiertos.length} onClick={() =>
        cambiar({ ...patron, semana: [...patron.semana, bloqueNuevo(abiertos.slice(0, 1))] })}>
        <Plus size={15} aria-hidden="true" /> Agregar bloque
      </button>
    </div>
    <details className="generacion-area-grupo">
      <summary>Consultorios sin atención este mes</summary>
      <div className="generacion-area-lista-opciones">
        {consultorios.map((sala) => <label key={sala.id}>
          <input type="checkbox" checked={patron.cerrados.includes(sala.id)} onChange={(evento) =>
            cerrarConsultorio(sala, evento.target.checked)} />
          {sala.codigo} · {sala.nombre}
        </label>)}
      </div>
    </details>
  </section>;
}
