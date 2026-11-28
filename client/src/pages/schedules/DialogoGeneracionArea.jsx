import { useEffect, useId, useRef, useState } from 'react';
import { CalendarPlus, Save } from 'lucide-react';
import VentanaModal from '../../components/VentanaModal';
import { aplicarGeneracionArea, simularGeneracionArea } from '../../services/generacionArea';
import { nombreMes } from '../../utils/calendarioMensual';
import { datosPatron, inicializarPatron } from '../../utils/patronGeneracionArea';
import EditorExcepcionesArea from './EditorExcepcionesArea';
import EditorSemanaArea from './EditorSemanaArea';
import ResumenGeneracionArea from './ResumenGeneracionArea';

const MENSAJES = {
  SIN_DEMANDA: 'El patrón no necesita turnos para las fechas restantes del mes.',
  CUBIERTO: 'Los turnos existentes cubren las franjas requeridas.',
  COMPLETO: 'Todas las franjas requeridas quedan cubiertas.',
  INCOMPLETO: 'Algunas franjas quedan pendientes. Puedes resolverlas en el borrador antes de aprobar el mes.',
  LIMITE: 'El cálculo se agotó antes de obtener una propuesta. Intenta generarla nuevamente.',
};

export default function DialogoGeneracionArea({ area, periodo, hoy, datos, configuracion, cargando, errorCarga,
  recargar, cerrar, alGuardar, manejarAcceso }) {
  const [patron, cambiarPatron] = useState(() => configuracion
    ? inicializarPatron(configuracion.patron, configuracion.consultorios, datos.profesionales) : null);
  const [propuesta, cambiarPropuesta] = useState(null);
  const [error, cambiarError] = useState('');
  const [operacion, cambiarOperacion] = useState('');
  const controlador = useRef(null);
  const tituloRevision = useRef(null);
  const avisoError = useRef(null);
  const idFormulario = useId();
  const ocupado = Boolean(operacion);
  const consultorios = configuracion?.consultorios ?? [];
  const editables = consultorios.filter((sala) => sala.editable);
  const bloqueado = cargando || Boolean(errorCarga);

  useEffect(() => () => controlador.current?.abort(), []);
  useEffect(() => {
    if (configuracion) cambiarPatron((anterior) => inicializarPatron(anterior ? datosPatron(anterior) : configuracion.patron,
      configuracion.consultorios, datos.profesionales));
  }, [configuracion]);
  useEffect(() => {
    if (propuesta) tituloRevision.current?.focus();
  }, [propuesta]);
  useEffect(() => { if (error) avisoError.current?.focus(); }, [error]);

  async function ejecutar(tipo) {
    if (controlador.current || bloqueado) return;
    const solicitud = new AbortController();
    controlador.current = solicitud;
    cambiarOperacion(tipo);
    cambiarError('');
    try {
      if (tipo === 'generar') {
        const vista = await simularGeneracionArea(area.id, periodo, datosPatron(patron), { senal: solicitud.signal });
        if (!solicitud.signal.aborted) cambiarPropuesta(vista);
      } else {
        const cantidad = await aplicarGeneracionArea(area.id, propuesta, { senal: solicitud.signal });
        if (!solicitud.signal.aborted) alGuardar(cantidad);
      }
    } catch (fallo) {
      if (solicitud.signal.aborted) return;
      manejarAcceso(fallo);
      cambiarError(fallo.tipo === 'tiempo' && tipo === 'guardar'
        ? 'La confirmación tardó demasiado. Puedes reintentar el guardado de esta propuesta.' : fallo.message);
      if (fallo.estado === 409) {
        cambiarPropuesta(null);
        recargar();
      }
    } finally {
      if (!solicitud.signal.aborted) {
        controlador.current = null;
        cambiarOperacion('');
      }
    }
  }

  const pie = configuracion && editables.length > 0 && patron ? <>
    <button className="boton boton--secundario" type="button" disabled={ocupado} onClick={propuesta ? () => {
      cambiarPropuesta(null);
      cambiarError('');
    } : cerrar}>{propuesta ? 'Ajustar semana tipo' : 'Cancelar'}</button>
    {propuesta ? <button className="boton boton--primario" type="button" disabled={ocupado || bloqueado || !propuesta.id}
      onClick={() => ejecutar('guardar')}><Save size={17} aria-hidden="true" /> Guardar como borrador</button>
      : <button className="boton boton--primario" type="submit" form={idFormulario} disabled={ocupado || bloqueado}>
        <CalendarPlus size={17} aria-hidden="true" /> Generar propuesta</button>}
  </> : null;

  return <VentanaModal titulo="Generar horario del área" descripcion={area.nombre + ' · ' + nombreMes(periodo)}
    ocupado={ocupado} cerrar={cerrar} pie={pie}>
    <div className="generador-contenido" aria-busy={ocupado || cargando}>
      {cargando && <p role="status">Cargando los consultorios del área…</p>}
      {errorCarga && <div className="planificador-error" role="alert"><p>{errorCarga}</p>
        <button className="boton boton--secundario" type="button" onClick={recargar}>Reintentar</button></div>}
      {error && <p className="planificador-error" role="alert" tabIndex={-1} ref={avisoError}>{error}</p>}
      {ocupado && <p className="generador-progreso" role="status">
        {operacion === 'generar' ? 'Distribuyendo los turnos entre los consultorios…' : 'Guardando el horario del área…'}
      </p>}
      {configuracion && <section className="generador-seccion" aria-label="Consultorios incluidos">
        {consultorios.length > 0 ? <details className="generacion-area-grupo">
          <summary>Consultorios incluidos · {consultorios.length}</summary>
          <ul className="generacion-area-alcance">{consultorios.map((sala) => <li key={sala.id}>
            <strong>{sala.codigo} · {sala.nombre}</strong><span>{sala.unidad}{!sala.editable && ' · ' + sala.estadoPlan}</span>
          </li>)}</ul>
        </details> : <p>Agrega un consultorio activo al área para generar el horario.</p>}
        {consultorios.length > 0 && !editables.length && <p>Los planes del área están cerrados a cambios. Reabre los planes que necesites modificar.</p>}
        {editables.length > 0 && editables.length < consultorios.length && <p>El cálculo conserva los turnos de los planes pendientes o aprobados.</p>}
      </section>}
      {patron && editables.length > 0 && !propuesta && <form id={idFormulario} onSubmit={(evento) => { evento.preventDefault(); ejecutar('generar'); }}>
        <fieldset className="generacion-area-editor" disabled={ocupado || bloqueado}>
          <EditorSemanaArea patron={patron} consultorios={editables} profesionales={datos.profesionales} cambiar={cambiarPatron} />
          <EditorExcepcionesArea patron={patron} consultorios={editables} profesionales={datos.profesionales}
            periodo={periodo} hoy={hoy} cambiar={cambiarPatron} />
        </fieldset>
      </form>}
      {propuesta && <section className="generador-seccion">
        <h3 tabIndex={-1} ref={tituloRevision}>Revisar propuesta</h3>
        <p>{propuesta.estado === 'INCOMPLETO' && !propuesta.id
          ? 'Quedan franjas pendientes. Revisa los motivos por consultorio y ajusta las horas o los médicos confirmados.'
          : MENSAJES[propuesta.estado]}</p>
        {propuesta.calculoLimitado && propuesta.estado !== 'LIMITE' && <p>El cálculo terminó con las asignaciones comprobadas hasta ese momento.</p>}
        {propuesta.asignaciones.length > 0 && <p>{propuesta.asignaciones.length} {propuesta.asignaciones.length === 1 ? 'turno nuevo' : 'turnos nuevos'}.</p>}
        <ResumenGeneracionArea area={area} configuracion={configuracion} datos={datos} propuesta={propuesta} cerrados={patron.cerrados} />
      </section>}
    </div>
  </VentanaModal>;
}
