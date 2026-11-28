import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { cargarGeneracionArea } from '../../services/generacionArea';
import DialogoGeneracionArea from './DialogoGeneracionArea';
import ResumenGeneracionArea, { totalCobertura } from './ResumenGeneracionArea';

export default function ControlGeneracionArea({ area, periodo, hoy, datos, abierto, cerrar, recargarMes }) {
  const navegar = useNavigate();
  const [configuracion, cambiarConfiguracion] = useState(null);
  const [cargando, cambiarCarga] = useState(true);
  const [error, cambiarError] = useState('');
  const [intento, cambiarIntento] = useState(0);
  const [mensaje, cambiarMensaje] = useState('');
  const manejarAcceso = useCallback((fallo) => {
    if (fallo.estado === 401) navegar('/iniciar-sesion', { replace: true, state: { destino: '/horarios' } });
  }, [navegar]);

  useEffect(() => {
    const solicitud = new AbortController();
    cambiarCarga(true);
    cambiarError('');
    cargarGeneracionArea(area.id, periodo, { senal: solicitud.signal }).then((resultado) => {
      if (!solicitud.signal.aborted) cambiarConfiguracion(resultado);
    }).catch((fallo) => {
      if (solicitud.signal.aborted) return;
      manejarAcceso(fallo);
      cambiarError(fallo.message);
    }).finally(() => { if (!solicitud.signal.aborted) cambiarCarga(false); });
    return () => solicitud.abort();
  }, [area.id, periodo, datos, intento, manejarAcceso]);

  const mostrarCobertura = configuracion && (configuracion.cobertura.length || configuracion.coberturaAnterior.length);
  const pendientes = configuracion && totalCobertura(configuracion.cobertura);
  const incompleto = pendientes && (pendientes.cubiertos !== pendientes.requeridos || configuracion.coberturaAnterior.length > 0);

  function alGuardar(cantidad) {
    cambiarMensaje(cantidad === 0 ? 'Se guardaron las franjas de atención del área.' : cantidad === 1
      ? 'Se guardó un turno en borrador.' : 'Se guardaron ' + cantidad + ' turnos en borrador.');
    cerrar();
    recargarMes();
  }

  return <>
    {mensaje && <p className="planificador-exito" role="status">{mensaje}</p>}
    {Boolean(mostrarCobertura) && <section className="panel generacion-area-panel" aria-label="Cobertura mensual del área">
      <h2>Cobertura mensual</h2>
      {incompleto && <p>Completa las franjas pendientes de cada unidad para aprobar su plan mensual.</p>}
      <ResumenGeneracionArea area={area} configuracion={configuracion} datos={datos} />
    </section>}
    {abierto && <DialogoGeneracionArea area={area} periodo={periodo} hoy={hoy} datos={datos} configuracion={configuracion}
      cargando={cargando} errorCarga={error} cerrar={cerrar} alGuardar={alGuardar} manejarAcceso={manejarAcceso}
      recargar={() => { cambiarIntento((valor) => valor + 1); recargarMes(); }} />}
  </>;
}
