/* Notificaciones del chat de cotizaciones (lo registra /js/chat/chat.js).
 * Solo muestra las notificaciones y abre el chat al tocarlas: no guarda nada ni cambia cómo carga el programa. */

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));

self.addEventListener('push', (e) => {
    let d = {};
    try { d = e.data ? e.data.json() : {}; } catch (err) { d = { body: e.data ? e.data.text() : '' }; }
    const titulo = d.title || 'Chat de cotizaciones';
    const silenciosa = !!d.silent;
    e.waitUntil(self.registration.showNotification(titulo, {
        body: d.body || '',
        icon: '/images/app/icono-192.png',
        badge: '/images/app/insignia-96.png',
        tag: d.tag || 'chat-cotizaciones',
        renotify: !silenciosa,
        silent: silenciosa,
        vibrate: silenciosa ? undefined : [120, 60, 120],
        data: { url: d.url || '/chat-cotizaciones' }
    }));
});

self.addEventListener('notificationclick', (e) => {
    e.notification.close();
    const url = new URL((e.notification.data && e.notification.data.url) || '/chat-cotizaciones', self.location.origin).href;
    e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((ventanas) => {
        for (const v of ventanas) {
            if (v.url.includes('/chat-cotizaciones') && 'focus' in v) return v.focus();
        }
        return self.clients.openWindow(url);
    }));
});