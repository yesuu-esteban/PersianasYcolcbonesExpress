/* Pantalla: templates/fabrica/editar_pedido.html */

const campoAncho     = document.getElementById('campoAncho');
const campoAltura    = document.getElementById('campoAltura');
const campoColor     = document.getElementById('campoColor');
const ckCabezal      = document.getElementById('ckCabezal');
const ckPitillo      = document.getElementById('ckPitillo');
const ckConector     = document.getElementById('ckConector');
const selectTipoTubo = document.getElementById('selectTipoTubo');
const selectTipoControl = document.getElementById('selectTipoControl');
const selectColorPerfil = document.getElementById('selectColorPerfil');
const selectColorCadenilla = document.getElementById('selectColorCadenilla');
const campoSoportesUnion = document.getElementById('campoSoportesUnion');
const caja           = document.getElementById('cajaPrevisualizacion');

const selectRetazo  = document.getElementById('selectRetazo');
const selectRollo   = document.getElementById('selectRollo');
const selectTubo    = document.getElementById('selectTubo');
const selectCabezal = document.getElementById('selectCabezal');
const selectPesa    = document.getElementById('selectPesa');
const selectCuerda  = document.getElementById('selectCuerda');
const selectPitillo = document.getElementById('selectPitillo');
const filaCabezal   = document.getElementById('filaCabezalManual');
const filaPitillo   = document.getElementById('filaPitilloManual');

function toggleManual(btn) {
    const panel = document.getElementById('panelManual');
    const vis = panel.style.display !== 'none';
    panel.style.display = vis ? 'none' : '';
    btn.textContent = vis
        ? '⚙ Cambiar material manualmente (retazos, piezas específicas)'
        : '✕ Cerrar selección manual';
}

function opcionesRetazo(color, anchoNecesario, altoNecesario) {
    const candidatos = retazosDisponibles.filter(r =>
        r.color && r.color.toLowerCase() === color.toLowerCase() &&
        r.ancho >= (anchoNecesario - 0.001) &&
        r.alto  >= (altoNecesario  - 0.001)
    );
    let html = '<option value="auto">⚡ Automático (retazo si hay, si no rollo)</option>';
    if (candidatos.length) {
        html += '<optgroup label="✂ Retazos disponibles">';
        candidatos.forEach(r => {
            html += `<option value="${r.id}">Retazo #${r.id} · ${r.color} ${r.ancho}m × ${r.alto.toFixed(2)}m</option>`;
        });
        html += '</optgroup>';
    }
    return html;
}

function opcionesRollo(color) {
    const todos    = rollosDisponibles.filter(r => r.color && r.color.toLowerCase() === color.toLowerCase() && r.largoRestante > 0.001);
    const normales = todos.filter(r => r.largoRestante >= 3);
    const retazos  = todos.filter(r => r.largoRestante <  3);
    if (!todos.length) return '<option value="auto">– Sin rollos de ese color –</option>';
    let html = '<option value="auto">⚡ Automático (rollo)</option>';
    if (normales.length) {
        html += '<optgroup label="Rollos disponibles">';
        normales.forEach(r => { html += `<option value="${r.id}">Rollo #${r.id} · ${r.color} ${r.ancho}m · ${r.largoRestante.toFixed(2)} m</option>`; });
        html += '</optgroup>';
    }
    if (retazos.length) {
        html += '<optgroup label="⚠ Retazos de rollo (< 3m)">';
        retazos.forEach(r => { html += `<option value="${r.id}">Retazo #${r.id} · ${r.color} ${r.ancho}m · ${r.largoRestante.toFixed(2)} m</option>`; });
        html += '</optgroup>';
    }
    return html;
}

function opcionesPieza(nombreInsumo) {
    const filtradas = piezasDisponibles.filter(p => {
        const nombre = p.insumoNombre || (p.insumo && p.insumo.nombre) || '';
        return nombre.toLowerCase() === nombreInsumo.toLowerCase() && p.largoRestante > 0.001;
    });
    if (!filtradas.length) return `<option value="auto">– Sin piezas de "${nombreInsumo}" –</option>`;
    let html = '<option value="auto">⚡ Automático (sugerido)</option>';
    filtradas.forEach(p => { html += `<option value="${p.id}">Pieza #${p.id} · ${p.largoRestante.toFixed(3)} m restantes</option>`; });
    return html;
}

const COLORES_PERFIL = ['Blanco', 'Ivory', 'Gris'];
const COLORES_CADENILLA = ['Blanca', 'Negra', 'Gris', 'Ivory'];

