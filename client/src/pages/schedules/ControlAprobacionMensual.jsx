import { useCallback, useState } from 'react';
import TablaAdaptable from '../../components/TablaAdaptable';
import VentanaModal from '../../components/VentanaModal';
import { cambiarAprobacionMensual, obtenerHistorialMensual } from '../../services/aprobacionMensual';
import { useConsultaAtencion } from '../../hooks/useAtencion';
import { mostrarFecha } from '../../utils/validacionesProgramacion';

const columnasAprobacion = [
  { titulo: 'Fecha', mostrar: (turno) => mostrarFecha(turno.fecha) },
  { titulo: 'Profesional', mostrar: (turno) => turno.profesional },
  { titulo: 'Consultorio', mostrar: (turno) => turno.consultorio },
  { titulo: 'Horas', mostrar: (turno) => turno.horaInicio + ' a ' + turno.horaFin },
];

function HistorialMensual({ plan, cerrar }) {
  const consulta = useConsultaAtencion(useCallback((opciones) => obtenerHistorialMensual(plan.id, opciones), [plan.id]));
  const formato = new Intl.DateTimeFormat('es-PE', { timeZone: plan.zonaHoraria, dateStyle: 'short', timeStyle: 'short' });
  const mostrar = (valor) => formato.format(new Date(valor));
  const columnas = [
    { titulo: 'Inicio', mostrar: (turno) => mostrar(turno.start_at_shift) },
    { titulo: 'Fin', mostrar: (turno) => mostrar(turno.end_at_shift) },
    { titulo: 'Etiqueta', mostrar: (turno) => turno.nombre_etiqueta || '—' },
    { titulo: 'Estado', mostrar: (turno) => turno.status_shift === 'approved' ? 'Aprobado' : 'Cancelado' },
  ];
  return <VentanaModal titulo="Versiones aprobadas anteriores" descripcion="Las copias conservan los turnos tal como estaban antes de reabrir el mes." cerrar={cerrar}>
    <div className="formulario-planificador">
      {consulta.cargando && <p role="status">Cargando versiones…</p>}
      {consulta.error && <div role="alert"><p>{consulta.error}</p><button className="boton boton--secundario" type="button" onClick={consulta.recargar}>Reintentar</button></div>}
      {consulta.datos && (consulta.datos.length ? consulta.datos.map((version) => <details className="atencion-version" key={version.version}>
        <summary>Versión {version.version} · Archivada {mostrar(version.archivadoEn)} · {version.contenido.turnos.length} turnos</summary>
        <TablaAdaptable etiqueta={`Turnos de la versión ${version.version}`} columnas={columnas}
          filas={version.contenido.turnos.map((turno) => ({ ...turno, id: turno.id_shift }))} />
      </details>) : <p>El mes aún no tiene versiones archivadas por reapertura.</p>)}
    </div>
  </VentanaModal>;
}

export default function ControlAprobacionMensual({ plan, area, datos, consulta }) {
  const [confirmar, cambiarConfirmar] = useState(false);
  const [historial, cambiarHistorial] = useState(false);
  if (!plan || !area || !datos.permisos.esAdministrador) return null;
  const reabrir = plan.estado === 'Aprobado';
  const turnos = datos.turnos.filter((turno) => turno.idPlan === plan.id && !['Cancelado', 'Sustituido'].includes(turno.estado));
  const ejecutar = async () => {
    const exito = await consulta.ejecutar((opciones) => cambiarAprobacionMensual(plan, reabrir, opciones),
      reabrir ? 'Mes reabierto. Se archivó la versión aprobada y se conservaron las citas.' : 'Mes aprobado. Sus turnos ya permiten agendar citas.');
    if (exito) cambiarConfirmar(false);
  };
  return <>
    <div className="panel atencion-aprobacion"><div><strong>{area.nombre} · Versión {plan.version} · {plan.estado}</strong>
      <p>La aprobación abarca los consultorios de esta unidad durante el mes.</p></div>
      <div className="atencion-acciones"><button className="boton boton--secundario" disabled={consulta.cargando || consulta.guardando} onClick={() => cambiarHistorial(true)}>Ver versiones</button>
        {['Borrador', 'Aprobado'].includes(plan.estado) && <button className={`boton ${reabrir ? 'boton--secundario' : 'boton--primario'}`} disabled={consulta.cargando || consulta.guardando || (!reabrir && !turnos.length)}
          onClick={() => { consulta.limpiarError(); cambiarConfirmar(true); }}>{reabrir ? 'Reabrir mes' : 'Aprobar mes'}</button>}</div>
    </div>
    {confirmar && <VentanaModal titulo={reabrir ? 'Reabrir mes aprobado' : 'Aprobar programación mensual'}
      descripcion={`${area.nombre} · ${plan.periodo} · ${turnos.length} turnos`} ocupado={consulta.guardando}
      cerrar={() => cambiarConfirmar(false)} pie={<>
        <button className="boton boton--secundario" type="button" disabled={consulta.guardando} onClick={() => cambiarConfirmar(false)}>Volver</button>
        <button className={`boton ${reabrir ? 'boton--peligro' : 'boton--primario'}`} type="button"
          disabled={consulta.guardando || consulta.cargando} onClick={ejecutar}>
          {consulta.guardando ? 'Guardando…' : reabrir ? 'Confirmar reapertura' : 'Confirmar aprobación'}
        </button>
      </>}>
      <div className="formulario-planificador">
        {consulta.error && <p className="atencion-error" role="alert">{consulta.error}</p>}
        <p>{reabrir ? 'Se archivará la versión aprobada. Los turnos y sus citas conservarán su identidad. No se podrán agendar nuevas citas hasta volver a aprobar el mes; cualquier cambio que afecte una cita deberá resolverse antes.'
          : 'Se comprobarán los cruces, los recursos, los permisos del personal y los límites institucionales de todos los turnos del área.'}</p>
        {turnos.length > 0 && <TablaAdaptable etiqueta="Turnos del área" columnas={columnasAprobacion} filas={turnos} />}
      </div>
    </VentanaModal>}
    {historial && <HistorialMensual plan={plan} cerrar={() => cambiarHistorial(false)} />}
  </>;
}
