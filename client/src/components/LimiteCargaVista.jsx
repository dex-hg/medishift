import { Component } from 'react';

export default class LimiteCargaVista extends Component {
  state = { fallo: false };

  static getDerivedStateFromError() {
    return { fallo: true };
  }

  render() {
    if (this.state.fallo) {
      return <div className="cuenta-aviso cuenta-aviso--error" role="alert">
        <p>No se pudo abrir esta pestaña.</p>
        <button className="boton boton--secundario" type="button" onClick={() => window.location.reload()}>Recargar página</button>
      </div>;
    }
    return this.props.children;
  }
}
