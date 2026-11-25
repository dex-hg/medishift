import { useEffect, useRef, useState } from 'react';
import { LogOut, Settings, UserRound } from 'lucide-react';
import VentanaModal from './VentanaModal';

const opcionesCuenta = [
  { etiqueta: 'Mi perfil', icono: UserRound, guia: 'Actualiza tu nombre o contraseña.' },
  { etiqueta: 'Configuraciones', icono: Settings, guia: 'Cambia tu horario inicial y tus preferencias.',
    guiaAdministrador: 'Cambia tus preferencias y las reglas de horarios de la institución.' },
  { etiqueta: 'Cerrar sesión', icono: LogOut, guia: 'Termina el acceso desde el menú de usuario o la barra lateral.' },
];

export default function GuiaInicio({ grupos, administrador, cerrar }) {
  const [indice, cambiarIndice] = useState(0);
  const titulo = useRef(null);
  const pasos = [...grupos.map((grupo) => ({ titulo: grupo.tituloGuia, enlaces: grupo.enlaces })),
    { titulo: 'Tu cuenta', enlaces: opcionesCuenta }];
  const pasoActual = Math.min(indice, pasos.length - 1);
  const paso = pasos[pasoActual];
  const ultimo = pasoActual === pasos.length - 1;
  useEffect(() => { titulo.current?.focus(); }, [pasoActual]);

  return <VentanaModal titulo="Guía de MediShift" descripcion={`Paso ${pasoActual + 1} de ${pasos.length}`} cerrar={cerrar}
    pie={<>
      <button className="boton boton--fantasma" type="button" onClick={cerrar}>Saltar guía</button>
      {pasoActual > 0 && <button className="boton boton--secundario" type="button" onClick={() => cambiarIndice(pasoActual - 1)}>
        Atrás
      </button>}
      <button className="boton boton--primario" type="button" onClick={ultimo ? cerrar : () => cambiarIndice(pasoActual + 1)}>
        {ultimo ? 'Finalizar' : 'Siguiente'}
      </button>
    </>}>
    <section className="guia-inicio">
      <h3 ref={titulo} tabIndex={-1}>{paso.titulo}</h3>
      {pasoActual === 0 && !ultimo && <p>En escritorio, las pestañas están a la izquierda. En móvil, abre el menú arriba a la izquierda.</p>}
      {ultimo && <p>Abre el menú de usuario arriba a la derecha. Allí también puedes volver a consultar esta guía.</p>}
      <dl className="guia-inicio__opciones">
        {paso.enlaces.map(({ etiqueta, icono: Icono, guia, guiaDoctor, guiaAdministrador }) => <div key={etiqueta}>
          <dt><Icono size={17} aria-hidden="true" /> {etiqueta}</dt>
          <dd>{administrador ? guiaAdministrador || guia : guiaDoctor || guia}</dd>
        </div>)}
      </dl>
    </section>
  </VentanaModal>;
}
