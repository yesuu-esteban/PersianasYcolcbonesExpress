/*
 * Pantalla: templates/instalaciones/panel.html
 *
 * 1) Pestañas de arriba (GET /instalaciones/seguimiento):
 *    Para mañana · Pendientes (más de 1 semana) · Garantías · Cancelados · Todo en bodega.
 * 2) Agenda semanal, igual a la de cotizaciones: filas por hora y columnas por día.
 *    Si varios trabajos caen a la misma hora, salen uno debajo del otro (nunca encima).
 *    Los datos vienen de GET /instalaciones/eventos (el mismo de antes).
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
    function esc(s) {
        return String(s == null ? '' : s).replace(/[&<>"']/g, c =>
            ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }
    function dos(n) { return (n < 10 ? '0' : '') + n; }
    function fechaISO(d) { return d.getFullYear() + '-' + dos(d.getMonth() + 1) + '-' + dos(d.getDate()); }
    /** Igual que lo mandaba el calendario anterior: 2026-12-21T00:00:00-05:00 */
    function fechaConZona(d) {
        const min = -d.getTimezoneOffset();
        const signo = min >= 0 ? '+' : '-';
        const a = Math.abs(min);
        return fechaISO(d) + 'T00:00:00' + signo + dos(Math.floor(a / 60)) + ':' + dos(a % 60);
    }
    function lunesDe(d) {
        const r = new Date(d.getFullYear(), d.getMonth(), d.getDate());
        const dia = (r.getDay() + 6) % 7;           // lunes = 0
        r.setDate(r.getDate() - dia);
        return r;
    }
    function sumarDias(d, n) { const r = new Date(d); r.setDate(r.getDate() + n); return r; }
    /** "2026-12-21T08:30:00" → Date local (sin líos de zona horaria) */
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
            if (!tipo.includes('application/json')) throw new Error('Sesión vencida o error del servidor');
            return r.json().then(j => {
                if (!r.ok) throw new Error(j && j.error ? j.error : 'Error del servidor');
                return j;
            });
        });
    }

    // Para abrir una tarea desde las pestañas: se aprende de la agenda cómo es el enlace de las
    // tareas del jefe (urlDetalle). Si todavía no se sabe, se usa /instalaciones/{id}.
    let plantillaUrlTarea = '/instalaciones/{id}';
    function urlTarea(id) { return plantillaUrlTarea.replace('{id}', id); }

    // ═════════════════════════ PESTAÑAS ═════════════════════════
    const AYUDAS = {
        manana: d => '<strong>' + esc(d.tituloManana || 'Mañana') + '</strong> · pedidos que ya están <strong>En Bodega</strong> '
            + 'y su entrega es mañana. Agéndalos hoy.',
        pendientes: () => 'Lo que lleva <strong>más de una semana</strong> pasado de la fecha planeada: pedidos en bodega '
            + 'sin agendar e instalaciones agendadas que no se han terminado.',
        garantias: () => 'Instalaciones que se pusieron <strong>en garantía</strong>, con la razón. El pedido queda libre '
            + 'para volver a agendarlo.',
        cancelados: () => 'Tareas <strong>canceladas</strong>, con la razón.',
        bodega: () => 'Todos los pedidos que están <strong>En Bodega</strong> y todavía no tienen instalación, de cualquier fecha.'
    };
    const VACIOS = {
        manana: 'No hay pedidos en bodega para instalar mañana. 🎉',
        pendientes: 'No hay nada con más de una semana de atraso. 👍',
        garantias: 'No hay instalaciones en garantía.',
        cancelados: 'No hay tareas canceladas.',
        bodega: 'No hay pedidos en bodega sin agendar.'
    };

    let datosSeguimiento = null;
    let listaActiva = 'manana';

    function tarjeta(item, lista) {
        const esTarea = item.tareaId != null;
        const url = esTarea ? urlTarea(item.tareaId) : item.url;
        let h = '<div class="tarjeta tarjeta-' + lista + '">';
        h += '<div class="tarjeta-cabeza">';
        if (item.pedidoId != null) h += '<span class="num">PEDIDO #' + esc(item.pedidoId) + '</span>';
        if (esTarea && item.tipo) h += '<span class="tipo">' + esc(item.tipo) + '</span>';
        h += '</div>';
        h += '<div class="cliente">' + esc(item.cliente) + '</div>';
        if (item.direccion) h += '<div class="dato">📍 ' + esc(item.direccion) + '</div>';
        if (item.telefono) h += '<div class="dato">📞 ' + esc(item.telefono) + '</div>';
        if (esTarea) {
            if (item.fecha) h += '<div class="dato">📅 ' + esc(item.fecha) + '</div>';
            if (item.instaladores) h += '<div class="dato">🔧 ' + esc(item.instaladores) + '</div>';
        } else {
            h += '<div class="dato' + (item.entregaVencida ? ' vencida' : '') + '">🚚 Entrega: ' + esc(item.entrega) + '</div>';
        }
        if (item.productos) h += '<div class="productos">' + esc(item.productos) + '</div>';
        if (item.motivo) {
            const etiqueta = lista === 'garantias' ? 'Razón de la garantía' : lista === 'cancelados' ? 'Razón' : 'Atraso';
            h += '<div class="motivo"><strong>' + etiqueta + ':</strong> ' + esc(item.motivo) + '</div>';
        }
        if (item.seguimiento) h += '<div class="seguimiento-txt">' + esc(item.seguimiento) + '</div>';
        h += '<div class="tarjeta-botones">';
        if (esTarea) {
            h += '<a class="btn btn-sm btn-outline-secondary" href="' + esc(url) + '">Ver / editar</a>';
            if (lista === 'garantias' && item.pedidoId != null && !item.seguimiento) {
                h += '<a class="btn btn-sm btn-warning" href="/instalaciones/nueva?pedidoId=' + esc(item.pedidoId) + '">Agendar de nuevo</a>';
            }
        } else {
            h += '<a class="btn btn-sm btn-primary" href="' + esc(url) + '">📅 Agendar instalación</a>';
        }
        h += '</div></div>';
        return h;
    }

    function pintarLista() {
        const cont = document.getElementById('tarjetas');
        const ayuda = document.getElementById('ayudaLista');
        if (!datosSeguimiento) return;
        const items = datosSeguimiento[listaActiva] || [];
        ayuda.innerHTML = AYUDAS[listaActiva](datosSeguimiento);
        cont.innerHTML = items.length
            ? items.map(i => tarjeta(i, listaActiva)).join('')
            : '<div class="sin-items">' + VACIOS[listaActiva] + '</div>';
    }

    function cargarSeguimiento() {
        obtenerJSON('/instalaciones/seguimiento').then(d => {
            datosSeguimiento = d;
            ['manana', 'pendientes', 'garantias', 'cancelados', 'bodega'].forEach(k => {
                const el = document.getElementById('cuenta-' + k);
                const n = (d[k] || []).length;
                el.textContent = n;
                el.classList.toggle('cero', n === 0);
            });
            pintarLista();
        }).catch(err => {
            document.getElementById('ayudaLista').innerHTML =
                '<span class="text-danger">No se pudo cargar el seguimiento: ' + esc(err.message) + '</span>';
            document.querySelectorAll('.pestanas .cuenta').forEach(el => { el.textContent = '–'; });
        });
    }

    function prepararPestanas() {
        document.querySelectorAll('.pestana').forEach(b => {
            b.addEventListener('click', () => {
                listaActiva = b.dataset.lista;
                document.querySelectorAll('.pestana').forEach(o => {
                    const activa = o === b;
                    o.classList.toggle('activa', activa);
                    o.setAttribute('aria-selected', activa ? 'true' : 'false');
                });
                pintarLista();
            });
        });
    }

    // ═════════════════════════ AGENDA SEMANAL ═════════════════════════
    const params = new URLSearchParams(window.location.search);
    let lunes = lunesDe(params.get('semana') ? (leerFecha(params.get('semana') + 'T00:00') || new Date()) : new Date());
    let instaladorId = '';

    function urlNueva(fecha, hora) {
        let u = '/instalaciones/nueva?fecha=' + encodeURIComponent(fecha + 'T' + dos(hora) + ':00');
        if (instaladorId) u += '&instaladorId=' + instaladorId;
        return u;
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

        const titulo = [p.horario, p.tipo + ' · ' + (p.cliente || ''), p.instaladores ? '🔧 ' + p.instaladores : '',
            p.direccion ? '📍 ' + p.direccion : '', p.estado, p.motivo ? 'Razón: ' + p.motivo : '', p.origen]
            .filter(Boolean).join('\n');

        let h = '<a class="tarea ' + clases.map(c => esc(c)).join(' ') + '" style="--c:' + esc(color) + '"'
            + ' href="' + esc(p.urlDetalle || '#') + '" title="' + esc(titulo) + '">';
        h += '<span class="tarea-hora">' + esc(p.horario || '') + '</span>';
        h += '<span class="tarea-cliente">' + esc(p.cliente || ev.title) + '</span>';
        h += '<span class="tarea-detalle">' + esc(p.tipo || '') + (p.instaladores ? ' · 🔧 ' + esc(p.instaladores) : '') + '</span>';
        if (estado) h += '<span class="tarea-estado">' + esc(estado) + '</span>';
        h += '</a>';
        return h;
    }

    function pintarAgenda(eventos) {
        const hoy = fechaISO(new Date());
        const ahora = new Date();
        // Agrupar por día y hora
        const porCelda = {};
        let hayDomingo = false;
        eventos.forEach(ev => {
            const ini = leerFecha(ev.start);
            if (!ini) return;
            const dia = fechaISO(ini);
            let h = ini.getHours();
            if (h < HORA_INICIO) h = HORA_INICIO;
            if (h > HORA_FIN) h = HORA_FIN;
            ev._ini = ini;
            (porCelda[dia + '|' + h] = porCelda[dia + '|' + h] || []).push(ev);
            if (ini.getDay() === 0) hayDomingo = true;
        });
        Object.values(porCelda).forEach(l => l.sort((a, b) => a._ini - b._ini));

        // Aprender el enlace de las tareas del jefe (para las pestañas)
        const delJefe = eventos.find(ev => ev.extendedProps && ev.extendedProps.urlDetalle
            && !(ev.classNames || []).includes('evento-personal')
            && new RegExp('/' + ev.id + '(?=$|[/?#])').test(ev.extendedProps.urlDetalle));
        if (delJefe) {
            plantillaUrlTarea = delJefe.extendedProps.urlDetalle.replace(new RegExp('/' + delJefe.id + '(?=$|[/?#])'), '/{id}');
            if (datosSeguimiento) pintarLista();
        }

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
                const finCelda = new Date(d.getFullYear(), d.getMonth(), d.getDate(), h + 1);
                const pasada = finCelda <= ahora;
                const lista = porCelda[f + '|' + h] || [];
                t += '<td class="' + (pasada ? 'pasada' : '') + (lista.length ? ' con-tareas' : '') + '">';
                lista.forEach(ev => { t += chipTarea(ev); });
                if (!pasada) {
                    t += '<a class="libre' + (lista.length ? ' libre-mini' : '') + '" href="' + esc(urlNueva(f, h))
                        + '" title="' + (lista.length ? 'Otra tarea a esta hora' : 'Poner una tarea aquí') + '">+</a>';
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
            const pasado = f < hoy;
            m += '<div class="dia' + (f === hoy ? ' es-hoy' : '') + '"><div class="dia-cabeza"><span>' + DIAS[i] + ' '
                + d.getDate() + ' de ' + MESES[d.getMonth()] + '</span>';
            if (!pasado) m += '<a class="btn btn-sm btn-outline-primary" href="' + esc(urlNueva(f, 8)) + '">+ Tarea</a>';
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
        // La semana queda en la dirección (para recargar o volver) y en los botones de instalador
        const u = new URL(window.location.href);
        u.searchParams.set('semana', fechaISO(lunes));
        u.searchParams.delete('token');
        history.replaceState(null, '', u.pathname + u.search);
        document.querySelectorAll('.selector-instalador a').forEach(a => {
            const x = new URL(a.getAttribute('href'), window.location.origin);
            x.searchParams.set('semana', fechaISO(lunes));
            a.setAttribute('href', x.pathname + x.search);
        });

        const q = new URLSearchParams({ start: fechaConZona(lunes), end: fechaConZona(sumarDias(lunes, 7)) });
        if (instaladorId) q.set('instaladorId', instaladorId);
        obtenerJSON('/instalaciones/eventos?' + q)
            .then(eventos => {
                document.getElementById('avisoCarga').style.display = 'none';
                pintarAgenda(Array.isArray(eventos) ? eventos : []);
            })
            .catch(() => {
                document.getElementById('avisoCarga').style.display = 'block';
                document.getElementById('calendario').innerHTML = '';
            });
    }

    document.addEventListener('DOMContentLoaded', () => {
        instaladorId = document.getElementById('calendario').dataset.instalador || '';
        if (window.innerWidth >= 768) document.getElementById('leyenda').setAttribute('open', '');

        prepararPestanas();
        cargarSeguimiento();
        cargarAgenda();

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