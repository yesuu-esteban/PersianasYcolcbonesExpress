/* Pantalla: templates/fabrica/pedidos.html */

document.addEventListener('click', (e) => {
    const btn = e.target.closest('.btn-toggle-detalle');
    if (btn) {
        const fila = document.getElementById(btn.dataset.target);
        if (fila) {
            fila.classList.toggle('abierta');
            btn.classList.toggle('abierto');
            btn.textContent = fila.classList.contains('abierta') ? '▾' : '▸';
        }
        return;
    }
});

/* El 🗑️ es un formulario normal: aunque este archivo no cargue, igual pregunta
   con el aviso del navegador y borra. Si este archivo SÍ carga, se cambia ese
   aviso por el cuadro con la casilla "Devolver al inventario". */
document.addEventListener('submit', (e) => {
    const form = e.target.closest ? e.target.closest('.form-eliminar-pedido') : null;
    if (!form) return;
    if (form.dataset.confirmado === '1') return;   // ya confirmado en el cuadro
    e.preventDefault();
    e.stopPropagation();                           // que no salga también el aviso del navegador
    abrirConfirmacionEliminar(form.getAttribute('action'), form.dataset.desc || '');
}, true);

/* ── Eliminar pedido ──────────────────────────────────────────────────────
 * Cuadro de confirmación propio (no depende de Bootstrap): se pega directo
 * al <body>, así no queda escondido detrás del fondo oscuro ni de la barra lateral.
 */
function abrirConfirmacionEliminar(url, desc) {
    if (!url) { alert('No se encontró la dirección para eliminar este pedido. Recarga la página con Ctrl+F5.'); return; }
    try {
        cerrarConfirmacionEliminar();
        const fondo = document.createElement('div');
        fondo.id = 'confirmarEliminarPedido';
        fondo.className = 'confirmar-eliminar-fondo';
        fondo.innerHTML = `
            <div class="confirmar-eliminar-caja" role="dialog" aria-modal="true">
                <h5>⚠️ Confirmar eliminación</h5>
                <p>¿Seguro que deseas eliminar el pedido de <strong class="ce-desc"></strong>?</p>
                <p class="text-danger mb-2">Esta acción no se puede deshacer.</p>
                <label class="ce-check">
                    <input type="checkbox" class="ce-devolver">
                    <span>Devolver al inventario el material que había usado
                        <small>Márcalo solo si el pedido no se alcanzó a fabricar (por ejemplo, si se creó por error).</small>
                    </span>
                </label>
                <div class="ce-botones">
                    <button type="button" class="btn btn-secondary ce-cancelar">Cancelar</button>
                    <button type="button" class="btn btn-danger ce-confirmar">Sí, eliminar</button>
                </div>
            </div>`;
        fondo.querySelector('.ce-desc').textContent = desc;
        // Eliminar una orden completa: el texto ya dice "toda la orden #N de …"
        if (desc.indexOf('toda la orden') === 0) {
            fondo.querySelector('.ce-desc').parentElement.firstChild.textContent = '¿Seguro que deseas eliminar ';
        }
        fondo.addEventListener('click', ev => { if (ev.target === fondo) cerrarConfirmacionEliminar(); });
        fondo.querySelector('.ce-cancelar').addEventListener('click', cerrarConfirmacionEliminar);
        fondo.querySelector('.ce-confirmar').addEventListener('click', () => {
            enviarEliminar(url, fondo.querySelector('.ce-devolver').checked);
            const b = fondo.querySelector('.ce-confirmar');
            b.disabled = true; b.textContent = 'Eliminando…';
        });
        document.body.appendChild(fondo);
        document.addEventListener('keydown', escCerrarEliminar);
        fondo.querySelector('.ce-cancelar').focus();
    } catch (err) {
        console.error('[Eliminar pedido]', err);
        if (confirm('¿Seguro que deseas eliminar el pedido de ' + desc + '?')) enviarEliminar(url, false);
    }
}

function escCerrarEliminar(ev) { if (ev.key === 'Escape') cerrarConfirmacionEliminar(); }

