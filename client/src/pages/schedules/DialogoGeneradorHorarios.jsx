import { useState } from 'react';
import { CalendarCheck2, Play } from 'lucide-react';
import VentanaModal from '../../components/VentanaModal';
import useGeneradorHorarios from '../../hooks/useGeneradorHorarios';
import { etiquetasDelArea, nombreMes } from '../../utils/calendarioMensual';
import EditorInsumosGenerador from './EditorInsumosGenerador';
import VistaPropuestaGenerador from './VistaPropuestaGenerador';

const SECCIONES = [['demanda', 'Demanda'], ['disponibilidades', 'Disponibilidad'], ['propuesta', 'Vista previa']];

export default function DialogoGeneradorHorarios({ area, periodo, plan, datos, hoy, cerrar, alCambiar }) {
  const estado = useGeneradorHorarios({ plan, idArea: area.id, periodo, alCambiar });
  const [seccion, cambiarSeccion] = useState('demanda');
  const ocupado = estado.carga || Boolean(estado.operacion);
  const bloqueo = ocupado || estado.conflicto;
  const editable = estado.insumos && !estado.aplicados;
  const existentes = datos.turnos.filter((turno) => turno.idPlan === estado.idPlan);
  const profesionales = datos.profesionales.filter((persona) => persona.estado === 'Activo');

  function simular() {
    cambiarSeccion('propuesta');
    return estado.simular();
  }

  const pie = <>
    <button type="button" className="boton boton--fantasma" disabled={ocupado} onClick={cerrar}>Cerrar</button>
    {!estado.idPlan && <button type="button" className="boton boton--primario" disabled={ocupado} onClick={estado.abrirBorrador}>
      Crear borrador
    </button>}
    {editable && (seccion === 'propuesta' && estado.propuesta?.estado === 'COMPLETO'
      ? <button type="button" className="boton boton--primario" disabled={bloqueo} onClick={estado.aplicar}>
        <CalendarCheck2 size={17} aria-hidden="true" /> Aplicar al borrador
      </button>
      : <button type="button" className="boton boton--primario" disabled={bloqueo} onClick={simular}>
        <Play size={16} aria-hidden="true" /> Simular horario
      </button>)}
  </>;

  return <VentanaModal titulo="Completar turnos" descripcion={`${area.nombre} · ${nombreMes(periodo)}`}
    cerrar={cerrar} ocupado={ocupado} pie={pie}>
    <div className="generador-contenido" aria-busy={ocupado}>
      {editable && <div className="generador-pestanas" role="group" aria-label="Secciones del generador">
        {SECCIONES.map(([clave, nombre]) => <button key={clave} type="button"
          className={`boton ${seccion === clave ? 'boton--secundario' : 'boton--fantasma'}`}
          aria-pressed={seccion === clave} onClick={() => cambiarSeccion(clave)} disabled={ocupado}>{nombre}</button>)}
      </div>}
      {estado.error && <div className="planificador-error" role="alert">
        <p>{estado.error}</p>
        {estado.idPlan && (!estado.insumos || estado.conflicto) &&
          <button type="button" className="boton boton--secundario" disabled={ocupado} onClick={estado.recargar}>Recargar datos</button>}
      </div>}
      {ocupado && <p className="generador-progreso" role="status">
        {{ creando: 'Creando el borrador…', guardando: 'Guardando los datos…', simulando: 'Simulando el horario…',
          aplicando: 'Guardando los turnos en el borrador…' }[estado.operacion] || 'Cargando los datos del borrador…'}
      </p>}
      {!estado.idPlan && !ocupado && <p>Crea el borrador del área para cargar la demanda mensual y simular los turnos.</p>}
      {estado.aplicados > 0 && <p role="status">{estado.aplicados === 1
        ? 'Se agregó 1 turno al borrador.' : `Se agregaron ${estado.aplicados} turnos al borrador.`}
      </p>}
      {editable && (seccion === 'propuesta'
        ? <VistaPropuestaGenerador propuesta={estado.propuesta} existentes={existentes} datos={datos} />
        : <EditorInsumosGenerador key={seccion} tipo={seccion} filas={estado.insumos[seccion]}
          opciones={seccion === 'demanda' ? etiquetasDelArea(area) : profesionales}
          periodo={periodo} hoy={hoy} ocupado={bloqueo} guardar={estado.guardar} />)}
    </div>
  </VentanaModal>;
}
