import { useEffect, useId, useRef } from 'react';
import { X } from 'lucide-react';

export default function VentanaModal({ titulo, descripcion, ocupado, cerrar, pie, children }) {
  const referencia = useRef(null);
  const identificador = useId();
  useEffect(() => {
    const ventana = referencia.current;
    ventana.showModal();
    return () => ventana.close();
  }, []);
  return <dialog ref={referencia} className={pie ? 'ventana-planificador ventana-modal--con-pie' : 'ventana-planificador'}
    aria-labelledby={identificador} aria-describedby={descripcion ? identificador + '-descripcion' : undefined}
    onCancel={(evento) => { evento.preventDefault(); if (!ocupado) cerrar(); }}>
    <header className="ventana-planificador__cabecera">
      <div><h2 id={identificador}>{titulo}</h2>{descripcion && <p id={identificador + '-descripcion'}>{descripcion}</p>}</div>
      <button className="boton-icono" type="button" aria-label="Cerrar" disabled={ocupado} onClick={cerrar}><X size={20} aria-hidden="true" /></button>
    </header>
    {pie ? <><div className="ventana-modal__cuerpo">{children}</div><footer className="ventana-modal__pie">{pie}</footer></> : children}
  </dialog>;
}