/** Piezas del color escogido; en automático, las de todos los colores agrupadas. */
function opcionesPiezaPorColor(prefijo, colores, elegido) {
    if (elegido && elegido !== 'auto') return opcionesPieza(prefijo + elegido);
    let html = '<option value="auto">⚡ Automático (mismo color de la tela)</option>';
    colores.forEach(c => {
        const nombre = (prefijo + c).toLowerCase();
        const piezas = piezasDisponibles.filter(p => {
            const n = p.insumoNombre || (p.insumo && p.insumo.nombre) || '';
            return n.toLowerCase() === nombre && p.largoRestante > 0.001;
        });
        if (!piezas.length) return;
        html += `<optgroup label="${c}">`;
        piezas.forEach(p => { html += `<option value="${p.id}">Pieza #${p.id} · ${c} · ${p.largoRestante.toFixed(3)} m</option>`; });
        html += '</optgroup>';
    });
    return html;
}

function refrescarSelectsColor() {
    [[selectPesa, selectColorPerfil, 'Perfil Plano ', COLORES_PERFIL],
     [selectCuerda, selectColorCadenilla, 'Cadenilla de Enrollable ', COLORES_CADENILLA]].forEach(([s, c, prefijo, colores]) => {
        if (!s) return;
        const antes = s.value;
        s.innerHTML = opcionesPiezaPorColor(prefijo, colores, c ? c.value : 'auto');
        if ([...s.options].some(o => o.value === antes)) s.value = antes;
    });
}

function actualizarSelectsManual() {
    const color   = campoColor.value;
    const ancho   = parseFloat(campoAncho.value) || 0;
    const alto    = parseFloat(campoAltura.value) || 0;
    const cabezal = ckCabezal.checked;

    const tipoTuboOverride = selectTipoTubo.value;
    let nombreTubo;
    if (tipoTuboOverride && tipoTuboOverride !== 'auto') {
        nombreTubo = 'Tubo ' + tipoTuboOverride;
    } else {
        const esTuboGrande = ancho > 2.50 || alto > 2.50;
        nombreTubo = esTuboGrande ? 'Tubo R24' : 'Tubo R16';
    }

    const descTela   = cabezal ? 0.035 : 0.03;
    const anchoCorte = ancho > 0 ? ancho - descTela : 0;
    const altoCorte  = alto  > 0 ? alto  + 0.20    : 0;

    const retazoVal = selectRetazo.value;
    const rolloVal  = selectRollo.value;

    selectRetazo.innerHTML  = opcionesRetazo(color, anchoCorte, altoCorte);
    selectRollo.innerHTML   = opcionesRollo(color);

    if (retazoVal !== 'auto') selectRetazo.value = retazoVal;
    if (rolloVal  !== 'auto') selectRollo.value  = rolloVal;

    selectTubo.innerHTML    = opcionesPieza(nombreTubo);
    refrescarSelectsColor();
    selectPitillo.innerHTML = opcionesPieza('Pitillo');

    filaCabezal.style.display = cabezal ? '' : 'none';
    selectCabezal.innerHTML   = cabezal ? opcionesPieza('Cabezal') : '<option value="auto">⚡ Automático</option>';

    filaPitillo.style.display = ckPitillo.checked ? '' : 'none';
}

let timer = null;
function disparar() {
    clearTimeout(timer);
    timer = setTimeout(() => {
        consultarPrevisualizacion();
        actualizarSelectsManual();
    }, 420);
}

