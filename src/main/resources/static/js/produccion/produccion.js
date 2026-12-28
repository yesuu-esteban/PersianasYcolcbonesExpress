/*
 * Producción (templates/produccion/lista.html):
 *  - Cuenta los pedidos escogidos y habilita el botón Finalizar / Despachar.
 *  - Buscar por número o cliente.
 *  - 📷 Escanear: abre la cámara y lee los QR de las órdenes impresas (o etiquetas) uno tras otro.
 *    Cada QR leído marca ese pedido en la lista. Si el pedido no está en esta lista, dice por qué
 *    (ya está finalizado, ya se despachó, todavía no está finalizado…).
 *  Dos clases de QR (también sirven con la cámara normal del celular):
 *   · ".../produccion/orden/931"     → la ORDEN DE PEDIDO: marca TODO el pedido.
 *   · ".../produccion/producto/5120" → la ETIQUETA de un producto: marca SOLO ese producto.
 *     Si se escanean todas las etiquetas del pedido, queda terminado; si no, queda en proceso.
 */
(function () {
    'use strict';

    const form = document.getElementById('formLote');
    const accion = form ? form.dataset.accion : (new URLSearchParams(location.search).get('ver') || 'finalizar');
    const cuenta = document.getElementById('cuentaEscogidos');
    const btnAccion = document.getElementById('btnAccion');

    function checks() { return form ? [...form.querySelectorAll('.pr-check')] : []; }
    function escogidos() { return checks().filter(c => c.checked); }
    function productosEscaneados() { return form ? [...form.querySelectorAll('input[name="productos"]')] : []; }
    function tarjeta(numero) { return form ? form.querySelector('.pr-orden[data-numero="' + numero + '"]') : null; }

    function actualizar() {
        const n = escogidos().length;
        const np = productosEscaneados().length;
        const texto = document.getElementById('textoEscogidos');
        if (texto) {
            texto.innerHTML = '<strong>' + n + '</strong> pedido(s)' + (np ? ' · <strong>' + np + '</strong> producto(s)' : '');
        } else if (cuenta) cuenta.textContent = n;
        if (btnAccion) btnAccion.disabled = n + np === 0;
        checks().forEach(c => c.closest('.pr-orden').classList.toggle('escogida', c.checked));
        // En cada pedido: cuántas etiquetas van escaneadas
        if (form) form.querySelectorAll('.pr-orden').forEach(t => {
            const total = t.querySelectorAll('li[data-producto]').length;
            const esc = t.querySelectorAll('li.escaneado').length;
            const yaListos = t.querySelectorAll('li[data-producto].hecho').length;
            const caja = t.querySelector('.pr-escaneo');
            if (!caja) return;
            caja.hidden = esc === 0;
            caja.textContent = '📦 ' + (esc + yaListos) + ' de ' + total
                + ((esc + yaListos) >= total ? ' — pedido completo ✔' : ' — faltan ' + (total - esc - yaListos));
            if (esc > 0 && !t.classList.contains('escogida')) t.classList.add('con-escaneo');
        });
        const btnEsc = document.getElementById('btnAccionEscaner');
        if (btnEsc) btnEsc.disabled = n + np === 0;
    }
    if (form) {
        form.addEventListener('change', e => { if (e.target.classList.contains('pr-check')) actualizar(); });
        form.addEventListener('submit', e => {
            const nums = escogidos().map(c => '#' + c.value);
            const prods = productosEscaneados().length;
            if (!nums.length && !prods) { e.preventDefault(); return; }
            const verbo = accion === 'despachar' ? 'DESPACHAR' : 'FINALIZAR';
            const partes = [];
            if (nums.length) partes.push((nums.length === 1 ? 'el pedido completo ' : nums.length + ' pedidos completos: ') + nums.join(', '));
            if (prods) partes.push(prods + ' producto(s) escaneados por etiqueta');
            if (!confirm('¿' + verbo + ' ' + partes.join(' y ') + '?')) {
                e.preventDefault();
                return;
            }
            if (btnAccion) { btnAccion.disabled = true; btnAccion.textContent = 'Guardando…'; }
        });
        actualizar();
    }

    // ── Buscar ──
    const buscar = document.getElementById('buscarPedido');
    if (buscar && form) {
        const quitarTildes = s => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
        buscar.addEventListener('input', () => {
            const q = quitarTildes(buscar.value.trim()).replace(/^#/, '');
            form.querySelectorAll('.pr-orden').forEach(o => {
                const t = quitarTildes(o.dataset.texto || '');
                o.hidden = q !== '' && !t.includes(q) && !(o.dataset.numero === q);
            });
        });
    }

    // ═══════════════════════════════════════════════════════════════
    // ESCÁNER DE QR
    // ═══════════════════════════════════════════════════════════════
    const escaner = document.getElementById('escaner');
    const video = document.getElementById('video');
    const msg = document.getElementById('escanerMsg');
    const lista = document.getElementById('listaEscaneados');
    const btnEscanear = document.getElementById('btnEscanear');
    if (!escaner || !video || !btnEscanear) return;
    escaner.dataset.accion = accion;

    const lienzo = document.createElement('canvas');
    const ctx = lienzo.getContext('2d', { willReadFrequently: true });
    let flujo = null, animando = false, ultimo = '', ultimoCuando = 0;
    const yaLeidos = new Set();

    function decir(texto, tipo) {
        msg.textContent = texto;
        msg.className = 'pr-escaner-msg' + (tipo ? ' ' + tipo : '');
    }
    function anotar(texto, mal) {
        const li = document.createElement('li');
        li.textContent = texto;
        if (mal) li.className = 'mal';
        lista.prepend(li);
    }
    function pitar(bien) {
        try {
            if (navigator.vibrate) navigator.vibrate(bien ? 80 : [60, 60, 60]);
            const AC = window.AudioContext || window.webkitAudioContext;
            if (!AC) return;
            pitar.ac = pitar.ac || new AC();
            const o = pitar.ac.createOscillator(), g = pitar.ac.createGain();
            o.frequency.value = bien ? 1200 : 300;
            g.gain.value = 0.15;
            o.connect(g); g.connect(pitar.ac.destination);
            o.start(); o.stop(pitar.ac.currentTime + (bien ? 0.12 : 0.3));
        } catch (e) { /* sin sonido */ }
    }

    /** El número de pedido que trae el QR: ".../produccion/orden/931", "PCX-931" o "931". */
    function numeroDe(texto) {
        const m = /produccion\/orden\/(\d+)/.exec(texto) || /^\s*(?:PCX-?)?#?(\d{1,7})\s*$/i.exec(texto);
        return m ? m[1] : null;
    }

    /** QR de la ETIQUETA de un producto: marca solo ese producto. */
    async function productoLeido(id) {
        const clave = 'p' + id;
        if (yaLeidos.has(clave)) return;
        yaLeidos.add(clave);
        const li = form ? form.querySelector('li[data-producto="' + id + '"]') : null;
        if (li) {
            const t = li.closest('.pr-orden');
            const num = t.dataset.numero;
            const nombre = li.dataset.nombre || ('producto ' + id);
            if (li.classList.contains('hecho')) {
                const ya = accion === 'despachar' ? 'ya salió' : 'ya estaba finalizado';
                decir('#' + num + ' ' + nombre + ': ' + ya, 'ok');
                anotar('• #' + num + ' ' + nombre + ': ' + ya, false);
                return;
            }
            const i = document.createElement('input');
            i.type = 'hidden'; i.name = 'productos'; i.value = id;
            form.appendChild(i);
            li.classList.add('escaneado');
            const det = t.querySelector('details'); if (det) det.open = true;
            actualizar();
            t.classList.remove('recien'); void t.offsetWidth; t.classList.add('recien');
            const caja = t.querySelector('.pr-escaneo');
            decir('📦 #' + num + ' ' + nombre + ' — ' + (caja ? caja.textContent.replace('📦 ', '') : ''), 'ok');
            anotar('📦 #' + num + ' ' + nombre, false);
            pitar(true);
            return;
        }
        let porque = 'no está en esta lista';
        let quien = 'producto ' + id;
        try {
            const r = await fetch('/produccion/consulta-producto/' + id, { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' });
            const d = await r.json();
            if (d.existe) quien = '#' + d.orden + ' ' + d.nombre;
            if (!d.existe) porque = 'ese producto ya no existe';
            else if (d.ventaDirecta) porque = 'es venta directa (no se fabrica)';
            else if (d.despachado) porque = 'ya salió (despachado)';
            else if (accion === 'finalizar' && d.finalizado) porque = 'ya está finalizado';
            else if (accion === 'despachar' && !d.finalizado) porque = 'todavía no está finalizado';
            else if (accion === 'despachar') porque = 'su pedido todavía no está finalizado completo';
        } catch (e) { /* sin conexión */ }
        decir('⚠ ' + quien + ': ' + porque, 'mal');
        anotar('⚠ ' + quien + ': ' + porque, true);
        pitar(false);
    }

    async function leido(texto) {
        const mp = /produccion\/producto\/(\d+)/.exec(texto);
        if (mp) { productoLeido(mp[1]); return; }
        const n = numeroDe(texto);
        if (!n) { decir('Ese QR no es de una orden de la fábrica.', 'mal'); pitar(false); return; }
        if (yaLeidos.has(n)) {
            const ya = tarjeta(n);
            if (ya && ya.querySelector('.pr-check').checked) decir('El pedido #' + n + ' ya está marcado.', 'ok');
            return;   // si no se pudo agregar, se deja el aviso que ya salió
        }
        const t = tarjeta(n);
        if (t) {
            const c = t.querySelector('.pr-check');
            c.checked = true;
            yaLeidos.add(n);
            actualizar();
            t.classList.remove('recien'); void t.offsetWidth; t.classList.add('recien');
            const quien = t.querySelector('.pr-quien') ? t.querySelector('.pr-quien').innerText.replace(/\s+/g, ' ').trim() : '';
            decir('✔ #' + n + ' agregado', 'ok');
            anotar('✔ #' + n + ' · ' + quien, false);
            pitar(true);
            return;
        }
        // No está en esta lista: se pregunta en qué va
        yaLeidos.add(n);
        let porque = 'no está en esta lista';
        try {
            const r = await fetch('/produccion/consulta/' + n, { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' });
            const d = await r.json();
            if (!d.existe) porque = 'no existe';
            else if (d.soloVenta) porque = 'es solo venta directa (no se fabrica)';
            else if (d.despachada) porque = 'ya está despachado';
            else if (accion === 'finalizar' && d.finalizada) porque = 'ya está finalizado (está en "Por despachar")';
            else if (accion === 'despachar' && !d.finalizada) porque = 'todavía no está finalizado';
        } catch (e) { /* sin conexión: se deja el mensaje general */ }
        decir('⚠ #' + n + ': ' + porque, 'mal');
        anotar('⚠ #' + n + ': ' + porque, true);
        pitar(false);
    }

    function cuadro() {
        if (!animando) return;
        if (video.readyState >= 2 && video.videoWidth) {
            // Se lee en tamaño reducido: más rápido en celulares sencillos
            const escala = Math.min(1, 640 / Math.max(video.videoWidth, video.videoHeight));
            lienzo.width = Math.round(video.videoWidth * escala);
            lienzo.height = Math.round(video.videoHeight * escala);
            ctx.drawImage(video, 0, 0, lienzo.width, lienzo.height);
            const img = ctx.getImageData(0, 0, lienzo.width, lienzo.height);
            const codigo = window.jsQR ? window.jsQR(img.data, img.width, img.height, { inversionAttempts: 'dontInvert' }) : null;
            if (codigo && codigo.data) {
                const ahora = Date.now();
                if (codigo.data !== ultimo || ahora - ultimoCuando > 2500) {
                    ultimo = codigo.data; ultimoCuando = ahora;
                    leido(codigo.data);
                }
            }
        }
        setTimeout(() => requestAnimationFrame(cuadro), 120);
    }

    async function abrir() {
        escaner.hidden = false;
        decir('Abriendo la cámara…');
        if (!window.jsQR) { decir('No cargó el lector de QR. Recarga la página (Ctrl+F5).', 'mal'); return; }
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
            decir('Este navegador no deja usar la cámara. Abre la página en Chrome.', 'mal');
            return;
        }
        try {
            flujo = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
            video.srcObject = flujo;
            await video.play();
            animando = true;
            decir('Apunta la cámara al código QR…');
            requestAnimationFrame(cuadro);
        } catch (e) {
            decir('No se pudo abrir la cámara: dale permiso a la cámara para esta página.', 'mal');
        }
    }
    function cerrar() {
        animando = false;
        if (flujo) flujo.getTracks().forEach(t => t.stop());
        flujo = null;
        video.srcObject = null;
        escaner.hidden = true;
    }

    btnEscanear.addEventListener('click', abrir);
    document.getElementById('btnCerrarEscaner').addEventListener('click', cerrar);
    document.getElementById('btnListoEscaner').addEventListener('click', cerrar);
    document.getElementById('btnAccionEscaner').addEventListener('click', () => {
        cerrar();
        if (form && (escogidos().length || productosEscaneados().length)) form.requestSubmit ? form.requestSubmit() : form.submit();
    });
    document.addEventListener('keydown', e => { if (e.key === 'Escape' && !escaner.hidden) cerrar(); });
})();