export default function TablaAdaptable({ etiqueta, columnas, filas, claseTabla = '', claseFila }) {
  return <div className="tabla-responsive tabla-responsive--adaptable">
    <table className={`tabla-adaptable ${claseTabla}`} role="table" aria-label={etiqueta}>
      <thead role="rowgroup"><tr role="row">
        {columnas.map(({ titulo }) => <th key={titulo} scope="col" role="columnheader">{titulo}</th>)}
      </tr></thead>
      <tbody role="rowgroup">
        {filas.map((fila) => <tr key={fila.id} role="row" className={claseFila?.(fila)}>
          {columnas.map(({ titulo, tipo, mostrar }) => <td key={titulo} role="cell"
            className={tipo ? `tabla-adaptable__celda--${tipo}` : undefined}>
            {!tipo && <span className="tabla-adaptable__etiqueta" aria-hidden="true">{titulo}</span>}
            {mostrar(fila)}
          </td>)}
        </tr>)}
      </tbody>
    </table>
  </div>;
}
