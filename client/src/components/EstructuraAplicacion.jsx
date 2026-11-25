import { Suspense, useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  ChevronLeft,
  LogOut,
  Menu,
  Sparkles,
  Stethoscope,
  X,
} from 'lucide-react';
import { cerrarSesion, obtenerSesion } from '../services/sesion';
import GuiaInicio from './GuiaInicio';
import LimiteCargaVista from './LimiteCargaVista';
import MenuUsuario from './MenuUsuario';
import { navegacionPara } from './navegacionOperativa';
import useConfiguracionCuenta from '../hooks/useConfiguracionCuenta';
import useMenuOperativo from '../hooks/useMenuOperativo';
import useTutorialCuenta from '../hooks/useTutorialCuenta';
import { guardarPreferencias } from '../services/configuracion';

function EstructuraAplicacion({ sesion, verificando }) {
  const navegar = useNavigate();
  const { pathname } = useLocation();
  const menu = useMenuOperativo();
  const cerrarMenu = menu.cerrar;
  const tutorial = useTutorialCuenta(sesion);
  const grupos = navegacionPara(sesion);
  const [barraCompacta, setBarraCompacta] = useState(false);
  const [cerrando, setCerrando] = useState(false);
  const [errorSalida, setErrorSalida] = useState('');
  const ajustes = useConfiguracionCuenta();
  const [guardandoPreferencia, cambiarGuardandoPreferencia] = useState(false);

  useEffect(cerrarMenu, [pathname, cerrarMenu]);

  useEffect(() => {
    if (ajustes.cuenta) setBarraCompacta(ajustes.cuenta.preferencias.barraCompacta);
  }, [ajustes.cuenta]);

  const alternarBarra = async () => {
    if (!ajustes.cuenta || guardandoPreferencia) return;
    cambiarGuardandoPreferencia(true);
    setErrorSalida('');
    try {
      const cuenta = await guardarPreferencias({ ...ajustes.cuenta.preferencias, barraCompacta: !barraCompacta },
        { revision: ajustes.cuenta.revision });
      ajustes.actualizarCuenta(cuenta);
    } catch (fallo) {
      if (fallo.estado === 401) navegar('/iniciar-sesion', { replace: true });
      else setErrorSalida(`${fallo.message} Abre Configuraciones para revisar tus preferencias.`);
    } finally { cambiarGuardandoPreferencia(false); }
  };

  const cerrarAcceso = async () => {
    if (cerrando) return;
    setCerrando(true);
    setErrorSalida('');
    try {
      await cerrarSesion();
      navegar('/iniciar-sesion', { replace: true });
    } catch {
      try {
        await obtenerSesion();
        setErrorSalida('No se pudo cerrar la sesión. Inténtalo nuevamente.');
      } catch (error) {
        if (error?.estado === 401) {
          navegar('/iniciar-sesion', { replace: true });
          return;
        }
        setErrorSalida('No se pudo confirmar el cierre de sesión. Comprueba la conexión e inténtalo nuevamente.');
      }
      setCerrando(false);
    }
  };

  return (
    <div className={`aplicacion ${barraCompacta ? 'aplicacion--compacta' : ''}`}>
      <aside ref={menu.barra} id="navegacion-operativa" className={`barra-lateral ${menu.abierto ? 'barra-lateral--abierta' : ''}`}
        role={menu.abierto ? 'dialog' : undefined} aria-modal={menu.abierto || undefined} aria-label={menu.abierto ? 'Menú operativo' : undefined}>
        <div className="marca">
          <span className="marca__simbolo" aria-hidden="true">
            <Sparkles size={20} strokeWidth={2.4} />
          </span>
          <span className="marca__texto">
            <strong>MediShift</strong>
            <small>Gestión operativa</small>
          </span>
          <button
            ref={menu.cerrarBoton}
            className="boton-icono marca__cerrar"
            type="button"
            aria-label="Cerrar menú"
            onClick={menu.cerrar}
          >
            <X size={20} />
          </button>
        </div>

        <nav className="navegacion" aria-label="Navegación principal">
          {grupos.map((grupo) => (
            <div className="navegacion__grupo" key={grupo.titulo}>
              <p className="navegacion__titulo">{grupo.titulo}</p>
              {grupo.enlaces.map(({ destino, etiqueta, icono: Icono, fin }) => (
                <NavLink
                  key={destino}
                  to={destino}
                  end={fin}
                  aria-label={etiqueta}
                  className={({ isActive }) =>
                    `navegacion__enlace ${isActive ? 'navegacion__enlace--activo' : ''}`
                  }
                  onClick={menu.cerrar}
                >
                  <Icono size={19} />
                  <span>{etiqueta}</span>
                </NavLink>
              ))}
            </div>
          ))}
        </nav>

        <div className="barra-lateral__pie">
          {errorSalida && <p className="barra-lateral__error" role="alert">{errorSalida}</p>}
          <button className="boton-compactar boton-salir" type="button" onClick={cerrarAcceso}
            disabled={cerrando} aria-label="Cerrar sesión">
            <LogOut size={17} aria-hidden="true" />
            <span>{cerrando ? 'Cerrando sesión…' : 'Cerrar sesión'}</span>
          </button>
          <button
            className="boton-compactar"
            type="button"
            onClick={alternarBarra}
            disabled={!ajustes.cuenta || guardandoPreferencia}
            aria-label={barraCompacta ? 'Expandir barra lateral' : 'Compactar barra lateral'}
          >
            <ChevronLeft size={17} />
            <span>Compactar</span>
          </button>
        </div>
      </aside>

      {menu.abierto && <div className="fondo-menu" aria-hidden="true" onClick={menu.cerrar} />}

      <div className="area-principal" inert={menu.abierto}>
        <header className="barra-superior">
          <button
            ref={menu.abrirBoton}
            className="boton-icono barra-superior__menu"
            type="button"
            aria-label="Abrir menú"
            aria-controls="navegacion-operativa"
            aria-expanded={menu.abierto}
            onClick={menu.abrir}
          >
            <Menu size={21} />
          </button>
          <div className="barra-superior__contexto">
            <Stethoscope size={18} />
            <span>{ajustes.configuracion?.nombreInstitucion || sesion.nombreInstitucion}</span>
          </div>
          <MenuUsuario sesion={sesion} cuenta={ajustes.cuenta} cerrando={cerrando} cerrarSesion={cerrarAcceso}
            abrirGuia={tutorial.abrir} error={errorSalida} />
        </header>

        <main className="contenido-principal">
          {tutorial.error && <div className="cuenta-aviso">
            <p role="status">{tutorial.error}</p>
            <button className="boton boton--secundario" type="button" disabled={tutorial.guardando} onClick={tutorial.guardar}>
              {tutorial.guardando ? 'Guardando…' : 'Reintentar'}
            </button>
          </div>}
          {verificando || ajustes.cargando ? <p className="carga-operativa" role="status">
            {verificando ? 'Comprobando acceso…' : 'Cargando tus preferencias…'}
          </p> : ajustes.error
            ? <div className="cuenta-aviso cuenta-aviso--error" role="alert"><p>{ajustes.error}</p>
              <button className="boton boton--secundario" type="button" onClick={ajustes.recargarConfiguracion}>Reintentar</button></div>
            : <LimiteCargaVista key={pathname}>
              <Suspense fallback={<p className="carga-operativa" role="status">Cargando la pestaña…</p>}>
                <Outlet context={{ sesion, ...ajustes }} />
              </Suspense>
            </LimiteCargaVista>}
        </main>
      </div>
      {tutorial.mostrar && !menu.abierto && !verificando && !ajustes.cargando && !ajustes.error
        && <GuiaInicio grupos={grupos} administrador={sesion.esAdministrador} cerrar={tutorial.cerrar} />}
    </div>
  );
}

export default EstructuraAplicacion;
