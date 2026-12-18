/* Portal: muestra la tarjeta "Chat de cotizaciones" solo a los integrantes, con los mensajes sin leer. */
(function () {
    'use strict';
    const tarjeta = document.getElementById('tarjetaChatCotizaciones');
    if (!tarjeta) return;
    let t = null;
    try { t = localStorage.getItem('authToken'); } catch (e) { /* nada */ }
    const url = '/chat-cotizaciones/estado' + (t ? '?token=' + encodeURIComponent(t) : '');
    fetch(url, { credentials: 'same-origin', cache: 'no-store' })
        .then(r => r.ok ? r.json() : null)
        .then(d => {
            if (!d || !d.integrante) return;
            tarjeta.style.display = '';
            const badge = document.getElementById('chatNoLeidos');
            if (badge && d.noLeidos > 0) {
                badge.textContent = d.noLeidos > 99 ? '99+' : String(d.noLeidos);
                badge.style.display = '';
            }
        })
        .catch(() => {});
})();