async function consultarPrevisualizacion() {
    const ancho    = campoAncho.value;
    const alto     = campoAltura.value;
    const color    = campoColor.value;
    const cabezal  = ckCabezal.checked;
    const pitillo  = ckPitillo.checked;
    const conector = ckConector.checked;
    const tipoTuboManual = selectTipoTubo.value;
    const tipoControlManual = selectTipoControl ? selectTipoControl.value : 'auto';

    const retazoManualId = selectRetazo.value !== 'auto' ? selectRetazo.value : null;
    const rolloManualId  = selectRollo.value  !== 'auto' ? selectRollo.value  : null;

    if (!ancho || !alto) {
        caja.className = 'previsualizacion';
        caja.innerHTML = '<span class="cargando">Completa ancho y alto para ver disponibilidad.</span>';
        return;
    }
    caja.className = 'previsualizacion';
    caja.innerHTML = '<span class="cargando">🔍 Consultando inventario...</span>';

    try {
        const params = new URLSearchParams({
            ancho, altura: alto, color,
            usaCabezal: cabezal,
            usaPitilloPesa: pitillo,
            usaConectorTope: conector,
            tipoTuboManual,
            tipoControlManual,
            colorPerfil: selectColorPerfil ? selectColorPerfil.value : 'auto',
            colorCadenilla: selectColorCadenilla ? selectColorCadenilla.value : 'auto',
            soportesUnion: campoSoportesUnion ? (Math.max(0, parseInt(campoSoportesUnion.value, 10) || 0)) : 0
        });
        // Cuenta como disponible el material que ya tiene este pedido (al guardar se devuelve primero)
        if (typeof pedidoIdEditando !== 'undefined' && pedidoIdEditando) params.set('pedidoId', pedidoIdEditando);

        const token = localStorage.getItem('authToken');
        if (token) params.set('token', token);

        const resp = await fetch('/taller/previsualizar-material?' + params.toString());
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        const d = await resp.json();

        // Lo que se va a descontar, paso por paso (el mismo cálculo que al guardar)
        let html = d.disponible
            ? '<strong>✓ Material disponible para esta configuración</strong>'
            : '<strong>⚠ Falta material</strong>';
        html += '<table style="width:100%;border-collapse:collapse;margin-top:7px">';
        (d.pasos || []).forEach(p => {
            let info = esc(p.texto);
            if (p.descartado) info = '<span style="color:#8a6d00">' + info + '</span>';
            if (p.nota) info += '<br><small style="color:#8a6d00">⚠ ' + esc(p.nota) + '</small>';
            html += fila2(esc(p.material), esc(p.medida), info);
        });
        html += '</table>';
        if (d.faltantes && d.faltantes.length) {
            html += '<div style="color:#842029;margin-top:6px">' + d.faltantes.map(esc).join('<br>') + '</div>';
        }
        if (retazoManualId || rolloManualId) {
            html += '<div class="mt-1" style="font-size:0.8rem;color:#555">⭐ Escogiste la tela a mano: al guardar se usa esa.</div>';
        }
        caja.className = 'previsualizacion ' + (d.disponible ? 'ok' : 'falta');
        caja.innerHTML = html;
    } catch (e) {
        console.error('Error consultando previsualización:', e);
        caja.className = 'previsualizacion falta';
        caja.innerHTML = '<span>No se pudo consultar el inventario.</span>';
    }
}

