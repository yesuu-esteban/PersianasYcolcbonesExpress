/*
 * Almacén en el celular (lo carga fragments/menu_ventas.html):
 *  1) Si a la página le falta la etiqueta "viewport", se le pone (sin ella el celular muestra
 *     la página de computador en miniatura).
 *  2) TABLAS de 4 o más columnas: a cada casilla se le pone el nombre de su columna (data-label).
 *     En el celular (css/ventas/movil_ventas.css) cada fila se vuelve una tarjeta "Columna: valor".
 *     Las tablas chicas, el calendario y las marcadas con data-movil="no" no se tocan.
 *     También sirve con las tablas que aparecen después (filtros, filas nuevas…).
 */
(function () {
    'use strict';
    if (!document.querySelector('head meta[name="viewport"]')) {
        const m = document.createElement('meta');
        m.name = 'viewport';
        m.content = 'width=device-width, initial-scale=1';
        document.head.appendChild(m);
    }
    if (document.body.classList.contains('chat-body')) return;

    function columnas(tabla) {
        const fila = tabla.querySelector('thead tr') || tabla.querySelector('tr');
        if (!fila) return 0;
        let n = 0;
        [...fila.children].forEach(c => { n += c.colSpan || 1; });
        return n;
    }
    function etiquetar(tabla) {
        if (!tabla || tabla.dataset.movil === 'no' || tabla.classList.contains('calendario')
                || tabla.classList.contains('tabla-excel') || tabla.closest('.calendario-envoltura')) return;
        if (columnas(tabla) < 4) return;
        const titulos = [];
        const filaTitulos = tabla.querySelector('thead tr');
        if (filaTitulos) {
            [...filaTitulos.children].forEach(th => {
                for (let k = 0; k < (th.colSpan || 1); k++) titulos.push(th.textContent.replace(/\s+/g, ' ').trim());
            });
        }
        tabla.classList.add('tabla-movil');
        tabla.querySelectorAll(':scope > tbody > tr, :scope > tfoot > tr').forEach(tr => {
            let i = 0;
            [...tr.children].forEach(celda => {
                if (!celda.hasAttribute('data-label')) celda.setAttribute('data-label', titulos[i] || '');
                if ((celda.colSpan || 1) > 1) celda.classList.add('celda-ancha');
                i += celda.colSpan || 1;
            });
        });
    }
    function todo() { document.querySelectorAll('table').forEach(etiquetar); }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', todo); else todo();

    let pendiente = null;
    new MutationObserver(cambios => {
        const tablas = new Set();
        cambios.forEach(c => c.addedNodes.forEach(n => {
            if (n.nodeType !== 1) return;
            if (n.tagName === 'TABLE') tablas.add(n);
            else if (n.closest && n.closest('table')) tablas.add(n.closest('table'));
            if (n.querySelectorAll) n.querySelectorAll('table').forEach(t => tablas.add(t));
        }));
        if (!tablas.size) return;
        clearTimeout(pendiente);
        pendiente = setTimeout(() => tablas.forEach(etiquetar), 30);
    }).observe(document.body, { childList: true, subtree: true });
})();