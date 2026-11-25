import { useRef, useState } from 'react';
import { finalizarTutorial } from '../services/sesion';

export default function useTutorialCuenta(sesion) {
  const [ocultado, cambiarOcultado] = useState(false);
  const [abiertoManualmente, cambiarAbiertoManualmente] = useState(false);
  const [error, cambiarError] = useState('');
  const [guardando, cambiarGuardando] = useState(false);
  const estadoGuardado = useRef({ enCurso: false, completado: false });
  const pendiente = sesion.tutorialPendiente && (sesion.esAdministrador || sesion.esDoctor);

  const guardar = async () => {
    const estado = estadoGuardado.current;
    if (!pendiente || estado.enCurso || estado.completado) return;
    estado.enCurso = true;
    cambiarGuardando(true);
    try {
      await finalizarTutorial();
      estado.completado = true;
      cambiarError('');
    } catch (fallo) {
      if (fallo.estado !== 401) cambiarError('No se pudo guardar que ya viste la guía.');
    } finally {
      estado.enCurso = false;
      cambiarGuardando(false);
    }
  };

  const cerrar = () => {
    cambiarAbiertoManualmente(false);
    cambiarOcultado(true);
    guardar();
  };

  return {
    mostrar: abiertoManualmente || (pendiente && !ocultado),
    abrir: () => cambiarAbiertoManualmente(true),
    cerrar, error: pendiente ? error : '', guardando, guardar,
  };
}
