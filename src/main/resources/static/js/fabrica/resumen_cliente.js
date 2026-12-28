/* Resumen para el cliente: copiar el texto y compartir (celular). */
(function () {
    'use strict';
    const caja = document.getElementById('textoResumen');
    const texto = caja ? caja.value : '';
    const copiar = document.getElementById('btnCopiarResumen');
    if (copiar) copiar.addEventListener('click', async () => {
        try {
            await navigator.clipboard.writeText(texto);
        } catch (e) {
            caja.hidden = false; caja.select(); document.execCommand('copy'); caja.hidden = true;
        }
        const antes = copiar.textContent;
        copiar.textContent = '✔ Copiado';
        setTimeout(() => { copiar.textContent = antes; }, 1800);
    });
    const compartir = document.getElementById('btnCompartirResumen');
    if (compartir && navigator.share) {
        compartir.hidden = false;
        compartir.addEventListener('click', () => {
            navigator.share({ title: document.title, text: texto }).catch(() => { /* lo cerró */ });
        });
    }
})();