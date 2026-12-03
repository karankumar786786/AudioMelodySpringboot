// Khud ko hata dene wala service worker - purane PWA / service worker registrations saaf band karne ke liye
self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    self.registration
      .unregister()
      .then(() => self.clients.matchAll({ type: 'window' }))
      .then((clients) => {
        // Saaf band ho gaya
      })
  );
});
