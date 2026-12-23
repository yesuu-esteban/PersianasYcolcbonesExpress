/* Pantalla: templates/instalaciones/formulario.html */

(function () {
    const selPedido = document.getElementById('pedidoTiendaId');   // null si no hay pedidos en bodega
    const selInst1 = document.getElementById('instaladorId');
    const selInst2 = document.getElementById('instalador2Id');
    const btnGuardar = document.getElementById('btnGuardar');
    const ficha = document.getElementById('fichaPedido');
    const fichaVacia = document.getElementById('fichaVacia');
    const lblTitulo = document.getElementById('lblTitulo');
    const lblDireccion = document.getElementById('lblDireccion');
    const inputTitulo = document.getElementById('titulo');

    function tipoActual() {
        const r = document.querySelector('input[name="tipo"]:checked');
        return r ? r.value : 'INSTALACION';
    }

    function texto(id, valor) {
        document.getElementById(id).textContent = (valor && valor.trim()) ? valor : '—';
    }

    function pintarFicha(op) {
        texto('fTitulo', '#' + op.value + ' · ' + (op.dataset.cliente || ''));
        texto('fCliente', op.dataset.cliente);
        texto('fCedula', op.dataset.cedula);
        texto('fTelefono', op.dataset.telefono);
        texto('fDireccion', op.dataset.direccion);
        texto('fEntrega', op.dataset.entrega);
        texto('fVendedor', op.dataset.vendedor);
        texto('fDescripcion', op.dataset.descripcion);
        const est = (op.dataset.estado || '').trim();
        const etiqueta = document.getElementById('fEstado');
        if (etiqueta) {
            etiqueta.textContent = !est || est === 'En Bodega' ? 'EN BODEGA · LISTO PARA INSTALAR'
                : est === 'Garantía' ? 'EN GARANTÍA · PARA VOLVER A INSTALAR'
                : est.toUpperCase();
        }

        const lista = document.getElementById('fProductos');
        lista.innerHTML = '';
        const productos = (op.dataset.productos || '').split('|').filter(x => x.trim());
        if (productos.length === 0) {
            const li = document.createElement('li');
            li.textContent = 'Sin productos registrados.';
            lista.appendChild(li);
        } else {
            productos.forEach(p => {
                const li = document.createElement('li');
                li.textContent = p;
                lista.appendChild(li);
            });
        }
    }

    function actualizar() {
        const tipo = tipoActual();
        const esInstalacion = tipo === 'INSTALACION';

        document.querySelectorAll('[data-tipos]').forEach(el => {
            el.hidden = !el.dataset.tipos.split(' ').includes(tipo);
        });

        const esOtro = tipo === 'OTRO';
        lblTitulo.textContent = esOtro ? '¿De qué se trata?' : 'Asunto (opcional)';
        inputTitulo.placeholder = esOtro ? 'Ej: recoger material en la fábrica' : 'Ej: revisar motor de la persiana de la sala';
        lblDireccion.textContent = esOtro ? 'Lugar (opcional)' : 'Dirección';

        // Instalación: el pedido es obligatorio; sin pedidos en bodega no se puede guardar.
        if (selPedido) selPedido.required = esInstalacion;
        btnGuardar.disabled = esInstalacion && !selPedido;

        const op = selPedido ? selPedido.options[selPedido.selectedIndex] : null;
        const conPedido = esInstalacion && op && op.value !== '';
        ficha.hidden = !conPedido;
        fichaVacia.hidden = !(esInstalacion && selPedido && !conPedido);
        if (conPedido) pintarFicha(op);
    }

    // No dejar elegir la misma persona dos veces (primero, segundo y "más instaladores").
    const btnMas = document.getElementById('btnMasInstaladores');
    const bloqueMas = document.getElementById('bloqueMasInstaladores');
    const resumen = document.getElementById('resumenInstaladores');
    const checksMas = Array.from(document.querySelectorAll('input[name="otrosInstaladoresIds"]'));

    function sincronizarInstaladores() {
        Array.from(selInst2.options).forEach(o => {
            o.disabled = o.value !== '' && o.value === selInst1.value;
        });
        if (selInst2.value !== '' && selInst2.value === selInst1.value) selInst2.value = '';
        checksMas.forEach(c => {
            const ocupado = c.value === selInst1.value || c.value === selInst2.value;
            if (ocupado) c.checked = false;
            c.disabled = ocupado;
            c.closest('.check-inst').classList.toggle('ocupado', ocupado);
            c.closest('.check-inst').title = ocupado ? 'Ya está elegido arriba' : '';
        });
        const total = (selInst1.value ? 1 : 0) + (selInst2.value ? 1 : 0) + checksMas.filter(c => c.checked).length;
        if (resumen) {
            resumen.textContent = total > 2
                ? total + ' instaladores en esta tarea. La tarea aparece en la agenda de todos.'
                : 'Pon los instaladores que se necesiten. La tarea aparece en la agenda de todos.';
        }
    }

    if (btnMas && bloqueMas) {
        btnMas.addEventListener('click', () => {
            const abrir = bloqueMas.hidden;
            bloqueMas.hidden = !abrir;
            btnMas.setAttribute('aria-expanded', abrir ? 'true' : 'false');
            // Al cerrar se quitan los marcados, para que no se guarden sin verlos
            if (!abrir) { checksMas.forEach(c => { c.checked = false; }); sincronizarInstaladores(); }
        });
    }
    checksMas.forEach(c => c.addEventListener('change', sincronizarInstaladores));

    // Razón: solo se pide si el estado es En garantía o Cancelada
    const selEstado = document.getElementById('estado');
    const bloqueMotivo = document.getElementById('bloqueMotivo');
    const txtMotivo = document.getElementById('motivoEstado');
    function actualizarMotivo() {
        if (!selEstado || !bloqueMotivo) return;
        const e = selEstado.value;
        const conRazon = e === 'GARANTIA' || e === 'CANCELADA';
        bloqueMotivo.hidden = !conRazon;
        bloqueMotivo.classList.toggle('cancelada', e === 'CANCELADA');
        txtMotivo.required = conRazon;
        document.getElementById('lblMotivo').textContent = e === 'GARANTIA'
            ? '¿Por qué queda en garantía?' : '¿Por qué se cancela?';
        txtMotivo.placeholder = e === 'GARANTIA'
            ? 'Ej: la tela llegó manchada y hay que cambiarla'
            : 'Ej: el cliente pidió cambiar la fecha / no estaba en casa';
    }
    if (selEstado) selEstado.addEventListener('change', actualizarMotivo);

    document.querySelectorAll('input[name="tipo"]').forEach(r => r.addEventListener('change', actualizar));
    if (selPedido) selPedido.addEventListener('change', actualizar);
    selInst1.addEventListener('change', sincronizarInstaladores);
    selInst2.addEventListener('change', sincronizarInstaladores);
    actualizar();
    sincronizarInstaladores();
    actualizarMotivo();
})();