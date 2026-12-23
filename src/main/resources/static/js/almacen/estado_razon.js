/*
 * Almacén (listado y editar pedido): si el pedido se pasa a "Garantía" o "Cancelado",
 * aparece un campo para escribir la RAZÓN, y es obligatorio.
 * Va dentro de un elemento .form-estado con data-actual="estado que tiene ahora".
 */
(function () {
    'use strict';
    const CON_RAZON = ['Garantía', 'Cancelado'];

    document.querySelectorAll('.form-estado').forEach(caja => {
        const sel = caja.querySelector('select');
        const campo = caja.querySelector('.campo-razon');
        if (!sel || !campo) return;
        const actual = caja.dataset.actual || '';

        function actualizar() {
            const pide = CON_RAZON.includes(sel.value) && sel.value !== actual;
            campo.hidden = !pide;
            campo.required = pide;
            if (pide) {
                campo.placeholder = sel.value === 'Garantía'
                    ? '¿Por qué queda en garantía? (obligatorio)'
                    : '¿Por qué se cancela? (obligatorio)';
            } else {
                campo.value = '';
            }
        }
        sel.addEventListener('change', () => { actualizar(); if (!campo.hidden) campo.focus(); });
        actualizar();
    });
})();