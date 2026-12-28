/*
 * Subir FOTOS y VIDEOS (galería de un pedido, cotización y chats).
 * Cualquier <form class="form-adjuntos"> con:
 *   hidden tipo, ref, volver · input[type=file][name=archivos] (uno o varios) · textarea/input name="nota" (opcional)
 *   .barra-subida (opcional, muestra el avance) · .msg-subida (opcional, mensajes)
 * Antes de subir, las FOTOS se achican (lado mayor 1600 px, JPEG): pesan 10 veces menos y suben rápido.
 * Los videos van tal cual (máximo 60 MB).
 * Al terminar: recarga la página, o si el form tiene data-recargar="no" (o está dentro de un .adj-viva),
 * lanza el evento "adjuntos-subidos".
 *
 * Cuadro de fotos "vivo" (.adj-viva con data-tipo y data-ref): carga la lista de /adjuntos/lista y la vuelve
 * a pintar cuando se sube o se borra algo, SIN recargar la página (así no se pierde lo escrito en un formulario).
 */
(function () {
    'use strict';
    const MAX_LADO = 1600, CALIDAD = 0.82, MAX_VIDEO = 60 * 1024 * 1024;

    async function achicar(file) {
        if (!file.type.startsWith('image/') || file.type === 'image/gif') return file;
        try {
            const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' });
            const escala = Math.min(1, MAX_LADO / Math.max(bmp.width, bmp.height));
            if (escala >= 1 && file.size < 1.5 * 1024 * 1024) return file;   // ya es liviana
            const c = document.createElement('canvas');
            c.width = Math.round(bmp.width * escala);
            c.height = Math.round(bmp.height * escala);
            c.getContext('2d').drawImage(bmp, 0, 0, c.width, c.height);
            const blob = await new Promise(r => c.toBlob(r, 'image/jpeg', CALIDAD));
            if (!blob || blob.size >= file.size) return file;
            const nombre = (file.name || 'foto').replace(/\.[^.]+$/, '') + '.jpg';
            return new File([blob], nombre, { type: 'image/jpeg' });
        } catch (e) {
            return file;   // si el navegador no sabe abrirla (ej. HEIC), va la original
        }
    }

    function decir(form, texto, mal) {
        const m = form.querySelector('.msg-subida');
        if (!m) { if (mal) alert(texto); return; }
        m.textContent = texto;
        m.className = 'msg-subida ' + (mal ? 'mal' : 'bien');
        m.hidden = !texto;
    }

    function archivosDe(form) {
        const todos = [];
        form.querySelectorAll('input[type="file"][name="archivos"], input[type="file"][data-archivos]').forEach(i => {
            for (const f of i.files) todos.push(f);
        });
        return todos;
    }

    function pintarVista(form) {
        const vista = form.querySelector('.vista-previa');
        if (!vista) return;
        vista.innerHTML = '';
        archivosDe(form).forEach(f => {
            const caja = document.createElement('div');
            caja.className = 'miniatura';
            if (f.type.startsWith('image/')) {
                const img = document.createElement('img');
                img.src = URL.createObjectURL(f);
                img.alt = f.name;
                caja.appendChild(img);
            } else {
                caja.textContent = '🎥 ' + (f.name || 'video');
                caja.classList.add('es-video');
            }
            vista.appendChild(caja);
        });
        const n = archivosDe(form).length;
        const btn = form.querySelector('[type="submit"]');
        if (btn && btn.dataset.texto) btn.textContent = n ? btn.dataset.texto + ' (' + n + ')' : btn.dataset.texto;
    }

    async function enviar(form) {
        const archivos = archivosDe(form);
        if (!archivos.length) { decir(form, 'Escoge o toma al menos una foto o un video.', true); return; }
        for (const f of archivos) {
            if (f.type.startsWith('video/') && f.size > MAX_VIDEO) {
                decir(form, '«' + f.name + '» pesa más de 60 MB. Graba un video más corto.', true);
                return;
            }
        }
        const btn = form.querySelector('[type="submit"]');
        if (btn) { btn.disabled = true; btn.dataset.antes = btn.textContent; btn.textContent = 'Preparando…'; }
        decir(form, '', false);

        const datos = new FormData();
        ['tipo', 'ref', 'volver'].forEach(n => { const i = form.querySelector('[name="' + n + '"]'); if (i) datos.append(n, i.value); });
        const nota = form.querySelector('[name="nota"]');
        if (nota) datos.append('nota', nota.value);
        for (const f of archivos) datos.append('archivos', await achicar(f), f.name);

        const barra = form.querySelector('.barra-subida');
        const relleno = barra ? barra.querySelector('span') : null;
        if (barra) barra.hidden = false;

        const xhr = new XMLHttpRequest();
        xhr.open('POST', '/adjuntos/subir');
        xhr.setRequestHeader('Accept', 'application/json');
        xhr.upload.onprogress = e => {
            if (!e.lengthComputable) return;
            const p = Math.round(e.loaded * 100 / e.total);
            if (relleno) relleno.style.width = p + '%';
            if (btn) btn.textContent = 'Subiendo… ' + p + '%';
        };
        xhr.onload = () => {
            let r = {};
            try { r = JSON.parse(xhr.responseText); } catch (e) { /* respuesta rara */ }
            if (xhr.status === 200 && r.ok) {
                if (form.dataset.recargar === 'no' || form.closest('.adj-viva')) {
                    form.reset();
                    pintarVista(form);
                    if (barra) barra.hidden = true;
                    if (btn) { btn.disabled = false; btn.textContent = btn.dataset.texto || btn.dataset.antes; }
                    form.dispatchEvent(new CustomEvent('adjuntos-subidos', { bubbles: true, detail: r }));
                } else {
                    window.location.reload();
                }
                return;
            }
            const motivo = r.error || (xhr.status === 413 ? 'El archivo es muy pesado.' : 'No se pudo subir (error ' + xhr.status + ').');
            decir(form, motivo, true);
            if (barra) barra.hidden = true;
            if (btn) { btn.disabled = false; btn.textContent = btn.dataset.antes; }
        };
        xhr.onerror = () => {
            decir(form, 'Se cortó la conexión. Revisa el internet e inténtalo otra vez.', true);
            if (barra) barra.hidden = true;
            if (btn) { btn.disabled = false; btn.textContent = btn.dataset.antes; }
        };
        xhr.send(datos);
    }

    document.addEventListener('change', e => {
        const form = e.target.closest && e.target.closest('form.form-adjuntos');
        if (form && e.target.type === 'file') {
            pintarVista(form);
            if (form.dataset.enviarAlEscoger === 'si') enviar(form);
        }
    });
    document.addEventListener('submit', e => {
        const form = e.target.closest && e.target.closest('form.form-adjuntos');
        if (!form || !window.FormData || !window.XMLHttpRequest) return;   // sin JS moderno: va el formulario normal
        e.preventDefault();
        enviar(form);
    });
    // Botones que abren un input de archivo (ej. "📷 Tomar foto" con la cámara)
    document.addEventListener('click', e => {
        const b = e.target.closest && e.target.closest('[data-abrir-archivo]');
        if (!b) return;
        const i = document.getElementById(b.dataset.abrirArchivo);
        if (i) i.click();
    });

    // ═══ Cuadro de fotos vivo ═══
    function pintarLista(caja, lista) {
        const gal = caja.querySelector('.adj-galeria');
        const cuenta = caja.querySelector('.adj-cuenta');
        if (cuenta) cuenta.textContent = lista.length ? '(' + lista.length + ')' : '';
        if (!gal) return;
        gal.innerHTML = '';
        if (!lista.length) {
            const p = document.createElement('p');
            p.className = 'adj-vacio';
            p.textContent = 'Todavía no hay fotos ni videos.';
            gal.appendChild(p);
            return;
        }
        lista.forEach(a => {
            const fig = document.createElement('figure');
            fig.className = 'adj-item';
            const url = '/adjuntos/' + a.id;
            if (a.video) {
                const v = document.createElement('video');
                v.src = url; v.controls = true; v.preload = 'metadata'; v.setAttribute('playsinline', '');
                fig.appendChild(v);
            } else {
                const l = document.createElement('a');
                l.href = url; l.target = '_blank'; l.rel = 'noopener';
                const img = document.createElement('img');
                img.src = url; img.loading = 'lazy'; img.alt = 'Foto';
                l.appendChild(img);
                fig.appendChild(l);
            }
            const cap = document.createElement('figcaption');
            if (a.nota) {
                const n = document.createElement('span');
                n.className = 'adj-nota-txt'; n.textContent = a.nota;
                cap.appendChild(n);
            }
            const q = document.createElement('span');
            q.className = 'adj-quien';
            q.textContent = a.fecha + (a.quien ? ' · ' + a.quien : '');
            cap.appendChild(q);
            if (a.puedeBorrar) {
                const f = document.createElement('div');
                f.className = 'adj-borrar';
                const b = document.createElement('button');
                b.type = 'button'; b.title = 'Borrar'; b.textContent = '🗑️';
                b.addEventListener('click', () => borrar(caja, a.id));
                f.appendChild(b);
                cap.appendChild(f);
            }
            fig.appendChild(cap);
            gal.appendChild(fig);
        });
    }

    function cargar(caja) {
        const url = '/adjuntos/lista?tipo=' + encodeURIComponent(caja.dataset.tipo) + '&ref=' + encodeURIComponent(caja.dataset.ref);
        fetch(url, { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
            .then(r => r.ok ? r.json() : Promise.reject(r.status))
            .then(lista => pintarLista(caja, Array.isArray(lista) ? lista : []))
            .catch(() => {
                const gal = caja.querySelector('.adj-galeria');
                if (gal) gal.innerHTML = '<p class="adj-vacio">No se pudieron cargar las fotos.</p>';
            });
    }

    function borrar(caja, id) {
        if (!confirm('¿Borrar esta foto / video?')) return;
        fetch('/adjuntos/' + id + '/eliminar', { method: 'POST', headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
            .then(r => { if (!r.ok) alert('No se pudo borrar (solo quien la subió o un administrador).'); })
            .finally(() => cargar(caja));
    }

    function iniciarVivas() {
        document.querySelectorAll('.adj-viva[data-tipo][data-ref]').forEach(caja => {
            if (caja.dataset.iniciada) return;
            caja.dataset.iniciada = '1';
            caja.addEventListener('adjuntos-subidos', () => cargar(caja));
            cargar(caja);
        });
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', iniciarVivas);
    else iniciarVivas();
})();