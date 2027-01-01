/*
 * Pantalla: templates/instalaciones/mi_calendario.html (la agenda de cada instalador)
 *
 * Misma agenda semanal de Instalaciones del almacén: filas por hora y columnas por día
 * (en el celular, una lista por día). Solo salen las tareas del instalador que entró.
 * Los datos vienen de GET /mi-calendario/eventos (el mismo de antes).
 * El instalador con permisos puede tocar un "+" para agregar algo a esa hora.
 */
(function () {
    'use strict';

    const HORA_INICIO = 6;     // 6 a. m.
    const HORA_FIN = 19;       // la última fila es 7 p. m.
    const DIAS = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
    const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto',
        'septiembre', 'octubre', 'noviembre', 'diciembre'];

    // ───────────────────────── utilidades ─────────────────────────
    function tokenActual() {
        try { return localStorage.getItem('authToken'); } catch (e) { return null; }
    }
    function cabecerasAuth() {
        const t = tokenActual();
        return t ? { 'Authorization': 'Bearer ' + t } : {};
    }
    function conToken(url) {
        const t = tokenActual();
        return t ? url + (url.includes('?') ? '&' : '?') + 'token=' + encodeURIComponent(t) : url;
    }
    function esc(s) {
        return String(s == null ? '' : s).replace(/[&<>"']/g, c =>
            ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }
    function dos(n) { return (n < 10 ? '0' : '') + n; }
    function fechaISO(d) { return d.getFullYear() + '-' + dos(d.getMonth() + 1) + '-' + dos(d.getDate()); }
    function fechaConZona(d) {
        const min = -d.getTimezoneOffset();
        const signo = min >= 0 ? '+' : '-';
        const a = Math.abs(min);
        return fechaISO(d) + 'T00:00:00' + signo + dos(Math.floor(a / 60)) + ':' + dos(a % 60);
    }
    function lunesDe(d) {
        const r = new Date(d.getFullYear(), d.getMonth(), d.getDate());
        r.setDate(r.getDate() - (r.getDay() + 6) % 7);
        return r;
    }
    function sumarDias(d, n) { const r = new Date(d); r.setDate(r.getDate() + n); return r; }
    function leerFecha(s) {
        const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(s || '');
        return m ? new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5]) : null;
    }
    function horaTexto(h) {
        const ampm = h < 12 ? 'a. m.' : 'p. m.';
        const h12 = h % 12 === 0 ? 12 : h % 12;
        return h12 + ':00 ' + ampm;
    }
    function obtenerJSON(url) {
        return fetch(url, { headers: cabecerasAuth(), credentials: 'same-origin' }).then(r => {
            const tipo = r.headers.get('content-type') || '';
            if (!r.ok || !tipo.includes('application/json')) throw new Error('Sesión vencida o error del servidor');
            return r.json();
        });
    }

    const puedeCrear = () => !!document.getElementById('puedeCrearTareas');

    // ═════════════════════════ AGENDA SEMANAL ═════════════════════════
    const params = new URLSearchParams(window.location.search);
    let lunes = lunesDe(params.get('semana') ? (leerFecha(params.get('semana') + 'T00:00') || new Date()) : new Date());

    function urlNueva(fecha, hora) {
        return '/mi-calendario/nueva?fecha=' + encodeURIComponent(fecha + 'T' + dos(hora) + ':00');
    }

    function chipTarea(ev) {
        const p = ev.extendedProps || {};
        const clases = (ev.classNames || []);
        const color = p.color || ev.backgroundColor || '#1976d2';
        const hecho = clases.includes('evento-terminado');
        let estado = '';
        if (clases.includes('evento-garantia')) estado = '🛠️ En garantía';
        else if (clases.includes('evento-cancelado')) estado = '❌ Cancelada';
        else if (clases.includes('evento-vencido')) estado = '⚠️ Vencida';
        else if (clases.includes('evento-en-curso')) estado = '▶ En curso';
        else if (hecho) estado = '✓ ' + (p.estado || 'Terminada');

        const titulo = [p.horario, (p.tipo || '') + ' · ' + (p.cliente || ev.title || ''),
            p.instaladores ? '🔧 ' + p.instaladores : '', p.direccion ? '📍 ' + p.direccion : '',
            p.estado, p.motivo ? 'Razón: ' + p.motivo : '', p.origen].filter(Boolean).join('\n');

        let h = '<a class="tarea ' + clases.map(c => esc(c)).join(' ') + '" style="--c:' + esc(color) + '"'
            + ' href="' + esc(p.urlDetalle || '#') + '" title="' + esc(titulo) + '">';
        h += '<span class="tarea-hora">' + esc(p.horario || '') + '</span>';
        h += '<span class="tarea-cliente">' + esc(p.cliente || ev.title || '') + '</span>';
        h += '<span class="tarea-detalle">' + esc(p.tipo || '') + (p.direccion ? ' · 📍 ' + esc(p.direccion) : '') + '</span>';
        if (estado) h += '<span class="tarea-estado">' + esc(estado) + '</span>';
        h += '</a>';
        return h;
    }

    function pintarAgenda(eventos) {
        const hoy = fechaISO(new Date());
        const ahora = new Date();
        const crear = puedeCrear();
        const porCelda = {};
        let hayDomingo = false;
        eventos.forEach(ev => {
            const ini = leerFecha(ev.start);
            if (!ini) return;
            let h = ini.getHours();
            if (h < HORA_INICIO) h = HORA_INICIO;
            if (h > HORA_FIN) h = HORA_FIN;
            ev._ini = ini;
            (porCelda[fechaISO(ini) + '|' + h] = porCelda[fechaISO(ini) + '|' + h] || []).push(ev);
            if (ini.getDay() === 0) hayDomingo = true;
        });
        Object.values(porCelda).forEach(l => l.sort((a, b) => a._ini - b._ini));

        const nDias = hayDomingo ? 7 : 6;
        const dias = [];
        for (let i = 0; i < nDias; i++) dias.push(sumarDias(lunes, i));

        // ── Tabla (computador) ──
        let t = '<table class="calendario"><thead><tr><th class="col-hora">Hora</th>';
        dias.forEach((d, i) => {
            t += '<th class="' + (fechaISO(d) === hoy ? 'es-hoy' : '') + '"><div>' + DIAS[i] + '</div><small>'
                + dos(d.getDate()) + '/' + dos(d.getMonth() + 1) + '</small></th>';
        });
        t += '</tr></thead><tbody>';
        for (let h = HORA_INICIO; h <= HORA_FIN; h++) {
            t += '<tr><td class="col-hora">' + horaTexto(h) + '</td>';
            dias.forEach(d => {
                const f = fechaISO(d);
                const pasada = new Date(d.getFullYear(), d.getMonth(), d.getDate(), h + 1) <= ahora;
                const lista = porCelda[f + '|' + h] || [];
                t += '<td class="' + (pasada ? 'pasada' : '') + (lista.length ? ' con-tareas' : '') + '">';
                lista.forEach(ev => { t += chipTarea(ev); });
                if (crear && !pasada) {
                    t += '<a class="libre' + (lista.length ? ' libre-mini' : '') + '" href="' + esc(urlNueva(f, h))
                        + '" title="Agregar algo a esta hora">+</a>';
                }
                t += '</td>';
            });
            t += '</tr>';
        }
        t += '</tbody></table>';

        // ── Lista por día (celular) ──
        let m = '<div class="vista-dias">';
        dias.forEach((d, i) => {
            const f = fechaISO(d);
            const delDia = eventos.filter(ev => ev._ini && fechaISO(ev._ini) === f).sort((a, b) => a._ini - b._ini);
            m += '<div class="dia' + (f === hoy ? ' es-hoy' : '') + '"><div class="dia-cabeza"><span>'
                + (f === hoy ? 'Hoy · ' : '') + DIAS[i] + ' ' + d.getDate() + ' de ' + MESES[d.getMonth()] + '</span>';
            if (crear && f >= hoy) m += '<a class="btn btn-sm btn-outline-primary" href="' + esc(urlNueva(f, 8)) + '">+ Agregar</a>';
            m += '</div>';
            m += delDia.length ? delDia.map(chipTarea).join('') : '<div class="dia-vacio">Sin tareas</div>';
            m += '</div>';
        });
        m += '</div>';

        document.getElementById('calendario').innerHTML = t + m;
        document.getElementById('totalSemana').textContent = eventos.length + (eventos.length === 1 ? ' tarea' : ' tareas');
    }

    function tituloSemana() {
        const fin = sumarDias(lunes, 6);
        const el = document.getElementById('tituloSemana');
        const quien = el.dataset.quien || '';
        const rango = lunes.getMonth() === fin.getMonth()
            ? lunes.getDate() + ' al ' + fin.getDate() + ' de ' + MESES[fin.getMonth()] + ' ' + fin.getFullYear()
            : lunes.getDate() + ' de ' + MESES[lunes.getMonth()] + ' al ' + fin.getDate() + ' de ' + MESES[fin.getMonth()] + ' ' + fin.getFullYear();
        el.textContent = (quien ? quien + ' · ' : '') + 'Semana del ' + rango;
    }

    function cargarAgenda() {
        tituloSemana();
        document.getElementById('irFecha').value = fechaISO(lunes);
        const u = new URL(window.location.href);
        u.searchParams.set('semana', fechaISO(lunes));
        u.searchParams.delete('token');
        history.replaceState(null, '', u.pathname + u.search);

        const q = new URLSearchParams({ start: fechaConZona(lunes), end: fechaConZona(sumarDias(lunes, 7)) });
        obtenerJSON('/mi-calendario/eventos?' + q)
            .then(eventos => {
                document.getElementById('avisoCarga').style.display = 'none';
                pintarAgenda(Array.isArray(eventos) ? eventos : []);
            })
            .catch(() => {
                document.getElementById('avisoCarga').style.display = 'block';
                document.getElementById('calendario').innerHTML = '';
            });
    }

    /** Número de mensajes sin leer del chat de instaladores (en el botón 💬 Chat). */
    function revisarChat() {
        fetch(conToken('/chat-instaladores/estado'), { credentials: 'same-origin', cache: 'no-store' })
            .then(r => r.ok ? r.json() : null)
            .then(d => {
                const b = document.getElementById('chatNoLeidos');
                if (!b || !d || !d.integrante) return;
                if (d.noLeidos > 0) { b.textContent = d.noLeidos > 99 ? '99+' : String(d.noLeidos); b.hidden = false; }
                else b.hidden = true;
            })
            .catch(() => {});
    }

    document.addEventListener('DOMContentLoaded', () => {
        if (window.innerWidth >= 768) document.getElementById('leyenda').setAttribute('open', '');
        cargarAgenda();
        revisarChat();
        setInterval(revisarChat, 60000);

        document.getElementById('semanaAnterior').addEventListener('click', () => { lunes = sumarDias(lunes, -7); cargarAgenda(); });
        document.getElementById('semanaSiguiente').addEventListener('click', () => { lunes = sumarDias(lunes, 7); cargarAgenda(); });
        document.getElementById('semanaHoy').addEventListener('click', () => { lunes = lunesDe(new Date()); cargarAgenda(); });
        document.getElementById('formIrSemana').addEventListener('submit', e => {
            e.preventDefault();
            const v = document.getElementById('irFecha').value;
            const d = v ? leerFecha(v + 'T00:00') : null;
            if (d) { lunes = lunesDe(d); cargarAgenda(); }
        });
    });
})();