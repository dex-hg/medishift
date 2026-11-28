import { useState } from 'react';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import CampoFormulario from '../../components/CampoFormulario';
import { finDelMes } from '../../services/planesMensuales';

const textoHora = (hora) => hora.endsWith(':00') && hora.length === 8 ? hora.slice(0, 5) : hora;

export default function EditorInsumosGenerador({ tipo, filas, opciones, periodo, hoy, ocupado, guardar }) {
  const esDemanda = tipo === 'demanda';
  const campo = esDemanda ? 'idEtiqueta' : 'idProfesional';
  const hasta = finDelMes(periodo);
  const desde = hoy > `${periodo}-01` ? hoy : `${periodo}-01`;
  const inicial = () => ({ id: null, [campo]: opciones[0]?.id || '', fecha: desde <= hasta ? desde : '',
    horaInicio: '', horaFin: '', ...(esDemanda ? { cantidad: 1 } : {}) });
  const [formulario, cambiarFormulario] = useState(inicial);
  const [filtro, cambiarFiltro] = useState('');
  const [errorLocal, cambiarErrorLocal] = useState('');
  const nombres = new Map(opciones.map((opcion) => [opcion.id, opcion.nombre]));
  const visibles = esDemanda || !filtro ? filas : filas.filter((fila) => fila.idProfesional === filtro);

  function cambiar(campo, valor) {
    cambiarFormulario((anterior) => ({ ...anterior, [campo]: valor }));
    cambiarErrorLocal('');
  }

  function cancelar() {
    cambiarFormulario(inicial());
    cambiarErrorLocal('');
  }

  function editar(fila) {
    cambiarFormulario({ ...fila, horaInicio: fila.horaInicio.slice(0, 5), horaFin: fila.horaFin.slice(0, 5) });
    cambiarErrorLocal('');
  }

  async function enviar(evento) {
    evento.preventDefault();
    if (ocupado) return;
    if (formulario.horaInicio >= formulario.horaFin) {
      cambiarErrorLocal('La hora de fin debe ser posterior a la de inicio.');
      return;
    }
    const siguiente = { ...formulario, ...(esDemanda ? { cantidad: Number(formulario.cantidad) } : {}) };
    const actualizadas = siguiente.id
      ? filas.map((fila) => fila.id === siguiente.id ? siguiente : fila)
      : [...filas, siguiente];
    if (await guardar(tipo, actualizadas)) {
      cambiarFormulario({ ...inicial(), fecha: formulario.fecha, [campo]: formulario[campo] });
      cambiarErrorLocal('');
    }
  }

  async function quitar(fila) {
    if (await guardar(tipo, filas.filter((registro) => registro.id !== fila.id)) && formulario.id === fila.id) cancelar();
  }

  return <section className="generador-seccion">
    <div>
      <h3>{esDemanda ? 'Franjas requeridas' : 'Disponibilidad confirmada'}</h3>
      <p>{esDemanda ? 'Indica el mínimo de profesionales simultáneos para cada fecha, franja y etiqueta.'
        : 'Registra las horas que cada profesional puede cubrir. Se usan en todas las áreas de la institución.'}</p>
    </div>
    {desde <= hasta && opciones.length > 0 ? <form className="generador-formulario" onSubmit={enviar}>
      <fieldset disabled={ocupado}>
        <CampoFormulario etiqueta={esDemanda ? 'Etiqueta' : 'Profesional'}>
          <select required value={formulario[campo]} onChange={(evento) => cambiar(campo, evento.target.value)}>
            <option value="" disabled>Selecciona</option>
            {opciones.map((opcion) => <option key={opcion.id} value={opcion.id}>{opcion.nombre}</option>)}
          </select>
        </CampoFormulario>
        <CampoFormulario etiqueta="Fecha">
          <input required type="date" min={desde} max={hasta} value={formulario.fecha}
            onChange={(evento) => cambiar('fecha', evento.target.value)} />
        </CampoFormulario>
        <CampoFormulario etiqueta="Hora de inicio">
          <input required type="time" value={formulario.horaInicio} onChange={(evento) => cambiar('horaInicio', evento.target.value)} />
        </CampoFormulario>
        <CampoFormulario etiqueta="Hora de fin">
          <input required type="time" value={formulario.horaFin} onChange={(evento) => cambiar('horaFin', evento.target.value)} />
        </CampoFormulario>
        {esDemanda && <CampoFormulario etiqueta="Mínimo de profesionales">
          <input required type="number" min="1" max="32767" step="1" value={formulario.cantidad}
            onChange={(evento) => cambiar('cantidad', evento.target.value)} />
        </CampoFormulario>}
      </fieldset>
      {errorLocal && <p className="planificador-error" role="alert">{errorLocal}</p>}
      <div className="generador-acciones">
        <button type="submit" className="boton boton--secundario" disabled={ocupado}>
          {formulario.id ? <Pencil size={15} aria-hidden="true" /> : <Plus size={15} aria-hidden="true" />}
          {formulario.id ? 'Guardar edición' : esDemanda ? 'Agregar franja' : 'Agregar disponibilidad'}
        </button>
        {formulario.id && <button type="button" className="boton boton--fantasma" disabled={ocupado} onClick={cancelar}>Cancelar edición</button>}
      </div>
    </form> : <p>{desde > hasta ? 'Este mes ya terminó.' : esDemanda
      ? 'Configura una etiqueta activa en el área para agregar franjas.'
      : 'Registra un profesional activo para cargar disponibilidad.'}</p>}
    {!esDemanda && filas.length > 0 && <CampoFormulario etiqueta="Ver disponibilidades por profesional">
      <select value={filtro} onChange={(evento) => cambiarFiltro(evento.target.value)}>
        <option value="">Todos</option>
        {opciones.map((opcion) => <option key={opcion.id} value={opcion.id}>{opcion.nombre}</option>)}
      </select>
    </CampoFormulario>}
    {visibles.length ? <ul className="generador-lista" aria-label={esDemanda ? 'Franjas guardadas' : 'Disponibilidades guardadas'}>
      {visibles.map((fila) => {
        const nombre = nombres.get(fila[campo]) || 'Registro de catálogo inactivo';
        const cuando = `${fila.fecha} · ${textoHora(fila.horaInicio)} a ${textoHora(fila.horaFin)}`;
        return <li key={fila.id}>
          <div><strong>{nombre}</strong>
            <span>{cuando}{esDemanda && ` · Mínimo ${fila.cantidad}`}</span>
          </div>
          {fila.fecha >= hoy && <div className="generador-acciones">
            <button type="button" className="boton-icono" aria-label={`Editar ${nombre}, ${cuando}`}
              disabled={ocupado || !nombres.has(fila[campo])} onClick={() => editar(fila)}>
              <Pencil size={16} aria-hidden="true" />
            </button>
            <button type="button" className="boton-icono" aria-label={`Quitar ${nombre}, ${cuando}`}
              disabled={ocupado} onClick={() => quitar(fila)}><Trash2 size={16} aria-hidden="true" /></button>
          </div>}
        </li>;
      })}
    </ul> : <p role="status">{esDemanda ? 'Todavía no hay franjas requeridas para este mes.' : 'No hay disponibilidad registrada en esta vista.'}</p>}
  </section>;
}
