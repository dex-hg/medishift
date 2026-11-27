import { ErrorProgramacion, solicitar } from './planificador.js';
import { fechaValida, REVISION, UUID } from '../utils/validacionesProgramacion.js';

const ESTADOS = ['SIN_DEMANDA', 'CUBIERTO', 'COMPLETO', 'INCOMPLETO', 'LIMITE'];
const HORA = /^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?$/;
const idValido = (valor) => typeof valor === 'string' && UUID.test(valor);
const revisionValida = (valor) => typeof valor === 'string' && REVISION.test(valor);
const enteroPositivo = (valor) => Number.isSafeInteger(valor) && valor > 0;
const intervaloValido = (valor) => valor && fechaValida(valor.fecha)
  && typeof valor.horaInicio === 'string' && HORA.test(valor.horaInicio)
  && typeof valor.horaFin === 'string' && HORA.test(valor.horaFin);

function respuestaInvalida() {
  throw new ErrorProgramacion('El generador devolvió datos inválidos. Recarga para volver a intentarlo.', { tipo: 'respuesta' });
}

function extraerInsumos(valor) {
  if (!revisionValida(valor?.revision) || !Array.isArray(valor.demanda) || !Array.isArray(valor.disponibilidades)) {
    respuestaInvalida();
  }
  if (valor.demanda.some((fila) => !intervaloValido(fila) || !idValido(fila.id)
    || !idValido(fila.idEtiqueta) || !enteroPositivo(fila.cantidad))
    || valor.disponibilidades.some((fila) => !intervaloValido(fila) || !idValido(fila.id)
      || !idValido(fila.idProfesional))) respuestaInvalida();

  return { revision: valor.revision, demanda: valor.demanda, disponibilidades: valor.disponibilidades };
}

function extraerSimulacion(valor) {
  if (!ESTADOS.includes(valor?.estado) || !Array.isArray(valor.asignaciones) || !Array.isArray(valor.faltantes)
    || !Number.isSafeInteger(valor.duracionMs) || valor.duracionMs < 0) respuestaInvalida();

  const completa = valor.estado === 'COMPLETO';
  if (completa
    ? (!idValido(valor.id) || !revisionValida(valor.revision) || !Number.isFinite(Date.parse(valor.venceEn))
      || !valor.asignaciones.length || valor.faltantes.length > 0 || valor.minutosFaltantes !== 0)
    : (valor.id != null || valor.revision != null || valor.venceEn != null)) respuestaInvalida();

  if (valor.asignaciones.some((turno) => !intervaloValido(turno) || !idValido(turno.idProfesional)
    || !idValido(turno.idConsultorio) || !idValido(turno.idEspecialidad))
    || valor.faltantes.some((fila) => !intervaloValido(fila) || !idValido(fila.idEtiqueta)
      || !enteroPositivo(fila.cantidad) || typeof fila.motivo !== 'string' || !fila.motivo.trim())
    || (valor.estado === 'INCOMPLETO' && (!valor.faltantes.length || !enteroPositivo(valor.minutosFaltantes)))) respuestaInvalida();

  return valor;
}

function ruta(idPlan) {
  if (!idValido(idPlan)) throw new ErrorProgramacion('Selecciona un borrador mensual válido.', { tipo: 'validacion' });
  return `/api/planes-mensuales/${idPlan}/generador`;
}

export async function cargarInsumosGenerador(idPlan, opciones) {
  return extraerInsumos(await solicitar(ruta(idPlan), 'GET', opciones));
}

export async function guardarInsumosGenerador(idPlan, datos, revision, opciones) {
  return extraerInsumos(await solicitar(ruta(idPlan), 'PUT', { ...opciones, datos, revision }));
}

export async function simularHorario(idPlan, revision, opciones) {
  return extraerSimulacion(await solicitar(`${ruta(idPlan)}/simular`, 'POST', { ...opciones, revision, estadoEsperado: 200 }));
}

export async function aplicarHorario(idPlan, propuesta, opciones) {
  if (propuesta?.estado !== 'COMPLETO' || !idValido(propuesta.id) || !revisionValida(propuesta.revision)) {
    throw new ErrorProgramacion('Elige una propuesta con cobertura completa.', { tipo: 'validacion' });
  }
  const resultado = await solicitar(`${ruta(idPlan)}/propuestas/${propuesta.id}/aplicar`, 'POST',
    { ...opciones, revision: propuesta.revision, estadoEsperado: 200 });
  if (!enteroPositivo(resultado?.cantidad)) respuestaInvalida();
  return resultado.cantidad;
}
