import { useMemo, useState } from 'react';
import { KeyRound, Pencil, Plus, Search, Trash2, UserRoundSearch } from 'lucide-react';
import { Link } from 'react-router-dom';
import EncabezadoPagina from '../../components/EncabezadoPagina';
import Estado from '../../components/Estado';
import TablaAdaptable from '../../components/TablaAdaptable';
import DialogoAccesoDoctor from './DialogoAccesoDoctor';
import { AvisoCatalogo, ConfirmacionEliminar } from '../../components/AvisoCatalogo';
import { useListadoCatalogo } from '../../hooks/useCatalogos';
import { eliminarProfesional, obtenerProfesionales } from '../../services/catalogos';

function Profesionales() {
  const listado = useListadoCatalogo(obtenerProfesionales, eliminarProfesional);
  const [accesoDoctor, cambiarAccesoDoctor] = useState(null);
  const [busqueda, setBusqueda] = useState('');
  const [estado, setEstado] = useState('Todos');
  const profesionalesFiltrados = useMemo(() => {
    const termino = busqueda.trim().toLocaleLowerCase('es');
    return listado.registros.filter((profesional) => {
      const coincideTexto = [profesional.nombres, profesional.apellidos,
        `${profesional.nombres} ${profesional.apellidos}`, profesional.colegiatura,
        ...profesional.etiquetas.map((etiqueta) => etiqueta.nombre), profesional.categoria, profesional.correo]
        .some((valor) => valor.toLocaleLowerCase('es').includes(termino));
      return coincideTexto && (estado === 'Todos' || profesional.estado === estado);
    });
  }, [listado.registros, busqueda, estado]);

  const columnas = [
    { titulo: 'Profesional', tipo: 'principal', mostrar: (profesional) => <div className="identidad">
      <span className="avatar avatar--turquesa" aria-hidden="true">{(profesional.nombres[0] + profesional.apellidos[0]).toLocaleUpperCase('es')}</span>
      <span><strong>{profesional.nombres} {profesional.apellidos}</strong><small>{profesional.categoria}</small></span>
    </div> },
    { titulo: 'Colegiatura', mostrar: (profesional) => profesional.colegiatura },
    { titulo: 'Etiquetas', mostrar: (profesional) => profesional.etiquetas.length
      ? <ul className="etiquetas-elegidas">{profesional.etiquetas.map((etiqueta) => <li key={etiqueta.id}>{etiqueta.nombre}</li>)}</ul>
      : 'Sin etiquetas' },
    { titulo: 'Contacto', mostrar: (profesional) => <span className="dato-doble">
      <span>{profesional.correo}</span><small>{profesional.telefono || 'Sin teléfono'}</small>
    </span> },
    { titulo: 'Estado', mostrar: (profesional) => <Estado valor={profesional.estado} /> },
    { titulo: 'Acciones', tipo: 'acciones', mostrar: (profesional) => {
      const nombre = `${profesional.nombres} ${profesional.apellidos}`;
      return <div className="acciones-tabla">
        <button className="boton-icono" type="button" disabled={listado.eliminando} onClick={() => cambiarAccesoDoctor(profesional)}
          aria-label={'Acceso del doctor ' + nombre} title="Acceso del doctor">
          <KeyRound size={16} aria-hidden="true" /><span className="accion-fila__texto">Acceso</span>
        </button>
        <Link className="boton-icono" to={`/profesionales/${profesional.id}/editar`} title="Editar"
          aria-label={`Editar ${nombre}`} aria-disabled={listado.eliminando || undefined}
          onClick={(evento) => { if (listado.eliminando) evento.preventDefault(); }}>
          <Pencil size={16} aria-hidden="true" /><span className="accion-fila__texto">Editar</span>
        </Link>
        <button className="boton-icono boton-icono--peligro" type="button" title="Eliminar" disabled={listado.eliminando}
          onClick={() => listado.seleccionar(profesional)} aria-label={`Eliminar ${nombre}`}>
          <Trash2 size={16} aria-hidden="true" /><span className="accion-fila__texto">Eliminar</span>
        </button>
      </div>;
    } },
  ];

  return (
    <>
      <EncabezadoPagina ruta={[{ etiqueta: 'Profesionales' }]} titulo="Profesionales"
        descripcion="Personal de tu institución disponible para la programación de horarios."
        acciones={<Link className="boton boton--primario" to="/profesionales/nuevo">
          <Plus size={18} aria-hidden="true" /> Nuevo profesional
        </Link>} />
      <section className="panel panel--tabla" aria-busy={listado.cargando || listado.eliminando}>
        <div className="barra-tabla">
          <label className="buscador"><Search size={17} aria-hidden="true" />
            <span className="solo-lectores">Buscar profesionales</span>
            <input type="search" value={busqueda} onChange={(evento) => setBusqueda(evento.target.value)}
              placeholder="Nombre, colegiatura o etiqueta" />
          </label>
          <label className="selector-filtro"><span>Estado</span>
            <select value={estado} onChange={(evento) => setEstado(evento.target.value)}>
              <option>Todos</option><option>Activo</option><option>Inactivo</option>
            </select>
          </label>
          {!listado.cargando && <span className="contador-resultados">{profesionalesFiltrados.length} resultados</span>}
        </div>
        <AvisoCatalogo cargando={listado.cargando} error={listado.error} mensaje={listado.mensaje}
          reintentar={listado.reintentar} />
        {listado.seleccionado && <ConfirmacionEliminar
          descripcion={`al profesional ${listado.seleccionado.nombres} ${listado.seleccionado.apellidos}, colegiatura ${listado.seleccionado.colegiatura}`}
          error={listado.errorEliminacion} eliminando={listado.eliminando}
          confirmar={listado.confirmarEliminacion} cancelar={listado.cancelarEliminacion} />}
        {!listado.cargando && !listado.error && (profesionalesFiltrados.length ? (
          <TablaAdaptable etiqueta="Profesionales" filas={profesionalesFiltrados} columnas={columnas} />
        ) : (
          <div className="sin-resultados"><UserRoundSearch size={32} aria-hidden="true" />
            <strong>{listado.registros.length ? 'No encontramos coincidencias' : 'Aún no hay profesionales registrados'}</strong>
            <p>{listado.registros.length ? 'Prueba con otro nombre, colegiatura, etiqueta o estado.'
              : 'Registra el primer profesional de tu institución.'}</p>
          </div>
        ))}
      </section>
      {accesoDoctor && <DialogoAccesoDoctor profesional={accesoDoctor} cerrar={() => cambiarAccesoDoctor(null)} />}
    </>
  );
}

export default Profesionales;
