import CampoFormulario from '../../components/CampoFormulario';

export default function CamposHorarioArea({ horario, especialidades, profesionales, cambiar }) {
  const compatibles = profesionales.filter((persona) => persona.estado === 'Activo'
    && persona.especialidades.some((etiqueta) => etiqueta.id === horario.idEtiqueta));

  function elegirMedico(id, marcado) {
    const medicos = marcado ? [...horario.medicos, id] : horario.medicos.filter((persona) => persona !== id);
    cambiar({ ...horario, medicos });
  }

  return <>
    <div className="generacion-area-campos">
      <CampoFormulario etiqueta="Hora de inicio">
        <input required type="time" value={horario.horaInicio} onChange={(evento) =>
          cambiar({ ...horario, horaInicio: evento.target.value })} />
      </CampoFormulario>
      <CampoFormulario etiqueta="Hora de fin">
        <input required type="time" value={horario.horaFin} onChange={(evento) =>
          cambiar({ ...horario, horaFin: evento.target.value })} />
      </CampoFormulario>
      {especialidades.length > 1 && <CampoFormulario etiqueta="Especialidad">
        <select required value={horario.idEtiqueta} onChange={(evento) =>
          cambiar({ ...horario, idEtiqueta: evento.target.value, medicos: [] })}>
          <option value="">Selecciona</option>
          {especialidades.map((etiqueta) => <option key={etiqueta.id} value={etiqueta.id}>{etiqueta.nombre}</option>)}
        </select>
      </CampoFormulario>}
    </div>
    {especialidades.length === 1 && <p className="generacion-area-etiqueta">{especialidades[0].nombre}</p>}
    {especialidades.length === 0 && <p>Elige consultorios con una especialidad en común para este bloque.</p>}
    {horario.idEtiqueta && <fieldset className="generacion-area-opciones">
      <legend>Médicos disponibles</legend>
      {compatibles.length ? <div className="generacion-area-lista-opciones">
        {compatibles.map((persona) => <label key={persona.id}>
          <input type="checkbox" checked={horario.medicos.includes(persona.id)} onChange={(evento) =>
            elegirMedico(persona.id, evento.target.checked)} />
          {persona.nombre}
        </label>)}
      </div> : <p>Esta especialidad requiere un médico activo con una etiqueta compatible.</p>}
    </fieldset>}
  </>;
}