function cerrarConfirmacionEliminar() {
    const f = document.getElementById('confirmarEliminarPedido');
    if (f) f.remove();
    document.removeEventListener('keydown', escCerrarEliminar);
}

/** Arma un formulario POST nuevo pegado al <body> y lo envía. */
function enviarEliminar(url, devolverMaterial) {
    const form = document.createElement('form');
    form.method = 'post';
    form.action = url;
    form.style.display = 'none';
    if (devolverMaterial) {
        const i = document.createElement('input');
        i.type = 'hidden'; i.name = 'devolverMaterial'; i.value = 'true';
        form.appendChild(i);
    }
    document.body.appendChild(form);
    form.submit();
}


/* ── Filtros: el "Sistema" depende del "Producto" ─────────────────────────
 * Persianas → Con cabezal / Sin cabezal. Rieles → Con polea / Con bastón.
 * Venta directa no tiene sistema. Si el sistema escogido no es del producto, vuelve a "Todos". */
(function () {
    const producto = document.getElementById('filtroProducto');
    const sistema = document.getElementById('filtroSistema');
    if (!producto || !sistema) return;
    function ajustar() {
        const p = producto.value;
        sistema.querySelectorAll('optgroup').forEach(g => {
            const sirve = !p || g.dataset.producto === p;
            g.hidden = !sirve;
            g.disabled = !sirve;
        });
        const elegido = sistema.selectedOptions[0];
        if (elegido && elegido.parentElement.tagName === 'OPTGROUP' && elegido.parentElement.disabled) sistema.value = '';
        sistema.disabled = p === 'VENTA_DIRECTA';
        if (sistema.disabled) sistema.value = '';
    }
    producto.addEventListener('change', ajustar);
    // Si se escoge un sistema sin haber escogido producto, el producto se pone solo
    sistema.addEventListener('change', () => {
        const op = sistema.selectedOptions[0];
        const g = op && op.parentElement.tagName === 'OPTGROUP' ? op.parentElement : null;
        if (g && !producto.value) { producto.value = g.dataset.producto; ajustar(); }
    });
    ajustar();
})();


/* ── Pedidos RECOGIDOS ────────────────────────────────────────────────────
 * Cada pedido sale recogido: solo se ve su cabecera (número, cliente, total y botones).
 * Con ▸ (o tocando la cabecera) se ven sus productos. "Abrir todos" / "Recoger todos" arriba.
 * Se recuerda cuáles dejaste abiertos (en esta pestaña), así al Finalizar o Despachar
 * siguen abiertos al volver. Si los filtros dejan ver solo algunos productos, ese pedido sale abierto.
 */
(function () {
    const CLAVE = 'taller.pedidosAbiertos';
    function leer() {
        try { return new Set(JSON.parse(sessionStorage.getItem(CLAVE) || '[]')); } catch (e) { return new Set(); }
    }
    function guardar(abiertos) {
        try { sessionStorage.setItem(CLAVE, JSON.stringify([...abiertos])); } catch (e) { /* sin memoria: no pasa nada */ }
    }
    const abiertos = leer();

    function filasDe(numero) {
        return document.querySelectorAll('tr.fila-de-orden[data-orden="' + numero + '"], tr.detalle-de-orden[data-orden="' + numero + '"]');
    }
    function poner(numero, abrir) {
        filasDe(numero).forEach(f => f.classList.toggle('recogida', !abrir));
        const cab = document.querySelector('tr.fila-orden[data-orden="' + numero + '"]');
        if (cab) cab.classList.toggle('orden-recogida', !abrir);
        const btn = document.querySelector('.btn-recoger[data-orden="' + numero + '"]');
        if (btn) {
            btn.textContent = abrir ? '▾' : '▸';
            btn.setAttribute('aria-expanded', abrir ? 'true' : 'false');
        }
        if (abrir) abiertos.add(numero); else abiertos.delete(numero);
    }

    const cabeceras = document.querySelectorAll('tr.fila-orden[data-orden]');
    if (!cabeceras.length) return;
    cabeceras.forEach(c => {
        const n = c.dataset.orden;
        poner(n, abiertos.has(n) || c.dataset.filtrada === 'true');
    });
    guardar(abiertos);

    document.addEventListener('click', (e) => {
        const todos = e.target.closest('[data-recoger-todos]');
        if (todos) {
            const abrir = todos.dataset.recogerTodos === 'abrir';
            cabeceras.forEach(c => poner(c.dataset.orden, abrir));
            guardar(abiertos);
            return;
        }
        const btn = e.target.closest('.btn-recoger');
        // Tocar la cabecera también abre/cierra, menos si se tocó un botón, enlace o formulario
        const cab = btn ? null : e.target.closest('tr.fila-orden[data-orden] .datos-orden');
        if (!btn && !cab) return;
        if (!btn && e.target.closest('a, button, form, input, select, label')) return;
        const n = btn ? btn.dataset.orden : cab.closest('tr.fila-orden').dataset.orden;
        poner(n, !abiertos.has(n));
        guardar(abiertos);
    });
})();


