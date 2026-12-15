/* ============================================================================
 * Inventario · Selección múltiple para eliminar varios a la vez
 *
 * Agrega una casilla a:
 *   - cada rollo, retazo y pieza de insumo (en su fila)
 *   - cada insumo completo (en su encabezado, junto al #id)
 *   - cada grupo de rollos / retazos (marca todo el grupo)
 * y una barra abajo: "N seleccionados · Eliminar seleccionados · Quitar selección".
 *
 * inventario.js vuelve a dibujar las listas cada vez que se filtra; por eso
 * la selección se guarda aparte y las casillas se vuelven a poner solas.
 * ========================================================================== */
(function () {
    'use strict';

    const seleccion = new Set();          // claves "rollos:12", "piezas:7", "insumos:3"...
    const nombres = new Map();            // clave → texto para el mensaje de confirmación
    const REGEX_FILA = /\/inventario\/(rollo|retazo|insumo\/pieza)\/eliminar\/(\d+)/;
    const TIPO_POR_RUTA = { 'rollo': 'rollos', 'retazo': 'retazos', 'insumo/pieza': 'piezas' };
    const ETIQUETA = { rollos: 'Rollo', retazos: 'Retazo', piezas: 'Pieza', insumos: 'Insumo' };
    const CONTENEDORES = ['gruposRollosContainer', 'gruposRetazosContainer', 'gruposInsumosContainer'];

    let barra, contadorBarra;

    function crearCasilla(clave, titulo) {
        const chk = document.createElement('input');
        chk.type = 'checkbox';
        chk.className = 'form-check-input chk-seleccion';
        chk.dataset.clave = clave;
        chk.title = titulo;
        chk.checked = seleccion.has(clave);
        chk.addEventListener('click', e => e.stopPropagation());   // no abrir/cerrar el acordeón
        chk.addEventListener('change', () => {
            marcar(clave, chk.checked);
            sincronizarGrupos();
            actualizarBarra();
        });
        return chk;
    }

    function marcar(clave, si) {
        if (si) seleccion.add(clave); else seleccion.delete(clave);
        document.querySelectorAll('.chk-seleccion[data-clave="' + clave + '"]').forEach(c => {
            c.checked = si;
            const fila = c.closest('tr');
            if (fila) fila.classList.toggle('fila-seleccionada', si);
        });
        const header = document.querySelector('.chk-seleccion[data-clave="' + clave + '"]');
        if (header && header.closest('.grupo-header')) {
            header.closest('.grupo-header').classList.toggle('header-seleccionado', si);
        }
    }

    /** Pone las casillas en lo que inventario.js acaba de dibujar. */
    function decorar() {
        // Filas: rollos, retazos y piezas
        document.querySelectorAll(CONTENEDORES.map(id => '#' + id + ' form[action]').join(',')).forEach(form => {
            const m = (form.getAttribute('action') || '').match(REGEX_FILA);
            if (!m) return;
            const fila = form.closest('tr');
            if (!fila || fila.querySelector('.chk-seleccion')) return;
            const tipo = TIPO_POR_RUTA[m[1]];
            const clave = tipo + ':' + m[2];
            const cuerpo = fila.closest('.grupo-body');
            const tituloEl = cuerpo && cuerpo.parentElement ? cuerpo.parentElement.querySelector('.grupo-titulo') : null;
            const tituloGrupo = tituloEl ? tituloEl.textContent : '';
            nombres.set(clave, ETIQUETA[tipo] + ' #' + m[2] + (tituloGrupo ? ' (' + limpiarTexto(tituloGrupo) + ')' : ''));
            const celda = fila.querySelector('td');
            if (celda) {
                celda.classList.add('celda-seleccion');
                celda.insertBefore(crearCasilla(clave, 'Marcar para eliminar'), celda.firstChild);
            }
            fila.classList.toggle('fila-seleccionada', seleccion.has(clave));
        });

        // Encabezados de insumo: la casilla marca el insumo COMPLETO
        document.querySelectorAll('#gruposInsumosContainer .grupo-header').forEach(header => {
            if (header.querySelector('.chk-seleccion')) return;
            const pill = header.querySelector('.id-pill');
            const id = pill ? (pill.textContent || '').replace(/\D/g, '') : '';
            if (!id) return;
            const clave = 'insumos:' + id;
            const titulo = header.querySelector('.grupo-titulo');
            const spanNombre = pill.nextElementSibling;
            nombres.set(clave, 'Insumo completo #' + id + ' "' + limpiarTexto(spanNombre ? spanNombre.textContent : '') + '"');
            const chk = crearCasilla(clave, 'Marcar este insumo completo (con todas sus piezas) para eliminar');
            chk.classList.add('chk-insumo');
            (titulo || header).insertBefore(chk, pill);
            header.classList.toggle('header-seleccionado', seleccion.has(clave));
        });

        // Encabezados de grupos de rollos / retazos: marcar todo el grupo
        ['gruposRollosContainer', 'gruposRetazosContainer'].forEach(idCont => {
            document.querySelectorAll('#' + idCont + ' .grupo-header').forEach(header => {
                if (header.querySelector('.chk-grupo')) return;
                const cont = header.parentElement;
                const chk = document.createElement('input');
                chk.type = 'checkbox';
                chk.className = 'form-check-input chk-grupo';
                chk.title = 'Marcar todo este grupo';
                chk.addEventListener('click', e => e.stopPropagation());
                chk.addEventListener('change', () => {
                    cont.querySelectorAll('tbody .chk-seleccion').forEach(c => marcar(c.dataset.clave, chk.checked));
                    actualizarBarra();
                });
                const titulo = header.querySelector('.grupo-titulo') || header;
                titulo.insertBefore(chk, titulo.firstChild);
            });
        });

        ponerBotonesSeleccionarTodo();
        sincronizarGrupos();
        actualizarBarra();
    }

    function sincronizarGrupos() {
        document.querySelectorAll('.chk-grupo').forEach(chk => {
            const cont = chk.closest('.grupo-header') && chk.closest('.grupo-header').parentElement;
            if (!cont) return;
            const casillas = [...cont.querySelectorAll('tbody .chk-seleccion')];
            const marcadas = casillas.filter(c => c.checked).length;
            chk.checked = casillas.length > 0 && marcadas === casillas.length;
            chk.indeterminate = marcadas > 0 && marcadas < casillas.length;
        });
    }

    function limpiarTexto(t) {
        return String(t || '').replace(/▶/g, '').replace(/\s+/g, ' ').trim().slice(0, 90);
    }

    /** "☑ Seleccionar todo lo mostrado" junto al contador de cada pestaña. */
    function ponerBotonesSeleccionarTodo() {
        [['contadorRollo', 'gruposRollosContainer', 'tbody .chk-seleccion'],
         ['contadorRetazo', 'gruposRetazosContainer', 'tbody .chk-seleccion'],
         ['contadorInsumo', 'gruposInsumosContainer', '.chk-insumo']].forEach(([idContador, idCont, selector]) => {
            const contador = document.getElementById(idContador);
            if (!contador || document.getElementById('btnSelTodo_' + idCont)) return;
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.id = 'btnSelTodo_' + idCont;
            btn.className = 'btn btn-sm btn-outline-danger btn-sel-todo';
            btn.textContent = '☑ Seleccionar todo lo mostrado';
            btn.addEventListener('click', () => {
                const casillas = [...document.querySelectorAll('#' + idCont + ' ' + selector)];
                const todas = casillas.length > 0 && casillas.every(c => c.checked);
                casillas.forEach(c => marcar(c.dataset.clave, !todas));
                sincronizarGrupos();
                actualizarBarra();
            });
            contador.insertAdjacentElement('afterend', btn);
        });
    }

    function crearBarra() {
        barra = document.createElement('div');
        barra.className = 'barra-seleccion';
        barra.innerHTML =
            '<span class="barra-seleccion-texto"><strong id="barraSelCantidad">0</strong> seleccionado(s)</span>' +
            '<button type="button" class="btn btn-sm btn-danger" id="btnEliminarSeleccionados">🗑 Eliminar seleccionados</button>' +
            '<button type="button" class="btn btn-sm btn-light" id="btnQuitarSeleccion">Quitar selección</button>';
        document.body.appendChild(barra);
        contadorBarra = barra.querySelector('#barraSelCantidad');
        barra.querySelector('#btnQuitarSeleccion').addEventListener('click', () => {
            [...seleccion].forEach(c => marcar(c, false));
            sincronizarGrupos();
            actualizarBarra();
        });
        barra.querySelector('#btnEliminarSeleccionados').addEventListener('click', eliminar);
    }

    function actualizarBarra() {
        if (!barra) return;
        contadorBarra.textContent = seleccion.size;
        barra.classList.toggle('visible', seleccion.size > 0);
    }

    function eliminar() {
        if (seleccion.size === 0) return;
        const lista = [...seleccion].map(c => '• ' + (nombres.get(c) || c.replace(':', ' #')));
        const insumosCompletos = [...seleccion].filter(c => c.startsWith('insumos:')).length;
        let texto = '¿Eliminar estos ' + seleccion.size + ' elemento(s) del inventario?\n\n' +
            lista.slice(0, 25).join('\n') + (lista.length > 25 ? '\n… y ' + (lista.length - 25) + ' más' : '');
        if (insumosCompletos) {
            texto += '\n\n⚠ Los insumos completos se borran con TODAS sus piezas.';
        }
        texto += '\n\nEsto no se puede deshacer.';
        if (!confirm(texto)) return;

        let form = document.getElementById('formEliminarVarios');
        if (!form) {
            form = document.createElement('form');
            form.method = 'post';
            form.action = '/inventario/eliminar-varios';
            form.style.display = 'none';
            document.body.appendChild(form);
        }
        form.querySelectorAll('input.sel-dinamico').forEach(i => i.remove());
        seleccion.forEach(clave => {
            const [tipo, id] = clave.split(':');
            const input = document.createElement('input');
            input.type = 'hidden';
            input.className = 'sel-dinamico';
            input.name = tipo;
            input.value = id;
            form.appendChild(input);
        });
        const boton = document.getElementById('btnEliminarSeleccionados');
        if (boton) { boton.disabled = true; boton.textContent = 'Eliminando…'; }
        form.submit();
    }

    function iniciar() {
        crearBarra();
        let pendiente = false;
        const observador = new MutationObserver(() => {
            if (pendiente) return;
            pendiente = true;
            requestAnimationFrame(() => { pendiente = false; decorar(); });
        });
        CONTENEDORES.forEach(id => {
            const el = document.getElementById(id);
            if (el) observador.observe(el, { childList: true, subtree: true });
        });
        decorar();
    }

    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', iniciar);
    else iniciar();
})();