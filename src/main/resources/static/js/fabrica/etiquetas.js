/* Pantalla: templates/fabrica/etiquetas.html
   - Cambia el tamaño de la etiqueta (y el tamaño de hoja al imprimir).
   - Deja imprimir solo identificaciones, solo cortes o todo.
   - Recuerda el tamaño elegido mientras la pestaña esté abierta. */
(function () {
    'use strict';
    const sel = document.getElementById('tamano');
    const estilo = document.getElementById('tamanoPagina');
    const verId = document.getElementById('verId');
    const verCortes = document.getElementById('verCortes');
    const cuenta = document.getElementById('cuenta');

    function aplicarTamano() {
        const [w, h] = sel.value.split('x');
        estilo.textContent = '@page { size: ' + w + 'mm ' + h + 'mm; margin: 0; } '
            + ':root { --ancho: ' + w + 'mm; --alto: ' + h + 'mm; }';
        try { sessionStorage.setItem('tamanoEtiqueta', sel.value); } catch (e) { /* nada */ }
    }
    function aplicarFiltro() {
        let n = 0;
        document.querySelectorAll('.etiqueta').forEach(el => {
            const ver = el.classList.contains('etq-id') ? verId.checked : verCortes.checked;
            el.classList.toggle('oculta', !ver);
            if (ver) n++;
        });
        cuenta.textContent = n + (n === 1 ? ' etiqueta' : ' etiquetas');
    }

    try {
        const guardado = sessionStorage.getItem('tamanoEtiqueta');
        if (guardado && sel.querySelector('option[value="' + guardado + '"]')) sel.value = guardado;
    } catch (e) { /* nada */ }

    sel.addEventListener('change', aplicarTamano);
    verId.addEventListener('change', aplicarFiltro);
    verCortes.addEventListener('change', aplicarFiltro);
    aplicarTamano();
    aplicarFiltro();
})();