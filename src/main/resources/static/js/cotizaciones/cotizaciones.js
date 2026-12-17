/* Calendario de cotizaciones: formulario (horas ocupadas al cambiar el día) y botón "Copiar mensaje". */
(function () {
    'use strict';

    // ── Formulario: al cambiar el día se marcan las horas ocupadas de ese día ──
    const campoFecha = document.getElementById('campoFecha');
    const campoHora = document.getElementById('campoHora');
    const avisoDomingo = document.getElementById('avisoDomingo');
    const form = document.getElementById('formCita');

    function esDomingo(valor) {
        if (!valor) return false;
        const p = valor.split('-').map(Number);
        return new Date(p[0], p[1] - 1, p[2]).getDay() === 0;
    }

    async function marcarOcupadas() {
        if (!campoFecha || !campoHora) return;
        const fecha = campoFecha.value;
        if (avisoDomingo) avisoDomingo.style.display = esDomingo(fecha) ? '' : 'none';
        if (!fecha) return;
        const idInput = form ? form.querySelector('[name="id"]') : null;
        const excluir = idInput && idInput.value ? idInput.value : '0';
        try {
            const resp = await fetch('/cotizaciones/ocupadas?fecha=' + encodeURIComponent(fecha) + '&excluir=' + encodeURIComponent(excluir));
            if (!resp.ok) return;
            const ocupadas = new Set(await resp.json());
            [...campoHora.options].forEach(o => {
                if (!o.value) return;
                if (!o.dataset.texto) o.dataset.texto = o.textContent.replace(' · ocupada', '');
                const ocupada = ocupadas.has(o.value) || ocupadas.has(o.value + ':00');
                o.disabled = ocupada;
                o.textContent = o.dataset.texto + (ocupada ? ' · ocupada' : '');
            });
            if (campoHora.selectedOptions.length && campoHora.selectedOptions[0].disabled) campoHora.value = '';
        } catch (e) {
            console.warn('[Cotizaciones] No se pudieron revisar las horas ocupadas', e);
        }
    }

    if (campoFecha) {
        campoFecha.addEventListener('change', marcarOcupadas);
        if (avisoDomingo) avisoDomingo.style.display = esDomingo(campoFecha.value) ? '' : 'none';
    }
    if (form) {
        form.addEventListener('submit', e => {
            if (campoFecha && esDomingo(campoFecha.value)) {
                e.preventDefault();
                alert('Los domingos no se agendan cotizaciones. Escoge de lunes a sábado.');
            }
        });
    }

    // ── Ver: compartir la ubicación (en el celular abre el menú de compartir; en el PC copia el link) ──
    const btnUbicacion = document.getElementById('btnCompartirUbicacion');
    if (btnUbicacion) {
        btnUbicacion.addEventListener('click', async () => {
            const url = btnUbicacion.dataset.url || '';
            const titulo = btnUbicacion.dataset.titulo || 'Ubicación';
            const texto = btnUbicacion.dataset.texto || '';
            if (!url) return;
            if (navigator.share) {
                try { await navigator.share({ title: titulo, text: texto, url: url }); return; }
                catch (e) { if (e && e.name === 'AbortError') return; }
            }
            try {
                await navigator.clipboard.writeText(url);
            } catch (e) {
                const area = document.createElement('textarea');
                area.value = url;
                document.body.appendChild(area);
                area.select();
                document.execCommand('copy');
                area.remove();
            }
            btnUbicacion.textContent = '✅ Link de ubicación copiado';
            setTimeout(() => { btnUbicacion.textContent = '📤 Compartir ubicación'; }, 2500);
        });
    }

    // ── Ver: copiar el mensaje de WhatsApp ──
    const btnCopiar = document.getElementById('btnCopiarMensaje');
    const mensaje = document.getElementById('mensajeWhatsapp');

    // El enlace se arma aquí con el texto que se ve en pantalla (así los emojis llegan bien).
    const btnAbrir = document.getElementById('btnAbrirWhatsapp');
    if (btnAbrir && mensaje) {
        btnAbrir.href = 'https://api.whatsapp.com/send?text=' + encodeURIComponent(mensaje.textContent.trim());
    }
    if (btnCopiar && mensaje) {
        btnCopiar.addEventListener('click', async () => {
            const texto = mensaje.textContent;
            try {
                await navigator.clipboard.writeText(texto);
            } catch (e) {
                const area = document.createElement('textarea');
                area.value = texto;
                document.body.appendChild(area);
                area.select();
                document.execCommand('copy');
                area.remove();
            }
            btnCopiar.textContent = '✅ Copiado';
            setTimeout(() => { btnCopiar.textContent = '📋 Copiar mensaje'; }, 2000);
        });
    }
})();