/*
 * Imprimir SIN abrir otra pestaña.
 * Un enlace con el atributo  data-imprimir-aqui  carga su página en un marco escondido
 * (dentro de la misma página) y abre de una vez la ventana de imprimir. Así no se llena el
 * navegador de pestañas y uno sigue en la lista.
 * Ctrl/⌘ + clic abre la página normal, por si se quiere ver antes de imprimir.
 */
(function () {
    'use strict';
    function token() {
        try { return localStorage.getItem('authToken'); } catch (e) { return null; }
    }
    function conToken(url) {
        const t = token();
        if (!t || /[?&]token=/.test(url)) return url;
        return url + (url.indexOf('?') >= 0 ? '&' : '?') + 'token=' + encodeURIComponent(t);
    }

    document.addEventListener('click', function (e) {
        const a = e.target.closest('a[data-imprimir-aqui]');
        if (!a || e.ctrlKey || e.metaKey || e.shiftKey || e.button !== 0) return;
        e.preventDefault();
        e.stopPropagation();
        if (a.dataset.imprimiendo) return;   // evita dos impresiones por doble clic

        const url = conToken(a.getAttribute('href'));
        let marco = document.getElementById('marcoImprimir');
        if (!marco) {
            marco = document.createElement('iframe');
            marco.id = 'marcoImprimir';
            marco.title = 'Impresión';
            marco.setAttribute('aria-hidden', 'true');
            marco.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0;';
            document.body.appendChild(marco);
        }
        const textoAntes = a.innerHTML;
        a.dataset.imprimiendo = '1';
        a.innerHTML = '⏳';
        a.setAttribute('aria-busy', 'true');

        function listo() {
            a.innerHTML = textoAntes;
            delete a.dataset.imprimiendo;
            a.removeAttribute('aria-busy');
        }
        marco.onload = function () {
            try {
                const w = marco.contentWindow;
                // Si la página salió con un aviso de error, mejor mostrarla
                const doc = w.document;
                if (doc && doc.body && doc.body.textContent.indexOf('⚠') === 0) throw new Error('aviso');
                setTimeout(function () { w.focus(); w.print(); listo(); }, 250);
            } catch (err) {
                listo();
                window.location.href = url;   // no se pudo: se abre en esta misma pestaña
            }
        };
        marco.src = url;
    }, true);
})();