function esc(t) {
    return String(t == null ? '' : t).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function fila2(material, medida, info) {
    return `<tr style="border-top:1px solid #d6efdd">
        <td style="padding:2px 4px;font-weight:600;white-space:nowrap">${material}</td>
        <td style="padding:2px 6px;color:#555;white-space:nowrap">${medida}</td>
        <td style="padding:2px 4px;color:#1a6b3a">${info}</td>
    </tr>`;
}

selectRetazo.addEventListener('change', function () {
    if (this.value !== 'auto') selectRollo.value = 'auto';
    consultarPrevisualizacion();
});
selectRollo.addEventListener('change', function () {
    if (this.value !== 'auto') selectRetazo.value = 'auto';
    consultarPrevisualizacion();
});

campoAncho.addEventListener('input', disparar);
campoAltura.addEventListener('input', disparar);
campoColor.addEventListener('change', disparar);
ckCabezal.addEventListener('change', disparar);
ckPitillo.addEventListener('change', () => { actualizarSelectsManual(); disparar(); });
ckConector.addEventListener('change', disparar);
/**
 * Regla del tubo R8: con tubo R8 SOLO se puede usar el "Mecanismo R8 A"
 * (trae el control R8 A y su terminal). Y el Mecanismo R8 A solo va con tubo R8.
 * No se deshabilita el select (si no, no se enviaría): solo sus opciones.
 */
function aplicarReglaR8(selTubo, selControl) {
    if (!selTubo || !selControl) return;
    const esR8 = selTubo.value === 'R8';
    [...selControl.options].forEach(o => {
        const esMecanismo = o.value === 'Mecanismo R8 A';
        o.disabled = esR8 ? !esMecanismo : esMecanismo;
    });
    if (esR8) {
        selControl.value = 'Mecanismo R8 A';
    } else if (selControl.value === 'Mecanismo R8 A') {
        selControl.value = 'auto';
    }
    selControl.title = esR8 ? 'Con tubo R8 solo se usa el Mecanismo R8 A' : '';
}

selectTipoTubo.addEventListener('change', () => { aplicarReglaR8(selectTipoTubo, selectTipoControl); disparar(); });
aplicarReglaR8(selectTipoTubo, selectTipoControl);
if (selectTipoControl) selectTipoControl.addEventListener('change', disparar);
if (campoSoportesUnion) campoSoportesUnion.addEventListener('input', disparar);
[selectColorPerfil, selectColorCadenilla].forEach(s => {
    if (s) s.addEventListener('change', () => { refrescarSelectsColor(); disparar(); });
});

let extraIndex = 0;

function opcionesCatalogo() {
    let html = '<option value="libre">✏ Insumo fuera del catálogo (texto libre)</option>';
    catalogoInsumos.forEach(ins => {
        html += `<option value="${ins.id}">${ins.nombre}${ins.tieneMedida ? ' (por medida)' : ' (por unidad)'}</option>`;
    });
    return html;
}

function filaExtraHtml(idx) {
    return `
    <div class="row g-2 align-items-center mb-1 fila-extra" data-indice="${idx}">
        <div class="col-md-5">
            <select name="extraInsumoId[${idx}]" class="form-select form-select-sm select-extra-insumo" onchange="actualizarInfoExtra(this)">
                ${opcionesCatalogo()}
            </select>
        </div>
        <div class="col-md-4 campo-libre-extra" style="display:none;">
            <input type="text" name="extraNombreLibre[${idx}]" class="form-control form-control-sm" placeholder="Nombre del insumo">
        </div>
        <div class="col-md-2">
            <input type="number" step="0.01" min="0" name="extraCantidad[${idx}]" class="form-control form-control-sm campo-cantidad-insumo-venta" placeholder="Cantidad">
        </div>
        <div class="col-md-1">
            <button type="button" class="btn btn-sm btn-outline-danger" onclick="this.closest('.fila-extra').remove()">✕</button>
        </div>
    </div>
    <div class="row mb-2 fila-extra-info" data-indice="${idx}">
        <div class="col-md-7">
            <div class="info-stock-insumo"></div>
        </div>
        <div class="col-md-5 campo-pieza-insumo" style="display:none;">
            <label class="form-label mb-1" style="font-size:0.76rem">🔩 ¿De qué pieza específica se corta?</label>
            <select name="extraPiezaId[${idx}]" class="form-select form-select-sm select-pieza-insumo">
                <option value="auto">⚡ Automático (sugerido)</option>
            </select>
        </div>
    </div>`;
}

function toggleLibre(select) {
    const fila = select.closest('.fila-extra');
    const campoLibre = fila.querySelector('.campo-libre-extra');
    campoLibre.style.display = select.value === 'libre' ? '' : 'none';
}

function actualizarInfoExtra(select) {
    const filaCampos = select.closest('.fila-extra');
    const filaInfo = filaCampos.nextElementSibling;
    const campoLibre = filaCampos.querySelector('.campo-libre-extra');
    const campoCantidad = filaCampos.querySelector('input[name^="extraCantidad"]');
    const infoDiv = filaInfo ? filaInfo.querySelector('.info-stock-insumo') : null;
    const campoPieza = filaInfo ? filaInfo.querySelector('.campo-pieza-insumo') : null;
    const selectPieza = filaInfo ? filaInfo.querySelector('.select-pieza-insumo') : null;

    if (select.value === 'libre') {
        campoLibre.style.display = '';
        campoCantidad.placeholder = 'Cantidad';
        campoCantidad.step = '1';
        if (campoPieza) campoPieza.style.display = 'none';
        if (infoDiv) {
            infoDiv.className = 'info-stock-insumo';
            infoDiv.textContent = '✏ Insumo fuera de catálogo: no se descuenta del inventario, solo queda registrado en el reporte.';
        }
        return;
    }
    campoLibre.style.display = 'none';

    const insumo = catalogoInsumos.find(ins => String(ins.id) === String(select.value));
    if (!insumo || !infoDiv) return;

    if (insumo.tieneMedida) {
        const piezas = piezasDisponibles.filter(p => {
            const nombre = p.insumoNombre || (p.insumo && p.insumo.nombre) || '';
            return nombre.toLowerCase() === insumo.nombre.toLowerCase() && p.largoRestante > 0.001;
        });
        const totalMetros = piezas.reduce((sum, p) => sum + p.largoRestante, 0);

        campoCantidad.placeholder = 'Metros';
        campoCantidad.step = '0.01';

        if (campoPieza && selectPieza) {
            campoPieza.style.display = '';
            selectPieza.innerHTML = opcionesPieza(insumo.nombre);
        }

        if (piezas.length === 0) {
            infoDiv.className = 'info-stock-insumo sin-stock';
            infoDiv.textContent = `⚠ Este insumo se mide en metros y no hay piezas disponibles de "${insumo.nombre}".`;
        } else {
            infoDiv.className = 'info-stock-insumo ok';
            infoDiv.textContent = `📏 Se mide en metros · disponible: ${totalMetros.toFixed(2)} m en ${piezas.length} pieza(s).`;
        }
    } else {
        const stock = insumo.stockUnidades != null ? insumo.stockUnidades : 0;
        campoCantidad.placeholder = 'Unidades';
        campoCantidad.step = '1';

        if (campoPieza) campoPieza.style.display = 'none';

        if (stock <= 0) {
            infoDiv.className = 'info-stock-insumo sin-stock';
            infoDiv.textContent = `⚠ Se vende por unidad y no hay stock de "${insumo.nombre}".`;
        } else {
            infoDiv.className = 'info-stock-insumo ok';
            infoDiv.textContent = `🔢 Se vende por unidad · disponible: ${stock} unidad(es).`;
        }
    }
}

function agregarFilaExtra(valSelect, valLibre, valCant) {
    const cont = document.getElementById('contenedorExtras');
    const idx = extraIndex++;
    cont.insertAdjacentHTML('beforeend', filaExtraHtml(idx));
    const filaCampos = cont.querySelector(`.fila-extra[data-indice="${idx}"]`);
    const sel = filaCampos.querySelector('.select-extra-insumo');
    sel.addEventListener('change', function () { toggleLibre(this); });
    if (valSelect) sel.value = valSelect;
    if (valLibre) filaCampos.querySelector('input[name^="extraNombreLibre"]').value = valLibre;
    if (valCant) filaCampos.querySelector('input[name^="extraCantidad"]').value = valCant;
    toggleLibre(sel);
    actualizarInfoExtra(sel);
}

document.addEventListener('DOMContentLoaded', () => {
    actualizarSelectsManual();
    consultarPrevisualizacion();

    if (typeof extrasExistentes !== 'undefined' && extrasExistentes.length) {
        // Cada extra vuelve con su insumo y su cantidad: al guardar se devuelve lo de antes
        // al inventario y se descuenta otra vez lo que quede en esta lista.
        extrasExistentes.forEach(ex => {
            const enCatalogo = ex.insumoId != null && catalogoInsumos.some(ins => String(ins.id) === String(ex.insumoId));
            agregarFilaExtra(enCatalogo ? String(ex.insumoId) : 'libre', enCatalogo ? '' : ex.nombre, ex.cantidad);
        });
    }
});

// ─── Antes de enviar ───────────────────────────────────────────────────
// 1) Las casillas sin marcar no viajan en el formulario y el servidor las
//    tomaba como marcadas (Pitillo y Conector quedaban siempre puestos).
//    Aquí se mandan como "false".
// 2) Si se borró un insumo extra del medio, se renumeran los que quedan
//    (si no, los de abajo no se guardaban).
(function () {
    const form = ckPitillo ? ckPitillo.closest('form') : null;
    if (!form) return;
    form.addEventListener('submit', () => {
        form.querySelectorAll('input.falso-auto').forEach(x => x.remove());
        [ckPitillo, ckConector].forEach(chk => {
            if (chk && !chk.checked) {
                const oculto = document.createElement('input');
                oculto.type = 'hidden';
                oculto.className = 'falso-auto';
                oculto.name = chk.name;
                oculto.value = 'false';
                form.appendChild(oculto);
            }
        });

        const filas = Array.from(form.querySelectorAll('.fila-extra'));
        const infos = Array.from(form.querySelectorAll('.fila-extra-info'));
        const usadas = new Set();
        filas.forEach((fila, i) => {
            const viejo = fila.getAttribute('data-indice');
            const info = infos.find(x => x.getAttribute('data-indice') === viejo);
            [fila, info].forEach(bloque => {
                if (!bloque) return;
                bloque.querySelectorAll('[name]').forEach(el => {
                    const m = el.name.match(/^([A-Za-z]+)\[\d+\]$/);
                    if (m) el.name = m[1] + '[' + i + ']';
                });
            });
            if (info) usadas.add(info);
        });
        infos.forEach(info => {
            if (!usadas.has(info)) info.querySelectorAll('[name]').forEach(el => { el.disabled = true; });
        });
    });
})();