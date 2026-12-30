/*
 * Cambio de estado de una cotización (lista y ver):
 *  - "En espera", "Aplazada" y "Cancelada" muestran la cajita para escribir la razón (obligatoria).
 *  - "Garantía" pide la razón (qué pasó) y muestra en cuál pedido del almacén es (o crear uno de garantía).
 *  - Al guardar se vuelve a la misma página (con los mismos filtros).
 */
(function () {
    'use strict';
    document.querySelectorAll('form.form-estado').forEach(function (form) {
        const select = form.querySelector('select[name="estado"]');
        const caja = form.querySelector('.caja-razon');
        const razon = caja ? caja.querySelector('textarea') : null;
        const volver = form.querySelector('.campo-volver');
        const cajaGar = form.querySelector('.caja-garantia');
        const inicial = select.value;
        if (volver && !volver.value) volver.value = window.location.pathname + window.location.search;

        function actualizar() {
            const op = select.options[select.selectedIndex];
            const pide = op && op.dataset.razon === 'true';
            if (caja) caja.hidden = !pide;
            if (razon) razon.required = pide;
            if (cajaGar) cajaGar.hidden = !(op && op.value === 'GARANTIA');
            if (razon) razon.placeholder = op && op.value === 'GARANTIA'
                ? '¿Qué pasó? Ej: la cortina no sube, se reventó la cadena'
                : (razon.dataset.placeholder || razon.placeholder);
        }
        if (razon) razon.dataset.placeholder = razon.placeholder;
        select.addEventListener('change', function () {
            actualizar();
            if (razon && !caja.hidden) razon.focus();
        });
        form.addEventListener('submit', function (e) {
            const op = select.options[select.selectedIndex];
            if (op && op.value === 'VENDIDA' && inicial !== 'VENDIDA'
                    && !confirm('¿Marcar esta cotización como VENDIDA? Luego se pasa a pedido con los datos del cliente ya puestos.')) {
                e.preventDefault();
                return;
            }
            if (op && op.value === 'GARANTIA' && inicial !== 'GARANTIA'
                    && !confirm('¿Marcar como GARANTÍA? El pedido del cliente queda en «Garantía» en el almacén y se avisa en el chat del almacén.')) {
                e.preventDefault();
            }
        });
        actualizar();
    });
})();