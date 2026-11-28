import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { crearPlan, listarPlanes } from '../services/planesMensuales.js';
import { aplicarHorario, cargarInsumosGenerador, guardarInsumosGenerador, simularHorario } from '../services/generadorHorarios.js';

export default function useGeneradorHorarios({ plan, idArea, periodo, alCambiar }) {
  const navegar = useNavigate();
  const [idPlan, cambiarPlan] = useState(plan?.id ?? '');
  const [carga, cambiarCarga] = useState(Boolean(plan));
  const [intento, cambiarIntento] = useState(0);
  const [operacion, cambiarOperacion] = useState('');
  const [error, cambiarError] = useState('');
  const [conflicto, cambiarConflicto] = useState(false);
  const [insumos, cambiarInsumos] = useState(null);
  const [propuesta, cambiarPropuesta] = useState(null);
  const [aplicados, cambiarAplicados] = useState(0);
  const controlOperacion = useRef(null);

  const registrarFallo = useCallback((fallo) => {
    if (fallo.estado === 401) navegar('/iniciar-sesion', { replace: true, state: { destino: '/horarios' } });
    cambiarError(fallo.message);
    cambiarConflicto([403, 409].includes(fallo.estado));
  }, [navegar]);

  useEffect(() => () => controlOperacion.current?.abort(), []);

  useEffect(() => {
    if (!idPlan) return;
    const controlador = new AbortController();
    cambiarCarga(true);
    cambiarError('');
    cambiarConflicto(false);
    cargarInsumosGenerador(idPlan, { senal: controlador.signal })
      .then((respuesta) => { if (!controlador.signal.aborted) cambiarInsumos(respuesta); })
      .catch((fallo) => { if (!controlador.signal.aborted) registrarFallo(fallo); })
      .finally(() => { if (!controlador.signal.aborted) cambiarCarga(false); });
    return () => controlador.abort();
  }, [idPlan, intento, registrarFallo]);

  async function ejecutar(nombre, tarea) {
    if (controlOperacion.current) return false;
    const controlador = new AbortController();
    controlOperacion.current = controlador;
    cambiarOperacion(nombre);
    cambiarError('');
    cambiarConflicto(false);
    try {
      const resultado = await tarea({ senal: controlador.signal });
      return controlador.signal.aborted ? false : resultado;
    } catch (fallo) {
      if (!controlador.signal.aborted) registrarFallo(fallo);
      return false;
    } finally {
      controlOperacion.current = null;
      if (!controlador.signal.aborted) cambiarOperacion('');
    }
  }

  async function abrirBorrador() {
    const creado = await ejecutar('creando', async (opciones) => {
      try {
        return await crearPlan({ idUnidad: idArea, periodo }, opciones);
      } catch (fallo) {
        if (fallo.estado !== 409) throw fallo;
        const planes = await listarPlanes({ idUnidad: idArea, periodo }, opciones);
        const borrador = planes.find((registro) => registro.estado === 'Borrador');
        if (!borrador) throw fallo;
        return borrador;
      }
    });
    if (creado) {
      cambiarPlan(creado.id);
      alCambiar();
    }
  }

  async function guardar(campo, filas) {
    cambiarPropuesta(null);
    const { demanda, disponibilidades, revision } = insumos;
    const datos = { demanda, disponibilidades, [campo]: filas };
    const guardados = await ejecutar('guardando', (opciones) => guardarInsumosGenerador(idPlan, datos, revision, opciones));
    if (!guardados) return false;
    cambiarInsumos(guardados);
    alCambiar();
    return true;
  }

  async function simular() {
    cambiarPropuesta(null);
    const resultado = await ejecutar('simulando', (opciones) => simularHorario(idPlan, insumos.revision, opciones));
    if (resultado) cambiarPropuesta(resultado);
  }

  async function aplicar() {
    const resultado = await ejecutar('aplicando', (opciones) => aplicarHorario(idPlan, propuesta, opciones));
    if (resultado) {
      cambiarAplicados(resultado);
      cambiarPropuesta(null);
      alCambiar();
    }
  }

  function recargar() {
    cambiarInsumos(null);
    cambiarPropuesta(null);
    cambiarIntento((valor) => valor + 1);
  }

  return { idPlan, carga, operacion, error, conflicto, insumos, propuesta, aplicados,
    abrirBorrador, guardar, simular, aplicar, recargar };
}
