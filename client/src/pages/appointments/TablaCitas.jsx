import { Link } from 'react-router-dom';
import Estado from '../../components/Estado';
import TablaAdaptable from '../../components/TablaAdaptable';
import { accionesCita, etiquetasEstadoCita } from '../../utils/validacionesAtencion';

export default function TablaCitas({ citas, zonaHoraria, actuar, ocupado = false }) {
  if (!citas.length) return <p className="atencion-aviso">No hay citas registradas en esta consulta.</p>;
  const formato = new Intl.DateTimeFormat('es-PE', { timeZone: zonaHoraria, dateStyle: 'short', timeStyle: 'short' });
  const mostrar = (instante) => formato.format(new Date(instante));
  const columnas = [
    { titulo: 'Paciente', tipo: 'principal', mostrar: (cita) => <span className="dato-doble">
      <Link to={`/pacientes/${cita.idPaciente}`} className="planificador-enlace"><strong>{cita.paciente}</strong></Link>
      <small>{cita.codigoPaciente}</small>
    </span> },
    { titulo: 'Horario', mostrar: (cita) => <span className="dato-doble">
      <strong>{mostrar(cita.inicio)}</strong><small>Hasta {mostrar(cita.fin)}</small>
    </span> },
    { titulo: 'Médico y consultorio', mostrar: (cita) => <span className="dato-doble">
      <strong>{cita.profesional}</strong><small>{cita.consultorio}</small>
    </span> },
    { titulo: 'Estado', mostrar: (cita) => <Estado valor={etiquetasEstadoCita[cita.estado]} /> },
  ];
  if (actuar) columnas.push({
    titulo: 'Acciones', tipo: 'acciones', mostrar: (cita) => <div className="atencion-acciones">
      {accionesCita(cita).map((accion) => <button className="boton boton--fantasma" type="button" key={accion} disabled={ocupado}
        onClick={() => actuar(cita, accion)}>{accion === 'reprogramar' ? 'Reprogramar' : accion === 'cancelada' ? 'Cancelar cita' : accion === 'atendida' ? 'Marcar atendida' : 'No asistió'}</button>)}
    </div>,
  });
  return <TablaAdaptable etiqueta="Citas registradas" filas={citas} columnas={columnas} claseTabla="tabla-citas" />;
}
