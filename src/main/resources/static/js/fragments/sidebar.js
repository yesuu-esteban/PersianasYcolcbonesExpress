/* Fragmento: templates/fragments/sidebar.html
   El menú de la izquierda está oculto para que la página use todo el ancho.
   Se abre con el botón ☰ y se cierra con ✕, tocando fuera del menú o con la tecla Esc. */

(function () {
    const menu = document.getElementById('appSidebar');
    const boton = document.getElementById('btnMenu');
    const fondo = document.querySelector('.app-sidebar-fondo');
    if (!menu || !boton) return;

    function abrir() {
        menu.classList.add('abierto');
        if (fondo) fondo.hidden = false;
        boton.setAttribute('aria-expanded', 'true');
        const primero = menu.querySelector('nav a');
        if (primero) primero.focus();
    }

    function cerrar() {
        if (!menu.classList.contains('abierto')) return;
        menu.classList.remove('abierto');
        if (fondo) fondo.hidden = true;
        boton.setAttribute('aria-expanded', 'false');
        boton.focus();
    }

    boton.addEventListener('click', () => {
        if (menu.classList.contains('abierto')) cerrar(); else abrir();
    });
    document.querySelectorAll('[data-cerrar-sidebar]').forEach(el => el.addEventListener('click', cerrar));
    document.addEventListener('keydown', e => { if (e.key === 'Escape') cerrar(); });
})();

/* ── Celular ──────────────────────────────────────────────────────────────
 * 1) Si a la página le falta la etiqueta "viewport", se le pone: sin ella el celular muestra la
 *    página de computador en miniatura (todo diminuto).
 * 2) TABLAS: a cada casilla se le pone el nombre de su columna (data-label). En el celular
 *    (movil.css) cada fila se vuelve una tarjeta "Columna: valor", así no se corta nada ni
 *    hay que deslizar de lado. También sirve con las tablas que se arman después
 *    (ej. el inventario las dibuja con JavaScript).
 *    La tabla de pedidos (tabla-excel) tiene su propio diseño de tarjetas y no se toca.
 */
(function () {
    if (!document.querySelector('head meta[name="viewport"]')) {
        const m = document.createElement('meta');
        m.name = 'viewport';
        m.content = 'width=device-width, initial-scale=1';
        document.head.appendChild(m);
    }

    function etiquetar(tabla) {
        if (!tabla || tabla.classList.contains('tabla-excel') || tabla.dataset.movil === 'no') return;
        const titulos = [];
        const filaTitulos = tabla.querySelector('thead tr');
        if (filaTitulos) {
            [...filaTitulos.children].forEach(th => {
                const n = th.colSpan || 1;
                for (let k = 0; k < n; k++) titulos.push(th.textContent.replace(/\s+/g, ' ').trim());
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

    const contenido = document.querySelector('.app-content');
    if (!contenido) return;
    contenido.querySelectorAll('table').forEach(etiquetar);

    // Tablas o filas que aparecen después (filtros, inventario, agregar filas…)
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
    }).observe(contenido, { childList: true, subtree: true });
})();