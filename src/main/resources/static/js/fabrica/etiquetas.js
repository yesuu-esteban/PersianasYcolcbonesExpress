/* Pantalla: templates/fabrica/etiquetas.html
   - Tirilla 80 / 58 mm (impresora de recibos, papel continuo): las etiquetas salen una debajo de
     otra con una línea ✂ para cortar; o cada una cortada aparte si la impresora corta sola.
   - Etiqueta adhesiva (50×30, 60×40, 100×50, 100×150): una etiqueta por hoja del tamaño elegido.
   - Deja imprimir solo identificaciones, solo cortes o todo.
   - Recuerda lo elegido mientras la pestaña esté abierta. */
(function () {
    'use strict';
    const sel = document.getElementById('tamano');
    const estilo = document.getElementById('tamanoPagina');
    const verId = document.getElementById('verId');
    const verCortes = document.getElementById('verCortes');
    const cortarCada = document.getElementById('cortarCada');
    const cajaCortar = document.getElementById('cajaCortar');
    const cuenta = document.getElementById('cuenta');

    // Tirillas: ancho del papel, ancho que se puede imprimir y tamaño de letra
    const TIRILLAS = {
        t80: { papel: '80mm', ancho: '72mm', letra: '3.4mm' },
        t58: { papel: '58mm', ancho: '48mm', letra: '2.8mm' }
    };

    function aplicarTamano() {
        const t = TIRILLAS[sel.value];
        document.body.classList.toggle('modo-tirilla', !!t);
        cajaCortar.style.display = t ? '' : 'none';
        if (t) {
            // Papel continuo: el largo lo pone la impresora (no se fija alto de página)
            estilo.textContent = '@page { margin: 0; } :root { --papel: ' + t.papel + '; --ancho: ' + t.ancho
                + '; --letra: ' + t.letra + '; }';
        } else {
            const [w, h] = sel.value.split('x');
            estilo.textContent = '@page { size: ' + w + 'mm ' + h + 'mm; margin: 0; } '
                + ':root { --ancho: ' + w + 'mm; --alto: ' + h + 'mm; }';
        }
        guardar();
    }
    function aplicarCorte() {
        document.body.classList.toggle('cortar-cada', cortarCada.checked);
        guardar();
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
    function guardar() {
        try {
            sessionStorage.setItem('tamanoEtiqueta', sel.value);
            sessionStorage.setItem('cortarEtiqueta', cortarCada.checked ? '1' : '0');
        } catch (e) { /* nada */ }
    }

    try {
        const g = sessionStorage.getItem('tamanoEtiqueta');
        if (g && sel.querySelector('option[value="' + g + '"]')) sel.value = g;
        cortarCada.checked = sessionStorage.getItem('cortarEtiqueta') === '1';
    } catch (e) { /* nada */ }

    sel.addEventListener('change', aplicarTamano);
    cortarCada.addEventListener('change', aplicarCorte);
    verId.addEventListener('change', aplicarFiltro);
    verCortes.addEventListener('change', aplicarFiltro);
    aplicarTamano();
    aplicarCorte();
    aplicarFiltro();
})();