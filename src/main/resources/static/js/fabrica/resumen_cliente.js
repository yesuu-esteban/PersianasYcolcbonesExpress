/* Resumen para el cliente: enviar por WhatsApp / descargar el DOCUMENTO en PDF (no texto).
 *
 * El PDF se arma en el mismo celular o computador (html2canvas + jsPDF) apenas abre la página,
 * así al tocar "Enviar por WhatsApp" sale de una vez el archivo. En el celular se abre el menú
 * de compartir (se escoge WhatsApp y el cliente). Si el equipo no deja compartir archivos
 * (algunos computadores), se descarga el PDF y se abre WhatsApp Web para adjuntarlo. */
(function () {
    'use strict';

    // ---------- PDF ----------
    const btnCompartir = document.getElementById('btnWhatsappPdf');
    const aviso = document.getElementById('rcAviso');
    const btnDescargar = document.getElementById('btnDescargarPdf');
    if (!btnCompartir && !btnDescargar) return;

    const URLS_HTML2CANVAS = [
        'https://cdnjs.cloudflare.com/ajax/libs/html2canvas/1.4.1/html2canvas.min.js',
        'https://cdn.jsdelivr.net/npm/html2canvas@1.4.1/dist/html2canvas.min.js'];
    const URLS_JSPDF = [
        'https://cdnjs.cloudflare.com/ajax/libs/jspdf/2.5.1/jspdf.umd.min.js',
        'https://cdn.jsdelivr.net/npm/jspdf@2.5.1/dist/jspdf.umd.min.js'];
    const ANCHO_HOJA = 900;          // ancho con el que se "dibuja" el documento (igual en celular y PC)
    const MARGEN_MM = 8;

    const textoCompartir = btnCompartir ? btnCompartir.textContent : '';
    const textoDescargar = btnDescargar ? btnDescargar.textContent : '';
    let archivo = null;              // File listo
    let preparando = null;           // Promise en curso

    function nombreArchivo() {
        const base = (document.title || 'Resumen Persianas Express')
            .normalize('NFD').replace(/[\u0300-\u036f]/g, '')
            .replace(/[^A-Za-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
        return (base || 'Resumen') + '.pdf';
    }

    function cargarScript(urls) {
        return urls.reduce((cadena, url) => cadena.catch(() => new Promise((ok, mal) => {
            const s = document.createElement('script');
            s.src = url; s.async = true;
            s.onload = ok; s.onerror = () => { s.remove(); mal(new Error('No cargó ' + url)); };
            document.head.appendChild(s);
        })), Promise.reject());
    }

    async function cargarLibrerias() {
        if (!window.html2canvas) await cargarScript(URLS_HTML2CANVAS);
        if (!(window.jspdf && window.jspdf.jsPDF)) await cargarScript(URLS_JSPDF);
    }

    /** Partes del documento, en orden. Cada una va entera en una hoja si cabe. */
    function bloques() {
        return Array.from(document.querySelectorAll('.rc-cabeza, .rc-pedido, .rc-gran-total, .rc-pie'));
    }

    function dibujar(el) {
        return window.html2canvas(el, {
            scale: 2,
            backgroundColor: '#ffffff',
            windowWidth: ANCHO_HOJA,
            useCORS: true,
            logging: false,
            ignoreElements: (n) => n.classList && n.classList.contains('no-print')
        });
    }

    async function armarPdf() {
        await cargarLibrerias();
        if (document.fonts && document.fonts.ready) await document.fonts.ready;

        const pdf = new window.jspdf.jsPDF({ unit: 'mm', format: 'a4', orientation: 'portrait' });
        const anchoPag = pdf.internal.pageSize.getWidth();
        const altoPag = pdf.internal.pageSize.getHeight();
        const anchoUtil = anchoPag - MARGEN_MM * 2;
        const altoUtil = altoPag - MARGEN_MM * 2;
        const separacion = 3;        // mm entre bloques
        let y = MARGEN_MM;

        for (const el of bloques()) {
            const lienzo = await dibujar(el);
            if (!lienzo.width || !lienzo.height) continue;
            const mmPorPx = anchoUtil / lienzo.width;
            const altoBloque = lienzo.height * mmPorPx;

            if (altoBloque <= altoUtil) {
                // Cabe en una hoja: si no cabe en lo que queda, hoja nueva
                if (y > MARGEN_MM && y + altoBloque > altoPag - MARGEN_MM) {
                    pdf.addPage(); y = MARGEN_MM;
                }
                pdf.addImage(lienzo.toDataURL('image/jpeg', 0.92), 'JPEG', MARGEN_MM, y, anchoUtil, altoBloque);
                y += altoBloque + separacion;
            } else {
                // Bloque más largo que una hoja (pedido con muchos productos): se parte en tajadas
                if (y > MARGEN_MM) { pdf.addPage(); y = MARGEN_MM; }
                const pxPorHoja = Math.floor(altoUtil / mmPorPx);
                let desde = 0;
                while (desde < lienzo.height) {
                    const alto = Math.min(pxPorHoja, lienzo.height - desde);
                    const tajada = document.createElement('canvas');
                    tajada.width = lienzo.width; tajada.height = alto;
                    const ctx = tajada.getContext('2d');
                    ctx.fillStyle = '#ffffff'; ctx.fillRect(0, 0, tajada.width, alto);
                    ctx.drawImage(lienzo, 0, desde, lienzo.width, alto, 0, 0, lienzo.width, alto);
                    if (desde > 0) { pdf.addPage(); y = MARGEN_MM; }
                    pdf.addImage(tajada.toDataURL('image/jpeg', 0.92), 'JPEG', MARGEN_MM, y, anchoUtil, alto * mmPorPx);
                    y += alto * mmPorPx + separacion;
                    desde += alto;
                }
            }
        }

        const blob = pdf.output('blob');
        return new File([blob], nombreArchivo(), { type: 'application/pdf' });
    }

    function estadoBotones(listo, error) {
        [[btnCompartir, textoCompartir], [btnDescargar, textoDescargar]].forEach(([b, t]) => {
            if (!b) return;
            b.disabled = !listo && !error;
            b.textContent = (listo || error) ? t : '⏳ Preparando PDF…';
        });
    }

    function preparar() {
        if (archivo) return Promise.resolve(archivo);
        if (!preparando) {
            estadoBotones(false, false);
            preparando = armarPdf()
                .then((f) => { archivo = f; estadoBotones(true, false); return f; })
                .catch((e) => {
                    console.error('No se pudo armar el PDF', e);
                    preparando = null;
                    estadoBotones(false, true);
                    throw e;
                });
        }
        return preparando;
    }

    function descargar(f) {
        const url = URL.createObjectURL(f);
        const a = document.createElement('a');
        a.href = url; a.download = f.name;
        document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 4000);
    }

    function avisarError() {
        alert('No se pudo armar el PDF (revise el internet).\n'
            + 'Mientras tanto use "Imprimir / Guardar PDF".');
    }

    function mostrarAviso(html) {
        if (!aviso) return;
        aviso.innerHTML = html;
        aviso.hidden = false;
        clearTimeout(mostrarAviso.t);
        mostrarAviso.t = setTimeout(() => { aviso.hidden = true; }, 15000);
    }

    /** Equipo sin compartir archivos: baja el PDF y abre WhatsApp Web para adjuntarlo. */
    function planB(f) {
        descargar(f);
        window.open('https://web.whatsapp.com/', '_blank', 'noopener');
        mostrarAviso('✔ Se descargó <strong>' + f.name + '</strong>. En WhatsApp abra el chat del cliente, '
            + 'toque el <strong>clip 📎 → Documento</strong> y escoja ese archivo (queda en Descargas).');
    }

    if (btnCompartir) {
        btnCompartir.addEventListener('click', async () => {
            let f = archivo;
            if (!f) {
                try { f = await preparar(); } catch (e) { avisarError(); return; }
            }
            const puedeArchivos = navigator.canShare && navigator.canShare({ files: [f] });
            if (puedeArchivos) {
                try {
                    await navigator.share({ files: [f], title: document.title });
                    return;
                } catch (e) {
                    if (e && e.name === 'AbortError') return;   // lo cerró
                    // NotAllowedError u otro: plan B
                }
            }
            planB(f);
        });
    }

    if (btnDescargar) {
        btnDescargar.addEventListener('click', async () => {
            try { descargar(archivo || await preparar()); } catch (e) { avisarError(); }
        });
    }

    // Se arma solo al abrir, para que al tocar "Compartir" salga de una vez
    const arrancar = () => preparar().catch(() => { /* se reintenta al tocar */ });
    if (document.readyState === 'complete') setTimeout(arrancar, 300);
    else window.addEventListener('load', () => setTimeout(arrancar, 300));
})();