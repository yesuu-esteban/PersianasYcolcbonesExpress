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
 * 2) Cada tabla (menos la de pedidos, que en el celular se vuelve tarjetas) queda dentro de un
 *    cuadro que se desliza de lado, así no se sale de la pantalla.
 */
(function () {
    if (!document.querySelector('head meta[name="viewport"]')) {
        const m = document.createElement('meta');
        m.name = 'viewport';
        m.content = 'width=device-width, initial-scale=1';
        document.head.appendChild(m);
    }
    document.querySelectorAll('.app-content table').forEach(t => {
        if (t.classList.contains('tabla-excel')) return;
        const padre = t.parentElement;
        if (!padre || padre.classList.contains('tabla-scroll') || padre.classList.contains('table-responsive')) return;
        const caja = document.createElement('div');
        caja.className = 'tabla-scroll';
        padre.insertBefore(caja, t);
        caja.appendChild(t);
    });
})();