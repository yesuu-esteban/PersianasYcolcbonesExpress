/*
 * Subir FOTOS y VIDEOS (galería de un pedido, cotización y chats).
 * Cualquier <form class="form-adjuntos"> con:
 *   hidden tipo, ref, volver · input[type=file][name=archivos] (uno o varios) · textarea/input name="nota" (opcional)
 *   .barra-subida (opcional, muestra el avance) · .msg-subida (opcional, mensajes)
 * Antes de subir, las FOTOS se achican (lado mayor 1600 px, JPEG): pesan 10 veces menos y suben rápido.
 * Los videos van tal cual (máximo 60 MB).
 * Al terminar: recarga la página, o si el form tiene data-recargar="no", lanza el evento "adjuntos-subidos".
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
                if (form.dataset.recargar === 'no') {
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
})();