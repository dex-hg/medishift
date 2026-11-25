import { useCallback, useEffect, useRef, useState } from 'react';

export default function useMenuOperativo() {
  const [abierto, cambiarAbierto] = useState(false);
  const barra = useRef(null);
  const abrirBoton = useRef(null);
  const cerrarBoton = useRef(null);
  const devolverFoco = useRef(false);
  const cerrar = useCallback(() => cambiarAbierto(false), []);

  useEffect(() => {
    if (!abierto) {
      if (devolverFoco.current) {
        const boton = abrirBoton.current;
        const destino = boton?.getClientRects().length ? boton : barra.current?.querySelector('[aria-current="page"]');
        destino?.focus({ preventScroll: true });
      }
      devolverFoco.current = false;
      return undefined;
    }

    devolverFoco.current = true;
    cerrarBoton.current?.focus({ preventScroll: true });
    const desbordamiento = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const anchoMovil = window.matchMedia('(max-width: 820px)');
    const alCambiarAncho = (evento) => { if (!evento.matches) cerrar(); };
    const alPulsar = (evento) => {
      if (evento.key === 'Escape') {
        evento.preventDefault();
        cerrar();
      } else if (evento.key === 'Tab') {
        const controles = Array.from(barra.current?.querySelectorAll('a[href], button:not(:disabled)') || [])
          .filter((control) => control.tabIndex >= 0 && control.getClientRects().length);
        const primero = controles[0];
        const ultimo = controles.at(-1);
        if (evento.shiftKey ? document.activeElement === primero : document.activeElement === ultimo) {
          evento.preventDefault();
          (evento.shiftKey ? ultimo : primero)?.focus();
        }
      }
    };
    anchoMovil.addEventListener('change', alCambiarAncho);
    document.addEventListener('keydown', alPulsar);
    return () => {
      document.body.style.overflow = desbordamiento;
      anchoMovil.removeEventListener('change', alCambiarAncho);
      document.removeEventListener('keydown', alPulsar);
    };
  }, [abierto, cerrar]);

  return { abierto, abrir: () => cambiarAbierto(true), cerrar, barra, abrirBoton, cerrarBoton };
}
