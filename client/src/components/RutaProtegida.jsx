import { useEffect, useState } from 'react';
import { Link, Navigate, useLocation } from 'react-router-dom';
import EstructuraAplicacion from './EstructuraAplicacion';
import useRestaurarPaginaPrivada from '../hooks/useRestaurarPaginaPrivada';
import { obtenerSesion } from '../services/sesion';
import { rutaPermitida } from '../utils/autoprogramacion';

function RutaProtegida() {
  useRestaurarPaginaPrivada();
  const ubicacion = useLocation();
  const ruta = ubicacion.pathname;
  const [intento, setIntento] = useState(0);
  const [acceso, setAcceso] = useState({ estado: 'verificando', sesion: null, ruta: null });

  useEffect(() => {
    const controlador = new AbortController();
    setAcceso((anterior) => ({ estado: 'verificando', sesion: anterior.sesion, ruta }));

    obtenerSesion({ senal: controlador.signal })
      .then((sesion) => {
        if (!controlador.signal.aborted) setAcceso({ estado: 'autenticado', sesion, ruta });
      })
      .catch((error) => {
        if (controlador.signal.aborted) return;
        setAcceso({ estado: error?.estado === 401 ? 'sin-sesion' : 'error', sesion: null, ruta });
      });

    return () => controlador.abort();
  }, [ruta, intento]);

  const estado = acceso.ruta === ruta ? acceso.estado : 'verificando';

  if (estado === 'sin-sesion') {
    const destino = `${ubicacion.pathname}${ubicacion.search}${ubicacion.hash}`;
    return <Navigate to="/iniciar-sesion" replace state={{ destino }} />;
  }

  if (estado === 'error') {
    return (
      <main className="estado-acceso" role="alert">
        <h1>No se pudo comprobar tu sesión</h1>
        <p>Comprueba la conexión con el servidor e inténtalo nuevamente.</p>
        <button className="boton boton--primario" type="button" onClick={() => setIntento((valor) => valor + 1)}>
          Reintentar
        </button>
      </main>
    );
  }

  if (!acceso.sesion) {
    return <main className="estado-acceso" role="status">Comprobando tu sesión…</main>;
  }

  if (estado === 'autenticado' && !rutaPermitida(acceso.sesion, ruta)) {
    if (acceso.sesion.esDoctor) return <Navigate to="/horarios" replace />;
    if (!['/mi-perfil', '/configuraciones'].includes(ruta)) return <main className="estado-acceso" role="alert"><h1>Cuenta sin acceso operativo</h1>
      <p>Solicita al administrador que habilite tu rol de doctor y lo vincule con tu registro profesional.</p>
      <Link className="boton boton--secundario" to="/mi-perfil">Abrir mi perfil</Link></main>;
  }
  return <EstructuraAplicacion key={acceso.sesion.idCuenta} sesion={acceso.sesion} verificando={estado !== 'autenticado'} />;
}

export default RutaProtegida;
