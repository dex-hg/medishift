import { ErrorProgramacion, solicitar } from './planificador.js';
import { periodoValido } from './planesMensuales.js';
import { UUID, REVISION } from '../utils/validacionesProgramacion.js';

const idValido = (valor) => typeof valor === 'string' && UUID.test(valor);
const estados = ['SIN_DEMANDA', 'CUBIERTO', 'COMPLETO', 'INCOMPLETO', 'LIMITE'];

function ruta(idArea) {
  if (!idValido(idArea)) throw new ErrorProgramacion('Selecciona un área válida.', { tipo: 'validacion' });
  return `/api/planificador/areas/${idArea}/generador`;
}

function comprobarPeriodo(periodo) {
  if (!periodoValido(periodo)) throw new ErrorProgramacion('Selecciona un mes válido.', { tipo: 'validacion' });
}

function invalida() {
  throw new ErrorProgramacion('El generador devolvió datos inválidos. Recarga el horario.', { tipo: 'respuesta' });
}

const entero = (valor) => Number.isSafeInteger(valor) && valor >= 0;
const franja = (fila) => fila && typeof fila.fecha === 'string' && typeof fila.horaInicio === 'string'
  && typeof fila.horaFin === 'string';

function comprobarCobertura(datos) {
  if (!Array.isArray(datos?.cobertura) || datos.cobertura.some((sala) => !idValido(sala?.idConsultorio)
      || !entero(sala.requeridos) || !entero(sala.cubiertos) || sala.requeridos < sala.cubiertos
      || !Array.isArray(sala.faltantes) || sala.faltantes.some((fila) => !franja(fila) || typeof fila.motivo !== 'string'))
    || !Array.isArray(datos.coberturaAnterior)
    || datos.coberturaAnterior.some((fila) => typeof fila?.unidad !== 'string' || !franja(fila.faltante))) invalida();
}

export async function cargarGeneracionArea(idArea, periodo, opciones) {
  comprobarPeriodo(periodo);
  const datos = await solicitar(`${ruta(idArea)}?periodo=${encodeURIComponent(periodo)}`, 'GET', opciones);
  comprobarCobertura(datos);
  if (!Array.isArray(datos.consultorios) || datos.consultorios.some((sala) =>
    !idValido(sala?.id) || typeof sala.editable !== 'boolean' || !Array.isArray(sala.especialidades))
    || (datos.patron != null && !['semana', 'excepciones', 'cerrados'].every((campo) => Array.isArray(datos.patron[campo])))) {
    invalida();
  }
  return datos;
}

export async function simularGeneracionArea(idArea, periodo, patron, opciones) {
  comprobarPeriodo(periodo);
  const datos = await solicitar(`${ruta(idArea)}/simular`, 'POST',
    { ...opciones, estadoEsperado: 200, datos: { periodo, patron } });
  comprobarCobertura(datos);
  if (!estados.includes(datos.estado) || typeof datos.calculoLimitado !== 'boolean'
    || !Array.isArray(datos.asignaciones) || datos.asignaciones.some((fila) => !franja(fila)
      || !idValido(fila.idProfesional) || !idValido(fila.idConsultorio) || !idValido(fila.idEspecialidad))
    || (datos.id != null && (!idValido(datos.id) || !REVISION.test(datos.revision)))) invalida();
  return datos;
}

export async function aplicarGeneracionArea(idArea, propuesta, opciones) {
  if (!idValido(propuesta?.id) || !REVISION.test(propuesta.revision)) {
    throw new ErrorProgramacion('Genera una propuesta vigente para guardar.', { tipo: 'validacion' });
  }
  const datos = await solicitar(`${ruta(idArea)}/propuestas/${propuesta.id}/aplicar`, 'POST',
    { ...opciones, estadoEsperado: 200, revision: propuesta.revision });
  if (!entero(datos?.cantidad)) invalida();
  return datos.cantidad;
}
