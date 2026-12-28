/*
 * Dibuja los códigos QR de las hojas impresas (orden de pedido y etiquetas).
 * Cada elemento con  data-qr="/produccion/orden/931"  recibe un QR con la dirección completa
 * (https://…/produccion/orden/931). Al escanearlo, el trabajador ve ese pedido y lo marca
 * Finalizado o Despachado. Necesita /js/vendor/qrcode.min.js cargado antes.
 */
(function () {
    'use strict';
    if (typeof window.qrcode !== 'function') return;
    document.querySelectorAll('[data-qr]').forEach(function (el) {
        try {
            const url = window.location.origin + el.getAttribute('data-qr');
            const qr = window.qrcode(0, 'M');
            qr.addData(url);
            qr.make();
            el.innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
            el.setAttribute('title', url);
        } catch (e) {
            el.textContent = '';
        }
    });
})();