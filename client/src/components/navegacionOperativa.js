import { Building2, CalendarCheck2, CalendarDays, LayoutDashboard, Tags, UserRoundX, UsersRound } from 'lucide-react';
import { rutaPermitida } from '../utils/autoprogramacion.js';

const gruposNavegacion = [
  {
    titulo: 'Principal',
    tituloGuia: 'Turnos y atención',
    enlaces: [
      { destino: '/panel', etiqueta: 'Inicio', icono: LayoutDashboard, fin: true,
        guia: 'Revisa el resumen de la clínica. Usa «Organizar el mes» para abrir Horarios.' },
      { destino: '/horarios', etiqueta: 'Horarios', icono: CalendarDays,
        guia: 'Elige el mes con las flechas, abre un área y pulsa «Asignar» en el día. Arriba puedes crear un área o exportar.',
        guiaDoctor: 'Elige el mes y un consultorio compatible. Pulsa «Asignar» en un día si la clínica habilitó la autoprogramación.' },
      { destino: '/citas', etiqueta: 'Citas', icono: CalendarCheck2,
        guia: 'Pulsa «Nueva cita», elige un día y un espacio libre, y completa la reserva. Usa «Exportar citas» para el reporte.' },
      { destino: '/pacientes', etiqueta: 'Pacientes', icono: UsersRound,
        guia: 'Busca por DNI o usa «Registrar paciente». Cada ficha permite consultar datos y agendar citas.' },
      { destino: '/faltas', etiqueta: 'Faltas', icono: UserRoundX,
        guia: 'Filtra por mes o especialista. Pulsa «Marcar falta» junto al turno correspondiente.' },
    ],
  },
  {
    titulo: 'Datos operativos',
    tituloGuia: 'Catálogos de la clínica',
    enlaces: [
      { destino: '/profesionales', etiqueta: 'Profesionales', icono: UsersRound,
        guia: 'Usa «Nuevo profesional» para registrar personal. El lápiz edita la ficha y la llave administra el acceso del médico.' },
      { destino: '/etiquetas', etiqueta: 'Etiquetas', icono: Tags,
        guia: 'Usa «Crear etiqueta» al comienzo de la vista. El lápiz permite renombrar o archivar una etiqueta.' },
      { destino: '/consultorios', etiqueta: 'Consultorios', icono: Building2,
        guia: 'Usa «Nuevo consultorio» para registrar un espacio. Cambia entre Lista y Árbol para ver sus áreas.' },
    ],
  },
];

export function navegacionPara(sesion) {
  return gruposNavegacion.map((grupo) => ({
    ...grupo, enlaces: grupo.enlaces.filter(({ destino }) => rutaPermitida(sesion, destino)),
  })).filter((grupo) => grupo.enlaces.length);
}
