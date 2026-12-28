/*
 * Cambio de estado de una cotización (lista y ver):
 *  - "En espera", "Aplazada" y "Cancelada" muestran la cajita para escribir la razón (obligatoria).
 *  - Al guardar se vuelve a la misma página (con los mismos filtros).
 */
(function () {
    'use strict';
    document.querySelectorAll('form.form-estado').forEach(function (form) {
        const select = form.querySelector('select[name="estado"]');
        const caja = form.querySelector('.caja-razon');
        const razon = caja ? caja.querySelector('textarea') : null;
        const volver = form.querySelector('.campo-volver');
        const inicial = select.value;
        if (volver && !volver.value) volver.value = window.location.pathname + window.location.search;

        function actualizar() {
            const op = select.options[select.selectedIndex];
            const pide = op && op.dataset.razon === 'true';
            if (caja) caja.hidden = !pide;
            if (razon) razon.required = pide;
        }
        select.addEventListener('change', function () {
            actualizar();
            if (razon && !caja.hidden) razon.focus();
        });
        form.addEventListener('submit', function (e) {
            const op = select.options[select.selectedIndex];
            if (op && op.value === 'VENDIDA' && inicial !== 'VENDIDA'
                    && !confirm('¿Marcar esta cotización como VENDIDA? Luego se pasa a pedido con los datos del cliente ya puestos.')) {
                e.preventDefault();
            }
        });
        actualizar();
    });
})();