/* ── SELECCIÓN MÚLTIPLE ───────────────────────────────────────────────────
 * Con la casilla de cada pedido se escogen varios. Abajo sale la barra con:
 *   ✔ Finalizar / 🚚 Despachar  → todos los escogidos de una vez (solo avanza: no devuelve)
 *   📄 Resumen para el cliente  → valores y total de los escogidos, SIN costos, para mandar al comprador
 */
(function () {
    const barra = document.getElementById('barraSeleccion');
    const form = document.getElementById('formSeleccion');
    const todos = document.getElementById('selTodos');
    if (!barra || !form) return;
    const casillas = () => [...document.querySelectorAll('.sel-orden')];
    const escogidos = () => casillas().filter(c => c.checked);

    function actualizar() {
        const n = escogidos().length;
        document.getElementById('cuentaSeleccion').textContent = n;
        barra.hidden = n === 0;
        document.body.classList.toggle('con-seleccion', n > 0);
        casillas().forEach(c => {
            const fila = c.closest('tr.fila-orden');
            if (fila) fila.classList.toggle('orden-escogida', c.checked);
        });
        if (todos) {
            todos.checked = n > 0 && n === casillas().length;
            todos.indeterminate = n > 0 && n < casillas().length;
        }
    }
    document.addEventListener('change', (e) => {
        if (e.target.classList && e.target.classList.contains('sel-orden')) actualizar();
    });
    if (todos) todos.addEventListener('change', () => {
        casillas().forEach(c => { c.checked = todos.checked; });
        actualizar();
    });

    barra.addEventListener('click', (e) => {
        const b = e.target.closest('[data-sel-accion]');
        if (!b) return;
        const accion = b.dataset.selAccion;
        const nums = escogidos().map(c => c.value);
        if (accion === 'limpiar') { casillas().forEach(c => { c.checked = false; }); actualizar(); return; }
        if (!nums.length) return;
        if (accion === 'resumen') {
            window.location.href = '/taller/resumen-cliente?ordenes=' + nums.join(',');
            return;
        }
        // Finalizar / despachar: la venta directa no se fabrica, se salta
        const fabricados = escogidos().filter(c => c.dataset.soloVenta !== 'true').map(c => c.value);
        if (!fabricados.length) { alert('Los escogidos son solo venta directa: no hay nada que finalizar ni despachar.'); return; }
        const verbo = accion === 'despachar' ? 'DESPACHAR' : 'FINALIZAR';
        if (!confirm('¿' + verbo + ' ' + fabricados.length + ' pedido(s): #' + fabricados.join(', #') + '?'
                + (accion === 'despachar' ? '\n(Los que todavía no estén finalizados no se despachan.)' : ''))) return;
        form.querySelectorAll('input[name="ordenes"]').forEach(i => i.remove());
        fabricados.forEach(n => {
            const i = document.createElement('input');
            i.type = 'hidden'; i.name = 'ordenes'; i.value = n;
            form.appendChild(i);
        });
        form.action = accion === 'despachar' ? '/produccion/despachar' : '/produccion/finalizar';
        form.submit();
    });
    actualizar();
})();