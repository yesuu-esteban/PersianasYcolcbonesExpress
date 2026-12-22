/* Pantalla: templates/fabrica/editar_orden.html — editar TODO el pedido en un solo lado.
   Usa lo que deja la plantilla: filasPersianas, filasRieles, listaColores, preciosVenta, eraMayorista,
   y para la selección manual y los insumos adicionales: rollosDisponibles, piezasDisponibles,
   retazosDisponibles, catalogoInsumos, opcionesControl, extrasExistentes.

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
                    <select name="pColor" class="form-select form-select-sm campo-color">${opciones(colores.map(c => [c, c]), f.color)}</select>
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
                ${casilla('pPitillo', f.pitillo !== false, '🪡 Pitillo', 'campo-pitillo')}
                ${casilla('pEnrollado', f.enrollado, '🔄 Enrollado al contrario', '')}
                <label class="d-inline-flex align-items-center gap-1 me-3">➖ Perfil
                    <select name="pColorPerfil" class="form-select form-select-sm campo-color-perfil" style="width:auto">
                        ${opciones([['auto', 'Automático'], ['Blanco', 'Blanco'], ['Ivory', 'Ivory'], ['Gris', 'Gris']], f.colorPerfil || 'auto')}
                    </select></label>
                <label class="d-inline-flex align-items-center gap-1 me-3">⛓ Cadenilla
                    <select name="pColorCadenilla" class="form-select form-select-sm campo-color-cadenilla" style="width:auto">
                        ${opciones([['auto', 'Automático'], ['Blanca', 'Blanca'], ['Negra', 'Negra'], ['Gris', 'Gris'], ['Ivory', 'Ivory']], f.colorCadenilla || 'auto')}
                    </select></label>
                <label class="d-inline-flex align-items-center gap-1">🔗 Soporte unión
                    <input type="number" name="pSoportes" min="0" max="20" step="1" class="form-control form-control-sm" style="width:64px" value="${f.soportes || 0}"></label>
                <button type="button" class="toggle-manual ms-auto btn-manual">⚙ Selección manual de material</button>
            </div>
            ${htmlManual(f)}
            <div class="aviso-quitada">Se quitará del pedido y su material vuelve al inventario. <button type="button" class="btn btn-link btn-sm p-0 btn-deshacer">Deshacer</button></div>
        </div>`;
    }

    // ═══ Selección manual de material (igual que en "Registrar pedido") ═══
    // Todos los campos van siempre (con "auto" si no se escoge nada), así las listas quedan del mismo largo.

    const COLORES_PERFIL = ['Blanco', 'Ivory', 'Gris'];
    const COLORES_CADENILLA = ['Blanca', 'Negra', 'Gris', 'Ivory'];
    const nombreInsumoDe = p => p.insumoNombre || (p.insumo && p.insumo.nombre) || '';

    function opcionesRetazo(color, anchoNecesario, altoNecesario) {
        const c = (color || '').toLowerCase();
        const candidatos = (retazosDisponibles || []).filter(r => r.color && r.color.toLowerCase() === c
            && r.ancho >= anchoNecesario - 0.001 && r.alto >= altoNecesario - 0.001);
        let html = '<option value="auto">⚡ Automático (retazo si hay, si no rollo)</option>';
        if (candidatos.length) {
            html += '<optgroup label="✂ Retazos que sirven">';
            candidatos.forEach(r => { html += `<option value="${r.id}">Retazo #${r.id} · ${esc(r.color)} ${r.ancho}m × ${Number(r.alto).toFixed(2)}m</option>`; });
            html += '</optgroup>';
        }
        return html;
    }

    function opcionesRollo(color) {
        const c = (color || '').toLowerCase();
        const todos = (rollosDisponibles || []).filter(r => r.color && r.color.toLowerCase() === c && r.largoRestante > 0.001);
        if (!todos.length) return '<option value="auto">– Sin rollos de ese color –</option>';
        let html = '<option value="auto">⚡ Automático (rollo)</option>';
        todos.forEach(r => { html += `<option value="${r.id}">Rollo #${r.id} · ${esc(r.color)} ${r.ancho}m · ${Number(r.largoRestante).toFixed(2)} m</option>`; });
        return html;
    }

    function opcionesPieza(nombreInsumo) {
        const piezas = (piezasDisponibles || []).filter(p => nombreInsumoDe(p).toLowerCase() === nombreInsumo.toLowerCase() && p.largoRestante > 0.001);
        if (!piezas.length) return `<option value="auto">– Sin piezas de "${esc(nombreInsumo)}" –</option>`;
        let html = '<option value="auto">⚡ Automático (sugerido)</option>';
        piezas.forEach(p => { html += `<option value="${p.id}">Pieza #${p.id} · ${Number(p.largoRestante).toFixed(3)} m restantes</option>`; });
        return html;
    }

    function opcionesPiezaPorColor(prefijo, colores, elegido) {
        if (elegido && elegido !== 'auto') return opcionesPieza(prefijo + elegido);
        let html = '<option value="auto">⚡ Automático (mismo color de la tela)</option>';
        colores.forEach(c => {
            const piezas = (piezasDisponibles || []).filter(p => nombreInsumoDe(p).toLowerCase() === (prefijo + c).toLowerCase() && p.largoRestante > 0.001);
            if (!piezas.length) return;
            html += `<optgroup label="${c}">`;
            piezas.forEach(p => { html += `<option value="${p.id}">Pieza #${p.id} · ${c} · ${Number(p.largoRestante).toFixed(3)} m</option>`; });
            html += '</optgroup>';
        });
        return html;
    }

    function htmlManual(f) {
        const controles = (opcionesControl || []).map(c => [c,
            c === 'Control R24' ? 'Control R24 (paquete completo)' : (c === 'Mecanismo R8 A' ? 'Mecanismo R8 A (solo tubo R8)' : c)]);
        const actual = f.id ? `<div class="small text-muted mb-2">Ahora lleva: <strong>Tubo ${esc(f.tuboActual || '')}</strong> · <strong>${esc(f.controlActual || '')}</strong>.
            Si escoges algo aquí, al guardar se devuelve el material de antes y se corta de lo que escojas.</div>` : '';
        return `
        <div class="seccion-manual" style="display:none;">
            ${actual}
            <div class="row g-2">
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">🧵 Tela (retazo o rollo)</label>
                    <select name="pRetazo" class="form-select form-select-sm sel-retazo"><option value="auto">⚡ Automático</option></select>
                    <select name="pRollo" class="form-select form-select-sm mt-1 sel-rollo"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">📏 Tipo de tubo</label>
                    <select name="pTipoTubo" class="form-select form-select-sm sel-tipo-tubo">
                        ${opciones([['auto', '⚡ Automático (según medida)'], ['R8', 'Tubo R8'], ['R16', 'Tubo R16'], ['R24', 'Tubo R24']], f.tipoTubo || 'auto')}
                    </select>
                </div>
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">🎛 Tipo de control</label>
                    <select name="pTipoControl" class="form-select form-select-sm sel-tipo-control">
                        ${opciones([['auto', '⚡ Automático (según medida)']].concat(controles), f.tipoControl || 'auto')}
                    </select>
                </div>
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">🔩 Pieza de tubo</label>
                    <select name="pPiezaTubo" class="form-select form-select-sm sel-tubo"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-md-6 col-lg-4 caja-cabezal-manual">
                    <label class="form-label small mb-0">🪟 Pieza de cabezal</label>
                    <select name="pPiezaCabezal" class="form-select form-select-sm sel-cabezal"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">➖ Pieza de perfil plano</label>
                    <select name="pPiezaPerfil" class="form-select form-select-sm sel-perfil"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-md-6 col-lg-4">
                    <label class="form-label small mb-0">⛓ Pieza de cadenilla</label>
                    <select name="pPiezaCadenilla" class="form-select form-select-sm sel-cadenilla"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-md-6 col-lg-4 caja-pitillo-manual">
                    <label class="form-label small mb-0">🪡 Pieza de pitillo</label>
                    <select name="pPiezaPitillo" class="form-select form-select-sm sel-pitillo"><option value="auto">⚡ Automático</option></select>
                </div>
            </div>
        </div>`;
    }

    /** Vuelve a llenar las listas de la selección manual (sin perder lo que ya se escogió, si sigue sirviendo). */
    function actualizarManual(fila) {
        if (!fila.classList.contains('fila-persiana')) return;
        const color = fila.querySelector('.campo-color').value;
        const ancho = num(fila.querySelector('.campo-ancho').value), alto = num(fila.querySelector('.campo-alto').value);
        const cabezal = fila.querySelector('.campo-cabezal').checked;
        const pitillo = fila.querySelector('.campo-pitillo').checked;
        const tipoTubo = fila.querySelector('.sel-tipo-tubo').value;
        const nombreTubo = tipoTubo && tipoTubo !== 'auto' ? 'Tubo ' + tipoTubo : ((ancho > 2.50 || alto > 2.50) ? 'Tubo R24' : 'Tubo R16');
        const llenar = (sel, html) => {
            const s = fila.querySelector(sel);
            const antes = s.value;
            s.innerHTML = html;
            if ([...s.options].some(o => o.value === antes)) s.value = antes;
        };
        llenar('.sel-retazo', opcionesRetazo(color, ancho > 0 ? ancho - (cabezal ? 0.035 : 0.03) : 0, alto > 0 ? alto + 0.20 : 0));
        llenar('.sel-rollo', opcionesRollo(color));
        llenar('.sel-tubo', opcionesPieza(nombreTubo));
        llenar('.sel-cabezal', cabezal ? opcionesPieza('Cabezal') : '<option value="auto">⚡ Automático</option>');
        llenar('.sel-perfil', opcionesPiezaPorColor('Perfil Plano ', COLORES_PERFIL, fila.querySelector('.campo-color-perfil').value));
        llenar('.sel-cadenilla', opcionesPiezaPorColor('Cadenilla de Enrollable ', COLORES_CADENILLA, fila.querySelector('.campo-color-cadenilla').value));
        llenar('.sel-pitillo', pitillo ? opcionesPieza('Pitillo') : '<option value="auto">⚡ Automático</option>');
        fila.querySelector('.caja-cabezal-manual').style.display = cabezal ? '' : 'none';
        fila.querySelector('.caja-pitillo-manual').style.display = pitillo ? '' : 'none';
        aplicarReglaR8(fila.querySelector('.sel-tipo-tubo'), fila.querySelector('.sel-tipo-control'));
    }

    /** Con tubo R8 solo va el "Mecanismo R8 A", y el Mecanismo R8 A solo va con tubo R8. */
    function aplicarReglaR8(selTubo, selControl) {
        const esR8 = selTubo.value === 'R8';
        [...selControl.options].forEach(o => {
            const esMecanismo = o.value === 'Mecanismo R8 A';
            o.disabled = esR8 ? !esMecanismo : esMecanismo;
        });
        if (esR8) selControl.value = 'Mecanismo R8 A';
        else if (selControl.value === 'Mecanismo R8 A') selControl.value = 'auto';
    }

    function engancharManual(fila) {
        const panel = fila.querySelector('.seccion-manual');
        if (!panel) return;
        const btn = fila.querySelector('.btn-manual');
        btn.addEventListener('click', () => {
            const abierto = panel.style.display !== 'none';
            panel.style.display = abierto ? 'none' : '';
            btn.textContent = abierto ? '⚙ Selección manual de material' : '✕ Cerrar selección manual';
        });
        let t = null;
        const refrescar = () => { clearTimeout(t); t = setTimeout(() => actualizarManual(fila), 250); };
        ['.campo-ancho', '.campo-alto'].forEach(s => fila.querySelector(s).addEventListener('input', refrescar));
        ['.campo-color', '.campo-cabezal', '.campo-pitillo', '.campo-color-perfil', '.campo-color-cadenilla', '.sel-tipo-tubo']
            .forEach(s => fila.querySelector(s).addEventListener('change', () => actualizarManual(fila)));
        // Retazo y rollo: se escoge uno u otro
        fila.querySelector('.sel-retazo').addEventListener('change', e => { if (e.target.value !== 'auto') fila.querySelector('.sel-rollo').value = 'auto'; });
        fila.querySelector('.sel-rollo').addEventListener('change', e => { if (e.target.value !== 'auto') fila.querySelector('.sel-retazo').value = 'auto'; });
        actualizarManual(fila);
    }

    // ═══ Insumos adicionales del pedido ═══

    let extraIndex = 0;

    function opcionesCatalogo() {
        let html = '<option value="libre">✏ Insumo fuera del catálogo (texto libre)</option>';
        (catalogoInsumos || []).forEach(ins => {
            html += `<option value="${ins.id}">${esc(ins.nombre)}${ins.tieneMedida ? ' (por medida)' : ' (por unidad)'}</option>`;
        });
        return html;
    }

    function agregarExtra(valor, nombreLibre, cantidad, precio) {
        const cont = document.getElementById('contenedorExtras');
        const i = extraIndex++;
        cont.insertAdjacentHTML('beforeend', `
        <div class="fila-extra-edicion">
            <div class="row g-2 align-items-center">
                <div class="col-md-5">
                    <select name="extraInsumoId[${i}]" class="form-select form-select-sm sel-extra">${opcionesCatalogo()}</select>
                </div>
                <div class="col-md-3 caja-libre" style="display:none;">
                    <input type="text" name="extraNombreLibre[${i}]" class="form-control form-control-sm" placeholder="Nombre del insumo">
                </div>
                <div class="col-md-1">
                    <input type="number" step="0.01" min="0" name="extraCantidad[${i}]" class="form-control form-control-sm cant-extra" placeholder="Cant.">
                </div>
                <div class="col-md-2">
                    <div class="input-group input-group-sm" title="Precio por unidad (o por metro)">
                        <span class="input-group-text">$</span>
                        <input type="number" step="1" min="0" name="extraPrecio[${i}]" class="form-control precio-extra" placeholder="Precio">
                    </div>
                </div>
                <div class="col-md-1 text-end small fw-semibold subtotal-extra">$0</div>
                <div class="col-md-2 caja-pieza-extra" style="display:none;">
                    <select name="extraPiezaId[${i}]" class="form-select form-select-sm sel-pieza-extra"><option value="auto">⚡ Automático</option></select>
                </div>
                <div class="col-auto">
                    <button type="button" class="btn btn-sm btn-outline-danger btn-quitar-extra">✕</button>
                </div>
            </div>
            <div class="small info-extra"></div>
        </div>`);
        const fila = cont.lastElementChild;
        const sel = fila.querySelector('.sel-extra');
        if (valor != null) sel.value = String(valor);
        if (nombreLibre) fila.querySelector('[name^=extraNombreLibre]').value = nombreLibre;
        if (cantidad != null) fila.querySelector('.cant-extra').value = cantidad;
        const inputPrecio = fila.querySelector('.precio-extra');
        if (precio != null) { inputPrecio.value = precio; inputPrecio.dataset.tocado = '1'; }   // el que se cobró
        inputPrecio.addEventListener('input', () => { inputPrecio.dataset.tocado = '1'; });
        sel.addEventListener('change', () => { inputPrecio.dataset.tocado = ''; infoExtra(fila); ponerPrecioExtra(fila); recalcular(); });
        fila.querySelector('.btn-quitar-extra').addEventListener('click', () => { fila.remove(); recalcular(); });
        infoExtra(fila);
        ponerPrecioExtra(fila);
        recalcular();
    }

    /** Precio de "Precios de venta" (normal o mayorista) si no se escribió a mano ni venía del pedido. */
    function ponerPrecioExtra(fila) {
        const input = fila.querySelector('.precio-extra');
        if (input.dataset.tocado === '1') return;
        const id = fila.querySelector('.sel-extra').value;
        const v = id && id !== 'libre' ? precioEfectivo(deLista('INSUMO_' + id)) : null;
        input.value = v != null ? String(v) : '';
    }

    /** Suma de los insumos adicionales (y el subtotal de cada fila). */
    function totalExtras() {
        let total = 0;
        document.querySelectorAll('#contenedorExtras .fila-extra-edicion').forEach(f => {
            const sub = Math.round(num(f.querySelector('.cant-extra').value) * num(f.querySelector('.precio-extra').value));
            f.querySelector('.subtotal-extra').textContent = plata(sub);
            total += sub;
        });
        return total;
    }

    function infoExtra(fila) {
        const sel = fila.querySelector('.sel-extra');
        const info = fila.querySelector('.info-extra');
        const libre = sel.value === 'libre';
        fila.querySelector('.caja-libre').style.display = libre ? '' : 'none';
        const cajaPieza = fila.querySelector('.caja-pieza-extra');
        cajaPieza.style.display = 'none';
        if (libre) { info.className = 'small info-extra text-muted'; info.textContent = '✏ Fuera del catálogo: no se descuenta del inventario.'; return; }
        const ins = (catalogoInsumos || []).find(x => String(x.id) === String(sel.value));
        if (!ins) { info.textContent = ''; return; }
        if (ins.tieneMedida) {
            cajaPieza.style.display = '';
            const s = fila.querySelector('.sel-pieza-extra');
            const antes = s.value;
            s.innerHTML = opcionesPieza(ins.nombre);
            if ([...s.options].some(o => o.value === antes)) s.value = antes;
            const total = (piezasDisponibles || []).filter(p => nombreInsumoDe(p).toLowerCase() === ins.nombre.toLowerCase())
                .reduce((t, p) => t + (p.largoRestante || 0), 0);
            info.className = 'small info-extra text-muted';
            info.textContent = '📏 Por metro · hay ' + total.toFixed(2) + ' m (más lo que ya tenía este pedido, que vuelve al guardar).';
        } else {
            info.className = 'small info-extra text-muted';
            info.textContent = '🔢 Por unidad · hay ' + (ins.stockUnidades != null ? ins.stockUnidades : 0) + ' (más lo que ya tenía este pedido).';
        }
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
        engancharManual(fila);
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
        const extras = totalExtras();
        subtotal += extras;
        const ventaNueva = Number(window.totalVentaDirectaActual || 0);   // la que se agrega ahora (venta_directa.js)
        subtotal += ventaNueva;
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
        if (ventaNueva) partes.push('venta nueva ' + plata(ventaNueva));
        if (extras) partes.push('insumos adicionales ' + plata(extras));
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

    // Lo que necesita venta_directa.js (que también se usa aquí para agregar tela sola e insumos)
    window.esc = esc;
    window.opcionesPieza = opcionesPieza;
    window.precioVentaEfectivo = precioEfectivo;
    window.esPrecioMayorista = esMayorista;
    window.renumerarFilas = function (filas) {
        filas.forEach((fila, i) => {
            fila.querySelectorAll('[name]').forEach(el => {
                const m = el.name.match(/^([A-Za-z]+)\[\d+\]$/);
                if (m) el.name = m[1] + '[' + i + ']';
            });
        });
    };
    window.tablaPasos = function (pasos) {
        let html = '<table style="width:100%;border-collapse:collapse;margin-top:4px">';
        (pasos || []).forEach(p => {
            let info = esc(p.texto);
            if (p.manual) info = '⭐ ' + info;
            if (p.descartado) info = '<span style="color:#8a6d00">' + info + '</span>';
            if (p.nota) info += '<br><small style="color:#8a6d00">⚠ ' + esc(p.nota) + '</small>';
            html += `<tr style="border-top:1px solid #d6efdd"><td style="padding:2px 4px;font-weight:600;white-space:nowrap">${esc(p.material)}</td>`
                + `<td style="padding:2px 6px;color:#555;white-space:nowrap">${esc(p.medida)}</td><td style="padding:2px 4px;color:#1a6b3a">${info}</td></tr>`;
        });
        return html + '</table>';
    };

    const contP = document.getElementById('contenedorPersianas');
    const contR = document.getElementById('contenedorRieles');
    (filasPersianas || []).forEach(f => agregar(contP, htmlPersiana(f)));
    (filasRieles || []).forEach(f => agregar(contR, htmlRiel(f)));
    document.getElementById('btnAgregarPersiana').addEventListener('click', () =>
        agregar(contP, htmlPersiana({ color: listaColores[0], mando: 'Mando Derecho', pitillo: true, soportes: 0 })).querySelector('input[name=pDescripcion]').focus());
    document.getElementById('btnAgregarRiel').addEventListener('click', () =>
        agregar(contR, htmlRiel({ apertura: 'Izquierda', baston: 'Bastón 0.80' })).querySelector('input[name=rDescripcion]').focus());

    // Insumos adicionales: los que ya tiene el pedido
    (extrasExistentes || []).forEach(ex => {
        const enCatalogo = ex.insumoId != null && (catalogoInsumos || []).some(ins => String(ins.id) === String(ex.insumoId));
        agregarExtra(enCatalogo ? ex.insumoId : 'libre', enCatalogo ? '' : ex.nombre, ex.cantidad, ex.precio);
    });
    document.getElementById('btnAgregarExtra').addEventListener('click', () => agregarExtra(null, '', null, null));
    // Si cambian a/desde precio mayorista, los insumos que no se escribieron a mano toman el otro precio
    form.querySelectorAll('input[name="mayorista"]').forEach(r => r.addEventListener('change', () => {
        document.querySelectorAll('#contenedorExtras .fila-extra-edicion').forEach(ponerPrecioExtra);
        // La venta nueva también toma el precio de la otra lista (venta_directa.js escucha esto)
        document.dispatchEvent(new CustomEvent('cambio-mayorista', { detail: { mayorista: esMayorista() } }));
        recalcular();
    }));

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
    // Al quitar una línea de la venta nueva (✕) también se recalcula
    ['contenedorTelaVenta', 'contenedorInsumoVenta'].forEach(id => {
        const el = document.getElementById(id);
        if (el) new MutationObserver(() => setTimeout(recalcular, 0)).observe(el, { childList: true });
    });

    form.addEventListener('submit', e => {
        // Insumos extra: se numeran 0, 1, 2… en el orden en que se ven (si se borró uno del medio)
        document.querySelectorAll('#contenedorExtras .fila-extra-edicion').forEach((fila, i) => {
            fila.querySelectorAll('[name]').forEach(el => {
                const m = el.name.match(/^([A-Za-z]+)\[\d+\]$/);
                if (m) el.name = m[1] + '[' + i + ']';
            });
        });
        const quedan = [...document.querySelectorAll('.fila-persiana, .fila-riel, .fila-venta')].filter(f => !f.classList.contains('quitada'));
        if (!quedan.length && !document.querySelector('.linea-venta')) {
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