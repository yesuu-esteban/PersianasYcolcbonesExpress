/* Chats de cotizaciones, de almacén y de instaladores — pantalla: templates/chat/sala.html
 *  La plantilla dice cuál chat es (window.chatBase: /chat-cotizaciones, /chat-almacen o /chat-instaladores)
 *  y sus textos. En el de instaladores la oficina escoge "Para" (#paraSelect).
 *
 *  - Pide los mensajes cada 4 segundos (cada 25 si la pantalla está en segundo plano).
 *  - La agenda del día la manda el programa a la medianoche; las citas se leen del calendario,
 *    así que si borran, cambian o agregan una, el bloque se actualiza solo.
 *  - Notificaciones al celular: botón 🔔 (usa el archivo /js/chat/sw.js).
 */
(function () {
    'use strict';

    const BASE = window.chatBase || '/chat-cotizaciones';
    const TEXTO_VACIO = window.chatVacio || 'Todavía no hay mensajes.';
    const TEXTO_AGENDA_VACIA = window.chatAgendaVacia || 'No hay nada agendado para este día.';
    const UNIDAD = window.chatUnidad || 'cita';
    const UNIDADES = window.chatUnidades || 'citas';
    const SW_URL = '/js/chat/sw.js';
    const SW_SCOPE = '/js/chat/';
    const COLORES = ['#1f7aec', '#d6336c', '#2b8a3e', '#e8590c', '#7048e8', '#0c8599', '#a61e4d', '#5c940d'];

    const lista = document.getElementById('listaMensajes');
    const form = document.getElementById('formEnviar');
    const campo = document.getElementById('texto');
    const btnEnviar = document.getElementById('btnEnviar');
    const btnBajar = document.getElementById('btnBajar');

    let ultimoJson = '';
    let ultimosMensajes = [];
    const borrando = new Set();   // mensajes que se están borrando: ya no se muestran
    let primeraVez = true;
    let ultimoIdVisto = 0;
    let temporizador = null;

    // ═══════════════════════════════════════════════════════════════
    // PEDIDOS AL SERVIDOR
    // ═══════════════════════════════════════════════════════════════

    function conToken(url) {
        let t = null;
        try { t = localStorage.getItem('authToken'); } catch (e) { /* sin localStorage */ }
        if (!t) return url;
        return url + (url.includes('?') ? '&' : '?') + 'token=' + encodeURIComponent(t);
    }

    async function pedirJson(url, opciones) {
        const r = await fetch(conToken(url), Object.assign({ credentials: 'same-origin', cache: 'no-store' }, opciones || {}));
        if (r.status === 403) { window.location.href = conToken('/portal'); throw new Error('sin acceso'); }
        let datos = {};
        try { datos = await r.json(); } catch (e) { /* respuesta vacía */ }
        if (!r.ok) throw new Error(datos.error || ('Error ' + r.status));
        return datos;
    }

    function postForm(url, campos) {
        return pedirJson(url, {
            method: 'POST',
            headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
            body: new URLSearchParams(campos || {}).toString()
        });
    }

    function postJson(url, obj) {
        return pedirJson(url, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(obj || {})
        });
    }

    // ═══════════════════════════════════════════════════════════════
    // PINTAR MENSAJES
    // ═══════════════════════════════════════════════════════════════

    function el(tag, clase, texto) {
        const e = document.createElement(tag);
        if (clase) e.className = clase;
        if (texto !== undefined && texto !== null) e.textContent = texto;
        return e;
    }

    /** Texto con los links convertidos en enlaces (sin usar innerHTML). */
    function textoConLinks(contenedor, texto) {
        const partes = String(texto || '').split(/(https?:\/\/[^\s]+)/g);
        partes.forEach((p, i) => {
            if (i % 2 === 1) {
                const a = el('a', null, p);
                a.href = p;
                a.target = '_blank';
                a.rel = 'noopener';
                a.classList.add('no-token');
                contenedor.appendChild(a);
            } else if (p) {
                contenedor.appendChild(document.createTextNode(p));
            }
        });
    }

    function colorDe(usuario) {
        let h = 0;
        for (const c of String(usuario || '')) h = (h * 31 + c.charCodeAt(0)) >>> 0;
        return COLORES[h % COLORES.length];
    }

    function fechaLocal(iso) {
        const [y, m, d] = iso.split('-').map(Number);
        return new Date(y, m - 1, d);
    }

    function textoDia(iso) {
        if (!iso) return '';
        const f = fechaLocal(iso);
        const hoy = new Date(); hoy.setHours(0, 0, 0, 0);
        const dias = Math.round((hoy - f) / 86400000);
        if (dias === 0) return 'Hoy';
        if (dias === 1) return 'Ayer';
        const t = f.toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long' });
        return t.charAt(0).toUpperCase() + t.slice(1);
    }

    function pintarCita(c) {
        const fila = el('div', 'cita');
        const hora = el('div', 'hora', c.hora);
        hora.appendChild(el('small', null, 'a ' + c.horaFin));
        fila.appendChild(hora);

        const info = el('div');
        if (c.tipo) info.appendChild(el('div', 'tipo-tarea', c.tipo + (c.pedido ? ' · pedido ' + c.pedido : '')));
        info.appendChild(el('div', 'cliente', c.cliente));
        if (c.fecha) info.appendChild(el('div', 'dato fecha-tarea', '📅 ' + c.fecha + ', ' + c.hora + ' – ' + c.horaFin));
        if (c.instaladores) info.appendChild(el('div', 'dato', '🔧 ' + c.instaladores));
        if (c.celular) {
            const d = el('div', 'dato', '📞 ');
            const a = el('a', 'no-token', c.celular);
            a.href = 'tel:' + c.celular.replace(/[^\d+]/g, '');
            d.appendChild(a);
            info.appendChild(d);
        }
        const lugar = [c.direccion, c.barrio].filter(Boolean).join(' · ');
        if (lugar) info.appendChild(el('div', 'dato', '📍 ' + lugar));
        if (c.urlMapa) {
            const d = el('div', 'dato');
            const a = el('a', 'no-token', '🗺️ Ver en el mapa');
            a.href = c.urlMapa;
            a.target = '_blank';
            a.rel = 'noopener';
            d.appendChild(a);
            info.appendChild(d);
        }
        if (c.asesor) info.appendChild(el('div', 'dato', '👤 Asesor: ' + c.asesor));
        if (c.vendedor) info.appendChild(el('div', 'dato', '🤝 Vendedor: ' + c.vendedor));
        if (c.productos) info.appendChild(el('div', 'dato', '📦 ' + c.productos));
        if (c.notas) info.appendChild(el('div', 'notas', '📝 ' + c.notas));
        if (c.observaciones) info.appendChild(el('div', 'notas', '💬 ' + c.observaciones));
        if (c.estado) info.appendChild(el('span', 'estado-tarea', c.estado));
        fila.appendChild(info);
        return fila;
    }

    function pintarAgenda(m) {
        const fila = el('div', 'fila-sistema');
        const t = el('div', 'tarjeta-agenda');
        t.appendChild(el('div', 'titulo', m.texto));
        const n = (m.citas || []).length;
        if (n === 0) {
            t.appendChild(el('div', 'agenda-vacia', TEXTO_AGENDA_VACIA));
        } else {
            t.appendChild(el('div', 'resumen', n === 1 ? '1 ' + UNIDAD : n + ' ' + UNIDADES + ', en orden de hora'));
            m.citas.forEach(c => t.appendChild(pintarCita(c)));
        }
        t.appendChild(el('div', 'pie-hora', m.hora));
        fila.appendChild(t);
        return fila;
    }

    function pintarAviso(m) {
        const fila = el('div', 'fila-sistema');
        const t = el('div', 'tarjeta-agenda tarjeta-aviso');
        t.appendChild(el('div', 'titulo', m.texto));
        if (m.cita) t.appendChild(pintarCita(m.cita));
        t.appendChild(el('div', 'pie-hora', m.hora));
        fila.appendChild(t);
        return fila;
    }

    function pintarTexto(m) {
        const fila = el('div', 'fila-msg' + (m.mio ? ' mio' : ''));
        const b = el('div', 'burbuja');
        if (!m.mio) {
            const autor = el('div', 'autor', m.autorNombre || m.autor);
            autor.style.color = colorDe(m.autor);
            b.appendChild(autor);
        }
        // Foto o video (subido en el chat, en una garantía o en una cotización)
        if (m.adjuntoId) {
            const url = '/adjuntos/' + m.adjuntoId;
            if (m.adjuntoTipo === 'video') {
                const v = el('video', 'chat-media');
                v.src = url;
                v.controls = true;
                v.preload = 'metadata';
                v.setAttribute('playsinline', '');
                v.addEventListener('error', () => v.replaceWith(el('div', 'texto adjunto-borrado', '🗑️ Este video ya no está')));
                b.appendChild(v);
            } else {
                const a = el('a', 'chat-media-link no-token');
                a.href = url;
                a.target = '_blank';
                a.rel = 'noopener';
                const img = el('img', 'chat-media');
                img.src = url;
                img.loading = 'lazy';
                img.alt = 'Foto';
                // Cuando carga la foto, si se estaba al final, se baja para que se vea completa
                img.addEventListener('load', () => { if (cercaDelFinal()) bajar(); });
                img.addEventListener('error', () => a.replaceWith(el('div', 'texto adjunto-borrado', '🗑️ Esta foto ya no está')));
                a.appendChild(img);
                b.appendChild(a);
            }
        }
        // Chat de instaladores: a quién va el mensaje ("🔒 Para Juan", "🔒 Lo ve la oficina"…)
        if (m.para) b.appendChild(el('div', 'para-msg', m.para));
        if (m.texto) {
            const tx = el('div', 'texto');
            textoConLinks(tx, m.texto);
            b.appendChild(tx);
        }
        const pie = el('div', 'pie');
        if (m.puedeBorrar) {
            const borrar = el('button', 'btn-borrar-msg', '🗑️');
            borrar.type = 'button';
            borrar.title = 'Borrar mensaje';
            borrar.addEventListener('click', () => preguntarBorrar(pie, borrar, m.id));
            pie.appendChild(borrar);
        }
        pie.appendChild(el('span', null, m.hora));
        b.appendChild(pie);
        fila.appendChild(b);
        return fila;
    }

    function cercaDelFinal() {
        return lista.scrollHeight - lista.scrollTop - lista.clientHeight < 120;
    }

    function bajar() {
        lista.scrollTop = lista.scrollHeight;
        btnBajar.hidden = true;
    }

    function pintar(mensajes) {
        const estabaAbajo = primeraVez || cercaDelFinal();
        const scrollAntes = lista.scrollTop;
        lista.replaceChildren();

        if (!mensajes.length) {
            lista.appendChild(el('div', 'chat-vacio', TEXTO_VACIO));
        }
        let diaAnterior = '';
        mensajes.filter(m => !borrando.has(m.id)).forEach(m => {
            if (m.fecha && m.fecha !== diaAnterior) {
                const sep = el('div', 'separador-dia');
                sep.appendChild(el('span', null, textoDia(m.fecha)));
                lista.appendChild(sep);
                diaAnterior = m.fecha;
            }
            if (m.tipo === 'AGENDA') lista.appendChild(pintarAgenda(m));
            else if (m.tipo === 'AVISO') lista.appendChild(pintarAviso(m));
            else lista.appendChild(pintarTexto(m));
        });

        if (estabaAbajo) bajar();
        else { lista.scrollTop = scrollAntes; btnBajar.hidden = false; }
        primeraVez = false;
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTUALIZAR, ENVIAR, BORRAR
    // ═══════════════════════════════════════════════════════════════

    async function actualizar() {
        clearTimeout(temporizador);
        try {
            const datos = await pedirJson(BASE + '/mensajes');
            const mensajes = datos.mensajes || [];
            // Los que ya se borraron en el servidor dejan de estar "borrándose"
            borrando.forEach(id => { if (!mensajes.some(m => m.id === id)) borrando.delete(id); });
            const json = JSON.stringify(mensajes);
            if (json !== ultimoJson) {
                ultimoJson = json;
                ultimosMensajes = mensajes;
                pintar(mensajes);
            }
            marcarLeido(datos.mensajes || []);
        } catch (e) {
            if (primeraVez) lista.replaceChildren(el('div', 'chat-vacio', 'No se pudieron cargar los mensajes (' + (e.message || e) + '). Reintentando…'));
        }
        temporizador = setTimeout(actualizar, document.hidden ? 25000 : 4000);
    }

    function marcarLeido(mensajes) {
        if (document.hidden || !mensajes.length) return;
        const ultimo = mensajes[mensajes.length - 1].id;
        if (ultimo > ultimoIdVisto) {
            ultimoIdVisto = ultimo;
            postForm(BASE + '/leido', { hasta: ultimo }).catch(() => {});
        }
    }

    /** Al tocar 🗑️ aparece "¿Borrar? Sí / No" dentro del mismo mensaje (sin ventanas que se queden esperando). */
    function preguntarBorrar(pie, boton, id) {
        if (pie.querySelector('.confirmar-borrar')) return;
        boton.hidden = true;
        const caja = el('span', 'confirmar-borrar', '¿Borrar para todos? ');
        const si = el('button', 'btn-si', 'Sí');
        const no = el('button', 'btn-no', 'No');
        si.type = 'button';
        no.type = 'button';
        si.addEventListener('click', () => borrarMensaje(id));
        no.addEventListener('click', () => { caja.remove(); boton.hidden = false; });
        caja.append(si, ' ', no);
        pie.insertBefore(caja, pie.firstChild);
    }

    /** Se quita de la pantalla al instante; el servidor lo borra por detrás. Si falla, vuelve a aparecer. */
    async function borrarMensaje(id) {
        borrando.add(id);
        pintar(ultimosMensajes);
        try {
            await postForm(BASE + '/mensajes/' + id + '/borrar');
        } catch (e) {
            borrando.delete(id);
            pintar(ultimosMensajes);
            alert(e.message || 'No se pudo borrar el mensaje.');
        }
    }

    function ajustarAltura() {
        campo.style.height = 'auto';
        campo.style.height = Math.min(campo.scrollHeight, 140) + 'px';
    }

    // ── 📎 Fotos y videos: se suben con js/adjuntos/subir.js; lo escrito en la caja va como texto ──
    const formAdjunto = document.getElementById('formAdjuntoChat');
    if (formAdjunto) {
        const notaAdjunto = formAdjunto.querySelector('[name="nota"]');
        formAdjunto.querySelectorAll('input[type="file"]').forEach(i => i.addEventListener('change', () => {
            if (notaAdjunto) notaAdjunto.value = campo.value.trim();
            const sel = document.getElementById('paraSelect');
            const paraAdj = document.getElementById('paraAdjunto');
            if (paraAdj) paraAdj.value = sel ? sel.value : '';
        }));
        formAdjunto.addEventListener('adjuntos-subidos', async () => {
            campo.value = '';
            ajustarAltura();
            primeraVez = true;
            await actualizar();
        });
    }

    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        e.stopImmediatePropagation();   // no lo mande token-nav.js como formulario normal
        const texto = campo.value.trim();
        if (!texto) return;
        btnEnviar.disabled = true;
        try {
            const campos = { texto: texto };
            const sel = document.getElementById('paraSelect');
            if (sel && sel.value) campos.para = sel.value;
            await postForm(BASE + '/enviar', campos);
            campo.value = '';
            ajustarAltura();
            primeraVez = true;   // que baje hasta el mensaje propio
            await actualizar();
        } catch (err) {
            alert(err.message || 'No se pudo enviar. Revisa la conexión.');
        } finally {
            btnEnviar.disabled = false;
            campo.focus();
        }
    }, true);

    campo.addEventListener('input', ajustarAltura);
    // En computador: Enter envía y Shift+Enter hace un salto de línea. En celular Enter es salto de línea.
    campo.addEventListener('keydown', (e) => {
        const esCelular = window.matchMedia('(pointer: coarse)').matches;
        if (e.key === 'Enter' && !e.shiftKey && !esCelular) {
            e.preventDefault();
            form.requestSubmit();
        }
    });

    lista.addEventListener('scroll', () => { if (cercaDelFinal()) btnBajar.hidden = true; });
    btnBajar.addEventListener('click', bajar);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) actualizar(); });

    // ═══════════════════════════════════════════════════════════════
    // INTEGRANTES
    // ═══════════════════════════════════════════════════════════════

    const panel = document.getElementById('panelIntegrantes');
    function abrirPanel() {
        if (typeof panel.showModal === 'function') panel.showModal(); else panel.setAttribute('open', '');
        revisarEstadoNotificaciones();
    }
    document.getElementById('btnIntegrantes').addEventListener('click', abrirPanel);
    document.getElementById('btnCerrarIntegrantes').addEventListener('click', () => panel.close ? panel.close() : panel.removeAttribute('open'));
    document.querySelectorAll('.form-quitar').forEach(f => f.addEventListener('submit', (e) => {
        if (!confirm('¿Sacar a ' + f.dataset.nombre + ' de este chat?')) e.preventDefault();
    }));
    document.querySelectorAll('.form-rol').forEach(f => f.addEventListener('submit', (e) => {
        const pregunta = f.dataset.admin === 'si'
            ? '¿Quitarle a ' + f.dataset.nombre + ' el rol de administrador?'
            : '¿Hacer a ' + f.dataset.nombre + ' administrador del grupo? Podrá agregar y sacar gente y borrar mensajes de otros.';
        if (!confirm(pregunta)) e.preventDefault();
    }));
    if (panel.dataset.abrir === 'si') abrirPanel();

    // ═══════════════════════════════════════════════════════════════
    // NOTIFICACIONES AL CELULAR
    // ═══════════════════════════════════════════════════════════════

    const btnNotif = document.getElementById('btnNotificaciones');
    const avisoNotif = document.getElementById('avisoNotif');
    const estadoNotif = document.getElementById('estadoNotif');

    function soportaPush() {
        return 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;
    }

    function esIphoneSinInstalar() {
        const ios = /iPhone|iPad|iPod/i.test(navigator.userAgent);
        const instalada = window.matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;
        return ios && !instalada;
    }

    function textoAyuda() {
        if (esIphoneSinInstalar()) {
            return 'En iPhone: toca el botón Compartir (cuadrito con flecha) → "Agregar a pantalla de inicio". '
                + 'Abre el programa desde ese ícono, entra al chat y toca 🔔 otra vez.';
        }
        return 'Este navegador no permite notificaciones. Abre el programa en Google Chrome.';
    }

    function base64ABytes(b64) {
        const relleno = '='.repeat((4 - (b64.length % 4)) % 4);
        const s = atob((b64 + relleno).replace(/-/g, '+').replace(/_/g, '/'));
        return Uint8Array.from(s, c => c.charCodeAt(0));
    }

    function mismaClave(sub, clave) {
        try {
            const actual = new Uint8Array(sub.options.applicationServerKey);
            if (actual.length !== clave.length) return false;
            return actual.every((v, i) => v === clave[i]);
        } catch (e) {
            return true;   // el navegador no deja leerla: se asume que es la misma
        }
    }

    async function esperarActivo(reg) {
        if (reg.active) return;
        const sw = reg.installing || reg.waiting;
        if (!sw) return;
        await new Promise((ok) => {
            sw.addEventListener('statechange', () => { if (sw.state === 'activated') ok(); });
            setTimeout(ok, 8000);
        });
    }

    /** Pide permiso (si hace falta), suscribe este dispositivo y lo guarda en el servidor. */
    async function activarNotificaciones(pedirPermiso) {
        if (!soportaPush()) {
            if (pedirPermiso) alert(textoAyuda());
            return false;
        }
        let permiso = Notification.permission;
        if (permiso === 'default' && pedirPermiso) permiso = await Notification.requestPermission();
        if (permiso !== 'granted') {
            if (pedirPermiso && permiso === 'denied') {
                alert('Las notificaciones están bloqueadas. Toca el candado 🔒 junto a la dirección (o Ajustes del navegador) '
                    + '→ Notificaciones → Permitir, y vuelve a tocar 🔔.');
            }
            mostrarEstado();
            return false;
        }
        try {
            const reg = await navigator.serviceWorker.register(SW_URL, { scope: SW_SCOPE });
            await esperarActivo(reg);
            const { clave } = await pedirJson(BASE + '/push/clave');
            const llave = base64ABytes(clave);
            let sub = await reg.pushManager.getSubscription();
            if (sub && !mismaClave(sub, llave)) { await sub.unsubscribe(); sub = null; }
            if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: llave });
            await postJson(BASE + '/push/suscribir', sub.toJSON());
            mostrarEstado(true);
            return true;
        } catch (e) {
            if (pedirPermiso) alert('No se pudieron activar las notificaciones: ' + (e.message || e));
            mostrarEstado(false);
            return false;
        }
    }

    async function desactivarNotificaciones() {
        try {
            const reg = soportaPush() ? await navigator.serviceWorker.getRegistration(SW_SCOPE) : null;
            const sub = reg ? await reg.pushManager.getSubscription() : null;
            if (sub) {
                await postJson(BASE + '/push/quitar', { endpoint: sub.endpoint });
                await sub.unsubscribe();
            }
        } catch (e) { /* nada */ }
        mostrarEstado(false);
    }

    async function haySuscripcion() {
        if (!soportaPush()) return false;
        const reg = await navigator.serviceWorker.getRegistration(SW_SCOPE);
        return !!(reg && await reg.pushManager.getSubscription());
    }

    async function mostrarEstado(activa) {
        if (activa === undefined) activa = soportaPush() && Notification.permission === 'granted' && await haySuscripcion();
        btnNotif.textContent = activa ? '🔔' : '🔕';
        btnNotif.title = activa ? 'Notificaciones activadas' : 'Activar notificaciones';
        const permiso = soportaPush() ? Notification.permission : 'no';
        avisoNotif.hidden = activa || permiso === 'denied' || (permiso === 'no' && !esIphoneSinInstalar());
        if (estadoNotif) {
            if (activa) estadoNotif.textContent = '✅ Activadas: te llegan los mensajes nuevos aunque el programa esté cerrado.';
            else if (permiso === 'denied') estadoNotif.textContent = '⛔ Bloqueadas en este navegador. Permítelas en el candado 🔒 de la dirección.';
            else if (permiso === 'no') estadoNotif.textContent = textoAyuda();
            else estadoNotif.textContent = 'Desactivadas en este dispositivo.';
        }
    }

    function revisarEstadoNotificaciones() { mostrarEstado(); }

    btnNotif.addEventListener('click', async () => {
        if (btnNotif.textContent === '🔔') abrirPanel();
        else await activarNotificaciones(true);
    });
    document.getElementById('btnActivarAviso').addEventListener('click', () => activarNotificaciones(true));
    document.getElementById('btnActivarPanel').addEventListener('click', () => activarNotificaciones(true));
    document.getElementById('btnDesactivar').addEventListener('click', desactivarNotificaciones);
    document.getElementById('btnProbar').addEventListener('click', async () => {
        const ok = await activarNotificaciones(true);
        if (!ok) return;
        await postForm(BASE + '/push/probar').catch(() => {});
        estadoNotif.textContent = '📨 Enviada. Debe llegar en unos segundos (si el celular está en silencio, llega sin sonido).';
    });

    // Al abrir: si ya dio permiso, se vuelve a registrar sin preguntar (por si cambió algo)
    if (soportaPush() && Notification.permission === 'granted') activarNotificaciones(false);
    else mostrarEstado(false);

    actualizar();
})();