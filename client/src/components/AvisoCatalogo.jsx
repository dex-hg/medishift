import { AlertCircle, CheckCircle2, LoaderCircle } from 'lucide-react';
import VentanaModal from './VentanaModal';

export function AvisoCatalogo({ cargando = false, error = '', mensaje = '', reintentar }) {
  if (cargando) return <div className="sin-resultados" role="status">
    <LoaderCircle size={28} aria-hidden="true" /><strong>Cargando registros…</strong>
  </div>;
  if (!error && !mensaje) return null;
  const Icono = error ? AlertCircle : CheckCircle2;
  return <div className={`aviso ${error ? 'aviso--restriccion' : 'aviso--resultado'}`} role={error ? 'alert' : 'status'}>
    <Icono size={18} aria-hidden="true" /><p>{error || mensaje}</p>
    {error && reintentar && <button className="boton boton--fantasma" type="button" onClick={reintentar}>Reintentar</button>}
  </div>;
}

export function ConfirmacionEliminar({ descripcion, eliminando, confirmar, cancelar, error }) {
  return <VentanaModal titulo="Eliminar registro" descripcion={`Se eliminará ${descripcion}. Esta acción no se puede deshacer.`}
    ocupado={eliminando} cerrar={cancelar} pie={<>
    <button className="boton boton--fantasma" type="button" onClick={cancelar} disabled={eliminando}>Cancelar</button>
    <button className="boton boton--peligro" type="button" onClick={confirmar} disabled={eliminando}>
      {eliminando ? 'Eliminando…' : 'Confirmar eliminación'}
    </button>
  </>}>
    {error && <div className="formulario-planificador"><p className="planificador-error" role="alert">{error}</p></div>}
  </VentanaModal>;
}
