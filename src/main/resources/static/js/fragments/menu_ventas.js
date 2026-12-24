/* Menú del módulo Ventas (templates/fragments/menu_ventas.html).
   - Se abre con cualquier botón que tenga  data-abrir-menu-ventas  y se cierra con ✕,
     tocando fuera del menú o con la tecla Esc.
   - Los chats solo salen si la persona es integrante (con los mensajes sin leer). */
(function () {
    'use strict';
    const menu = document.getElementById('menuVentas');
    if (!menu || menu.dataset.listo) return;
    menu.dataset.listo = '1';
    const fondo = document.querySelector('.mv-fondo');

    // La barra de arriba va de borde a borde aunque la pantalla tenga margen (padding en <body>)
    const barra = document.querySelector('body > .mv-barra');
    if (barra) {
        const cs = getComputedStyle(document.body);
        const top = parseFloat(cs.paddingTop) || 0, izq = parseFloat(cs.paddingLeft) || 0, der = parseFloat(cs.paddingRight) || 0;
        if (top || izq || der) barra.style.margin = (-top) + 'px ' + (-der) + 'px 18px ' + (-izq) + 'px';
    }
    let ultimoBoton = null;

    function abrir(boton) {
        ultimoBoton = boton || null;
        menu.classList.add('abierto');
        if (fondo) fondo.hidden = false;
        document.querySelectorAll('[data-abrir-menu-ventas]').forEach(b => b.setAttribute('aria-expanded', 'true'));
        const primero = menu.querySelector('.mv-nav a:not([hidden])');
        if (primero) primero.focus();
    }
    function cerrar() {
        if (!menu.classList.contains('abierto')) return;
        menu.classList.remove('abierto');
        if (fondo) fondo.hidden = true;
        document.querySelectorAll('[data-abrir-menu-ventas]').forEach(b => b.setAttribute('aria-expanded', 'false'));
        if (ultimoBoton) ultimoBoton.focus();
    }
    document.querySelectorAll('[data-abrir-menu-ventas]').forEach(b =>
        b.addEventListener('click', e => {
            e.preventDefault();
            if (menu.classList.contains('abierto')) cerrar(); else abrir(b);
        }));
    document.querySelectorAll('[data-cerrar-menu-ventas]').forEach(el => el.addEventListener('click', cerrar));
    document.addEventListener('keydown', e => { if (e.key === 'Escape') cerrar(); });

    // Chats: solo para sus integrantes, con el número de mensajes sin leer
    let token = null;
    try { token = localStorage.getItem('authToken'); } catch (e) { /* nada */ }
    menu.querySelectorAll('[data-chat-estado]').forEach(a => {
        const url = a.dataset.chatEstado + '/estado' + (token ? '?token=' + encodeURIComponent(token) : '');
        fetch(url, { credentials: 'same-origin', cache: 'no-store' })
            .then(r => r.ok ? r.json() : null)
            .then(d => {
                if (!d || !d.integrante) return;
                a.hidden = false;
                const badge = a.querySelector('.mv-badge');
                if (badge && d.noLeidos > 0) {
                    badge.textContent = d.noLeidos > 99 ? '99+' : String(d.noLeidos);
                    badge.hidden = false;
                }
            })
            .catch(() => {});
    });
})();