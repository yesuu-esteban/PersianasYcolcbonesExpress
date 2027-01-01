/* Portal: muestra las tarjetas de los chats (cotizaciones, almacén e instaladores) solo a sus integrantes,
 * con el número de mensajes sin leer de cada uno. */
(function () {
    'use strict';
    let t = null;
    try { t = localStorage.getItem('authToken'); } catch (e) { /* nada */ }

    function revisar(idTarjeta, idContador, base) {
        const tarjeta = document.getElementById(idTarjeta);
        if (!tarjeta) return;
        const url = base + '/estado' + (t ? '?token=' + encodeURIComponent(t) : '');
        fetch(url, { credentials: 'same-origin', cache: 'no-store' })
            .then(r => r.ok ? r.json() : null)
            .then(d => {
                if (!d || !d.integrante) return;
                tarjeta.style.display = '';
                const badge = document.getElementById(idContador);
                if (badge && d.noLeidos > 0) {
                    badge.textContent = d.noLeidos > 99 ? '99+' : String(d.noLeidos);
                    badge.style.display = '';
                }
            })
            .catch(() => {});
    }

    revisar('tarjetaChatCotizaciones', 'chatNoLeidos', '/chat-cotizaciones');
    revisar('tarjetaChatAlmacen', 'chatAlmacenNoLeidos', '/chat-almacen');
    revisar('tarjetaChatInstaladores', 'chatInstaladoresNoLeidos', '/chat-instaladores');
})();