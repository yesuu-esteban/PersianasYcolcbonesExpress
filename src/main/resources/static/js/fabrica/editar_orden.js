/* Pantalla: templates/fabrica/editar_orden.html — editar TODO el pedido en un solo lado.
   Usa lo que deja la plantilla: filasPersianas, filasRieles, listaColores, preciosVenta, eraMayorista.

   Cada fila manda SIEMPRE los mismos campos (pId, pAncho… / rId, rAncho…), en el mismo orden, así
   el servidor las lee como listas del mismo largo. Las casillas (cabezal, pitillo, quitar…) van en
   un campo oculto con "true"/"false". Una fila con id vacío es un producto nuevo.

   El precio que se ve es el mismo que pondrá el servidor: si la fila no cambió medidas/cabezal/polea
   y no se cambió el tipo de venta, se queda el precio con que se vendió. */

(function () {
    const form = document.getElementById('formEditarOrden');
    if (!form) return;

    const fmt = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 0 });
    const plata = n => '$' + fmt.format(Math.round(n || 0));
    const num = v => {
        const n = parseFloat(String(v == null ? '' : v).replace(',', '.'));
        return isNaN(n) ? 0 : n;
    };
    const esc = t => String(t == null ? '' : t).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

    function esMayorista() {
        const r = document.getElementById('chkMayorista');
        return !!(r && r.checked);
    }

    /** Igual que PrecioVentaServicio.valorEfectivo: mayorista vacío → normal; con cabezal vacío → sin cabezal. */
    function precioEfectivo(clave) {
        const P = preciosVenta || {};
        if (P[clave] != null && P[clave] !== '') return Number(P[clave]);
        if (clave.startsWith('MAY_')) return precioEfectivo(clave.substring(4));
        if (clave.startsWith('PERSIANA_CAB_')) return precioEfectivo('PERSIANA_' + clave.substring(13));
        return null;
    }
    const deLista = clave => (esMayorista() ? 'MAY_' : '') + clave;

    function anchoRollo(alto) {
        const largo = Math.round((alto + 0.20) * 1000) / 1000;
        return largo <= 1.83 ? 1.83 : (largo <= 2.50 ? 2.50 : 3.00);
    }

    const opciones = (lista, actual) => lista.map(([v, t]) =>
        `<option value="${esc(v)}" ${String(v).toLowerCase() === String(actual || '').toLowerCase() ? 'selected' : ''}>${esc(t)}</option>`).join('');

    /** Casilla visible + campo oculto con "true"/"false" (el oculto es el que se envía). */
    function casilla(nombre, marcada, texto, clase) {
        return `<label class="d-inline-flex align-items-center gap-1 me-3">
            <input type="checkbox" class="form-check-input ${clase}" ${marcada ? 'checked' : ''} data-oculto="${nombre}">
            <input type="hidden" name="${nombre}" value="${marcada ? 'true' : 'false'}">${texto}</label>`;
    }

    // ═══ Persianas ═══

    function htmlPersiana(f) {
        const colores = [...listaColores];
        if (f.color && !colores.some(c => c.toLowerCase() === f.color.toLowerCase())) colores.push(f.color);
        const nueva = !f.id;
        return `
        <div class="fila-edicion fila-persiana${nueva ? ' fila-nueva' : ''}"
             data-ancho0="${f.ancho || ''}" data-alto0="${f.alto || ''}" data-cabezal0="${f.cabezal ? 1 : 0}"
             data-precio-m2="${f.precioM2 != null ? f.precioM2 : ''}">
            <input type="hidden" name="pId" value="${f.id || ''}">
            <input type="hidden" name="pQuitar" value="false" class="campo-quitar">
            <div class="row g-2 align-items-end">
                <div class="col-md-3">
                    <label class="form-label small fw-bold mb-0">Descripción ${nueva ? '<span class="badge bg-info text-dark">nueva</span>' : ''}</label>
                    <input type="text" name="pDescripcion" class="form-control form-control-sm" value="${esc(f.descripcion)}">
                </div>
                <div class="col-md-1">
                    <label class="form-label small fw-bold mb-0">Ancho</label>
                    <input type="number" step="0.001" name="pAncho" class="form-control form-control-sm campo-ancho" value="${f.ancho || ''}" required>
                </div>
                <div class="col-md-1">
                    <label class="form-label small fw-bold mb-0">Alto</label>
                    <input type="number" step="0.001" name="pAlto" class="form-control form-control-sm campo-alto" value="${f.alto || ''}" required>
                </div>
                <div class="col-md-2">
                    <label class="form-label small fw-bold mb-0">Color</label>
                    <select name="pColor" class="form-select form-select-sm">${opciones(colores.map(c => [c, c]), f.color)}</select>
                </div>
                <div class="col-md-2">
                    <label class="form-label small fw-bold mb-0">Mando</label>
                    <select name="pMando" class="form-select form-select-sm">${opciones([['Mando Derecho', 'Mando Derecho'], ['Mando Izquierdo', 'Mando Izquierdo']], f.mando)}</select>
                </div>
                <div class="col-md-3 text-end">
                    <span class="precio-producto">💲 —</span>
                    <button type="button" class="btn btn-outline-danger btn-sm ms-1 btn-quitar">${nueva ? '✕' : 'Quitar'}</button>
                </div>
            </div>
            <div class="flags-row mt-1">
                ${casilla('pCabezal', f.cabezal, '🪟 Cabezal', 'campo-cabezal')}
                ${casilla('pPitillo', f.pitillo !== false, '🪡 Pitillo', '')}
                ${casilla('pEnrollado', f.enrollado, '🔄 Enrollado al contrario', '')}
                <label class="d-inline-flex align-items-center gap-1 me-3">➖ Perfil
                    <select name="pColorPerfil" class="form-select form-select-sm" style="width:auto">
                        ${opciones([['auto', 'Automático'], ['Blanco', 'Blanco'], ['Ivory', 'Ivory'], ['Gris', 'Gris']], f.colorPerfil || 'auto')}
                    </select></label>
                <label class="d-inline-flex align-items-center gap-1 me-3">⛓ Cadenilla
                    <select name="pColorCadenilla" class="form-select form-select-sm" style="width:auto">
                        ${opciones([['auto', 'Automático'], ['Blanca', 'Blanca'], ['Negra', 'Negra'], ['Gris', 'Gris'], ['Ivory', 'Ivory']], f.colorCadenilla || 'auto')}
                    </select></label>
                <label class="d-inline-flex align-items-center gap-1">🔗 Soporte unión
                    <input type="number" name="pSoportes" min="0" max="20" step="1" class="form-control form-control-sm" style="width:64px" value="${f.soportes || 0}"></label>
                ${f.estado && !nueva ? `<span class="badge bg-secondary ms-auto">${esc(f.estado)}</span>` : ''}
            </div>
            <div class="aviso-quitada">Se quitará del pedido y su material vuelve al inventario. <button type="button" class="btn btn-link btn-sm p-0 btn-deshacer">Deshacer</button></div>
        </div>`;
    }

    function precioPersiana(fila) {
        const ancho = num(fila.querySelector('.campo-ancho').value), alto = num(fila.querySelector('.campo-alto').value);
        if (!ancho || !alto) return null;
        const cabezal = fila.querySelector('.campo-cabezal').checked;
        const nueva = fila.classList.contains('fila-nueva');
        const alto0 = num(fila.dataset.alto0);
        const mismoValor = !nueva && esMayorista() === !!eraMayorista
            && (fila.dataset.cabezal0 === '1') === cabezal && anchoRollo(alto) === anchoRollo(alto0)
            && fila.dataset.precioM2 !== '';
        const m2 = mismoValor ? Number(fila.dataset.precioM2)
            : precioEfectivo(deLista('PERSIANA_' + (cabezal ? 'CAB_' : '') + anchoRollo(alto).toFixed(2)));
        return m2 ? Math.round(ancho * alto * m2) : 0;
    }

    // ═══ Rieles ═══

    function htmlRiel(f) {
        const nuevo = !f.id;
        return `
        <div class="fila-edicion fila-riel${nuevo ? ' fila-nueva' : ''}"
             data-polea0="${f.polea ? 1 : 0}" data-precio-metro="${f.precioMetro != null ? f.precioMetro : ''}">
            <input type="hidden" name="rId" value="${f.id || ''}">
            <input type="hidden" name="rQuitar" value="false" class="campo-quitar">
            <div class="row g-2 align-items-end">
                <div class="col-md-3">
                    <label class="form-label small fw-bold mb-0">Descripción ${nuevo ? '<span class="badge bg-info text-dark">nuevo</span>' : ''}</label>
                    <input type="text" name="rDescripcion" class="form-control form-control-sm" value="${esc(f.descripcion)}">
                </div>
                <div class="col-md-1">
                    <label class="form-label small fw-bold mb-0">Ancho</label>
                    <input type="number" step="0.001" name="rAncho" class="form-control form-control-sm campo-ancho" value="${f.ancho || ''}" required>
                </div>
                <div class="col-md-1">
                    <label class="form-label small fw-bold mb-0">Alto</label>
                    <input type="number" step="0.001" name="rAlto" class="form-control form-control-sm" value="${f.alto ? f.alto : ''}" placeholder="opcional">
                </div>
                <div class="col-md-2">
                    <label class="form-label small fw-bold mb-0">Abre hacia</label>
                    <select name="rApertura" class="form-select form-select-sm">
                        ${opciones([['Izquierda', 'Izquierda'], ['Derecha', 'Derecha'], ['Hacia los extremos', 'Hacia los extremos']], f.apertura || 'Izquierda')}
                    </select>
                </div>
                <div class="col-md-2 campo-baston">
                    <label class="form-label small fw-bold mb-0">Bastón</label>
                    <select name="rBaston" class="form-select form-select-sm">
                        ${opciones([['Bastón 0.80', 'Bastón 0.80'], ['Bastón 1.20', 'Bastón 1.20'], ['Bastón 1.50', 'Bastón 1.50']], f.baston || 'Bastón 0.80')}
                    </select>
                </div>
                <div class="col-md-3 text-end">
                    <span class="precio-producto">💲 —</span>
                    <button type="button" class="btn btn-outline-danger btn-sm ms-1 btn-quitar">${nuevo ? '✕' : 'Quitar'}</button>
                </div>
            </div>
            <div class="flags-row mt-1">
                ${casilla('rPolea', f.polea, '🎚 Lleva polea', 'campo-polea')}
                ${f.estado && !nuevo ? `<span class="badge bg-secondary ms-auto">${esc(f.estado)}</span>` : ''}
            </div>
            <div class="aviso-quitada">Se quitará del pedido y su material vuelve al inventario. <button type="button" class="btn btn-link btn-sm p-0 btn-deshacer">Deshacer</button></div>
        </div>`;
    }

    function precioRiel(fila) {
        const ancho = num(fila.querySelector('.campo-ancho').value);
        if (!ancho) return null;
        const polea = fila.querySelector('.campo-polea').checked;
        const nuevo = fila.classList.contains('fila-nueva');
        const mismoValor = !nuevo && esMayorista() === !!eraMayorista
            && (fila.dataset.polea0 === '1') === polea && fila.dataset.precioMetro !== '';
        const metro = mismoValor ? Number(fila.dataset.precioMetro)
            : precioEfectivo(deLista(polea ? 'RIEL_POLEA' : 'RIEL_BASTON'));
        return metro ? Math.round(ancho * metro) : 0;
    }

    // ═══ Filas: eventos ═══

    function enganchar(fila) {
        fila.querySelectorAll('input[type=checkbox][data-oculto]').forEach(chk => {
            chk.addEventListener('change', () => {
                chk.nextElementSibling.value = chk.checked ? 'true' : 'false';
                if (chk.classList.contains('campo-polea')) mostrarBaston(fila);
                recalcular();
            });
        });
        const quitar = fila.querySelector('.btn-quitar');
        quitar.addEventListener('click', () => {
            if (fila.classList.contains('fila-nueva')) { fila.remove(); recalcular(); return; }
            marcarQuitada(fila, true);
        });
        const deshacer = fila.querySelector('.btn-deshacer');
        if (deshacer) deshacer.addEventListener('click', () => marcarQuitada(fila, false));
        mostrarBaston(fila);
    }

    function marcarQuitada(fila, si) {
        fila.querySelector('.campo-quitar').value = si ? 'true' : 'false';
        fila.classList.toggle('quitada', si);
        // Una fila quitada no necesita medidas válidas
        fila.querySelectorAll('[required]').forEach(el => { el.disabled = false; el.required = !si; });
        recalcular();
    }

    function mostrarBaston(fila) {
        const caja = fila.querySelector('.campo-baston');
        const polea = fila.querySelector('.campo-polea');
        if (caja && polea) caja.style.visibility = polea.checked ? 'hidden' : 'visible';
    }

    function agregar(contenedor, html) {
        contenedor.insertAdjacentHTML('beforeend', html);
        const fila = contenedor.lastElementChild;
        enganchar(fila);
        recalcular();
        return fila;
    }

    // ═══ Totales ═══

    function recalcular() {
        let subtotal = 0, persianas = 0, rieles = 0, ventas = 0;
        document.querySelectorAll('.fila-persiana').forEach(f => {
            const p = precioPersiana(f);
            pintar(f, p);
            if (!f.classList.contains('quitada')) { subtotal += p || 0; persianas++; }
        });
        document.querySelectorAll('.fila-riel').forEach(f => {
            const p = precioRiel(f);
            pintar(f, p);
            if (!f.classList.contains('quitada')) { subtotal += p || 0; rieles++; }
        });
        document.querySelectorAll('.fila-venta').forEach(f => {
            if (!f.classList.contains('quitada')) { subtotal += num(f.dataset.total); ventas++; }
        });
        let descuento = 0;
        const chk = document.getElementById('chkDescuento');
        if (chk && chk.checked) {
            const v = num(document.getElementById('descuentoValor').value);
            descuento = document.getElementById('descuentoTipo').value === 'VALOR' ? v : subtotal * Math.min(v, 100) / 100;
            descuento = Math.round(Math.min(Math.max(descuento, 0), subtotal));
        }
        const poner = (id, t) => { const el = document.getElementById(id); if (el) el.textContent = t; };
        poner('subtotalOrden', plata(subtotal));
        poner('descuentoOrden', descuento > 0 ? '− ' + plata(descuento) : '$0');
        poner('totalOrden', plata(subtotal - descuento));
        poner('contadorPersianas', persianas);
        poner('contadorRieles', rieles);
        const partes = [];
        if (persianas) partes.push(persianas + (persianas === 1 ? ' persiana' : ' persianas'));
        if (rieles) partes.push(rieles + (rieles === 1 ? ' riel' : ' rieles'));
        if (ventas) partes.push('venta directa');
        poner('textoResumenOrden', partes.length ? partes.join(' · ') : 'nada (quitaste todo)');
        const etq = document.getElementById('etiquetaMayorista');
        if (etq) etq.style.display = esMayorista() ? '' : 'none';
    }

    function pintar(fila, precio) {
        const el = fila.querySelector('.precio-producto');
        if (!el) return;
        el.classList.toggle('sin-precio', precio === 0);
        el.textContent = precio == null ? '💲 —' : (precio === 0 ? '💲 Sin precio' : '💲 ' + plata(precio));
    }

    // ═══ Arranque ═══

    const contP = document.getElementById('contenedorPersianas');
    const contR = document.getElementById('contenedorRieles');
    (filasPersianas || []).forEach(f => agregar(contP, htmlPersiana(f)));
    (filasRieles || []).forEach(f => agregar(contR, htmlRiel(f)));
    document.getElementById('btnAgregarPersiana').addEventListener('click', () =>
        agregar(contP, htmlPersiana({ color: listaColores[0], mando: 'Mando Derecho', pitillo: true, soportes: 0 })).querySelector('input[name=pDescripcion]').focus());
    document.getElementById('btnAgregarRiel').addEventListener('click', () =>
        agregar(contR, htmlRiel({ apertura: 'Izquierda', baston: 'Bastón 0.80' })).querySelector('input[name=rDescripcion]').focus());

    // Venta directa: quitar / deshacer
    document.querySelectorAll('.fila-venta').forEach(f => {
        const btn = f.querySelector('.btn-quitar');
        btn.addEventListener('click', () => {
            const quitar = !f.classList.contains('quitada');
            f.classList.toggle('quitada', quitar);
            f.querySelector('.campo-quitar').value = quitar ? 'true' : 'false';
            btn.textContent = quitar ? 'Deshacer' : 'Quitar del pedido';
            recalcular();
        });
    });

    const chkDescuento = document.getElementById('chkDescuento');
    chkDescuento.addEventListener('change', () => {
        ['descuentoValor', 'descuentoTipo'].forEach(id => { document.getElementById(id).disabled = !chkDescuento.checked; });
        if (chkDescuento.checked) document.getElementById('descuentoValor').focus();
        recalcular();
    });
    form.addEventListener('input', recalcular);
    form.addEventListener('change', recalcular);

    form.addEventListener('submit', e => {
        const quedan = [...document.querySelectorAll('.fila-persiana, .fila-riel, .fila-venta')].filter(f => !f.classList.contains('quitada'));
        if (!quedan.length) {
            e.preventDefault();
            alert('Quitaste todos los productos. Si quieres borrar el pedido completo usa 🗑️ en la lista de pedidos.');
            return;
        }
        if (chkDescuento.checked) {
            const v = num(document.getElementById('descuentoValor').value);
            if (v <= 0) { e.preventDefault(); alert('Marcaste "Hacer descuento": escribe cuánto (o quita la marca).'); return; }
            if (document.getElementById('descuentoTipo').value === 'PORCENTAJE' && v > 100) {
                e.preventDefault(); alert('El descuento no puede pasar del 100 %.'); return;
            }
        }
        const quitadas = document.querySelectorAll('.fila-edicion.quitada').length;
        if (quitadas && !confirm('Vas a quitar ' + quitadas + ' producto(s) del pedido. Su material vuelve al inventario. ¿Seguir?')) {
            e.preventDefault();
        }
    });

    recalcular();
})();